package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.example.data.engine.ArchiveFormatDetector
import com.example.data.engine.BitmapDecodeHelper
import com.example.data.engine.DetectedArchiveFormat
import com.example.data.engine.FileChannelInStream
import com.example.data.engine.NaturalOrderComparator
import com.example.data.engine.PdfRenderLock
import com.example.data.engine.RarDocumentSession
import com.example.data.local.ComicEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.SevenZip
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

sealed interface CoverStatus {
    data object Loading : CoverStatus
    data class Ready(val version: Long) : CoverStatus
    data object Failed : CoverStatus
}

data class CoverDiskResult(
    val coverPath: String,
    val pageCount: Int
)

private data class PendingCoverTask(
    val comic: ComicEntity,
    val cacheKey: String,
    val priority: Int,
    val sequence: Long,
    val targetWidthPx: Int,
    val targetHeightPx: Int
)

class CoverRepository(
    private val context: Context,
    private val onCoverPersisted: suspend (uriString: String, coverPath: String, pageCount: Int) -> Unit
) {
    companion object {
        const val PRIORITY_VISIBLE = 0
        const val PRIORITY_NEIGHBOR = 1
        const val PRIORITY_BACKGROUND = 2
        private const val WORKER_COUNT = 3
        private const val DEFAULT_TARGET_WIDTH = 520
        private const val DEFAULT_TARGET_HEIGHT = 740
    }

    private val coverDir = File(context.cacheDir, "covers").apply {
        mkdirs()
        // Remove any interrupted temporary files from previous sessions
        listFiles()?.forEach { file ->
            if (file.name.contains(".tmp.")) {
                file.delete()
            }
        }
    }

    private val maxMemoryKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L)
        .toInt()
        .coerceIn(8 * 1024, 48 * 1024)

    private val memoryCache = object : LruCache<String, Bitmap>(maxMemoryKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    private val _coverStates = MutableStateFlow<Map<String, CoverStatus>>(emptyMap())
    val coverStates: StateFlow<Map<String, CoverStatus>> = _coverStates.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val pendingTasks = LinkedHashMap<String, PendingCoverTask>()
    private val inFlightKeys = HashSet<String>()
    private val sequenceCounter = AtomicLong(0L)
    private val workSignal = Channel<Unit>(Channel.CONFLATED)

    init {
        repeat(WORKER_COUNT) {
            scope.launch {
                workerLoop()
            }
        }
    }

    fun cacheKeyFor(uriString: String, fileSize: Long, lastModified: Long): String {
        return "$uriString|$fileSize|$lastModified"
    }

    fun cacheKeyFor(comic: ComicEntity): String {
        return cacheKeyFor(comic.uriString, comic.fileSize, comic.lastModified)
    }

    fun getValidDiskCachePath(uriString: String, fileSize: Long, lastModified: Long): String? {
        val key = cacheKeyFor(uriString, fileSize, lastModified)
        val file = webpFileFor(key)
        return if (file.exists() && file.length() > 0L) file.absolutePath else null
    }

    fun getCachedBitmap(comic: ComicEntity): Bitmap? {
        return memoryCache.get(cacheKeyFor(comic))
    }

    fun ensureCoverLoaded(
        comic: ComicEntity,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) {
        val key = cacheKeyFor(comic)
        val memBitmap = memoryCache.get(key)
        if (memBitmap != null) {
            if (_coverStates.value[key] !is CoverStatus.Ready) {
                setCoverState(key, CoverStatus.Ready(sequenceCounter.incrementAndGet()))
            }
            return
        }

        val currentStatus = _coverStates.value[key]
        if (currentStatus is CoverStatus.Failed) {
            return
        }

        setCoverState(key, CoverStatus.Loading)
        scope.launch {
            enqueueTask(
                comic = comic,
                cacheKey = key,
                priority = PRIORITY_VISIBLE,
                targetWidthPx = targetWidthPx,
                targetHeightPx = targetHeightPx
            )
        }
    }

    fun scheduleCovers(
        comics: List<ComicEntity>,
        forceRetryFailed: Boolean = false
    ) {
        if (comics.isEmpty()) return
        scope.launch {
            for (comic in comics) {
                val key = cacheKeyFor(comic)
                val stalePath = comic.coverPath
                val expectedFile = webpFileFor(key)
                if (stalePath != null && stalePath != expectedFile.absolutePath) {
                    runCatching { File(stalePath).delete() }
                }

                val memBitmap = memoryCache.get(key)
                if (memBitmap != null && (!forceRetryFailed || expectedFile.exists())) {
                    if (_coverStates.value[key] !is CoverStatus.Ready) {
                        setCoverState(key, CoverStatus.Ready(sequenceCounter.incrementAndGet()))
                    }
                    continue
                }

                if (forceRetryFailed && !expectedFile.exists()) {
                    memoryCache.remove(key)
                }

                val curState = _coverStates.value[key]
                if (!forceRetryFailed && curState is CoverStatus.Failed) {
                    continue
                }

                if (curState !is CoverStatus.Ready || forceRetryFailed) {
                    setCoverState(key, CoverStatus.Loading)
                }

                enqueueTask(
                    comic = comic,
                    cacheKey = key,
                    priority = PRIORITY_BACKGROUND,
                    targetWidthPx = DEFAULT_TARGET_WIDTH,
                    targetHeightPx = DEFAULT_TARGET_HEIGHT
                )
            }
        }
    }

    fun resetStatesForLazyLoading(
        comics: List<ComicEntity>,
        forceRetryFailed: Boolean = false
    ) {
        if (comics.isEmpty()) return
        scope.launch {
            val keysToReset = mutableSetOf<String>()
            for (comic in comics) {
                val key = cacheKeyFor(comic)
                val stalePath = comic.coverPath
                val expectedFile = webpFileFor(key)
                if (stalePath != null && stalePath != expectedFile.absolutePath) {
                    runCatching { File(stalePath).delete() }
                }
                if (forceRetryFailed && !expectedFile.exists()) {
                    memoryCache.remove(key)
                    if (_coverStates.value[key] is CoverStatus.Failed) {
                        keysToReset.add(key)
                    }
                }
            }
            if (keysToReset.isNotEmpty()) {
                _coverStates.update { current -> current - keysToReset }
            }
        }
    }

    fun prioritize(
        visibleComics: List<ComicEntity>,
        neighborComics: List<ComicEntity>,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) {
        scope.launch {
            visibleComics.forEach { comic ->
                prioritizeSingle(comic, PRIORITY_VISIBLE, targetWidthPx, targetHeightPx)
            }
            neighborComics.forEach { comic ->
                prioritizeSingle(comic, PRIORITY_NEIGHBOR, targetWidthPx, targetHeightPx)
            }
        }
    }

    private suspend fun prioritizeSingle(
        comic: ComicEntity,
        priority: Int,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) {
        val key = cacheKeyFor(comic)
        val memBitmap = memoryCache.get(key)
        if (memBitmap != null) {
            if (_coverStates.value[key] !is CoverStatus.Ready) {
                setCoverState(key, CoverStatus.Ready(sequenceCounter.incrementAndGet()))
            }
            return
        }

        if (_coverStates.value[key] is CoverStatus.Failed) {
            return
        }

        setCoverState(key, CoverStatus.Loading)
        enqueueTask(
            comic = comic,
            cacheKey = key,
            priority = priority,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx
        )
    }

    private suspend fun enqueueTask(
        comic: ComicEntity,
        cacheKey: String,
        priority: Int,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) {
        val safeW = targetWidthPx.coerceIn(240, 720)
        val safeH = targetHeightPx.coerceIn(320, 1080)

        queueMutex.withLock {
            if (cacheKey in inFlightKeys) return
            val existing = pendingTasks[cacheKey]
            if (existing != null) {
                val upgradedPriority = minOf(existing.priority, priority)
                val bestW = maxOf(existing.targetWidthPx, safeW)
                val bestH = maxOf(existing.targetHeightPx, safeH)
                if (upgradedPriority != existing.priority || bestW != existing.targetWidthPx) {
                    pendingTasks[cacheKey] = existing.copy(
                        priority = upgradedPriority,
                        targetWidthPx = bestW,
                        targetHeightPx = bestH
                    )
                }
            } else {
                pendingTasks[cacheKey] = PendingCoverTask(
                    comic = comic,
                    cacheKey = cacheKey,
                    priority = priority,
                    sequence = sequenceCounter.incrementAndGet(),
                    targetWidthPx = safeW,
                    targetHeightPx = safeH
                )
            }
        }
        workSignal.trySend(Unit)
    }

    private suspend fun workerLoop() {
        while (true) {
            val nextTask = dequeueNextTask()
            if (nextTask == null) {
                workSignal.receive()
                continue
            }

            try {
                processTask(nextTask)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                setCoverState(nextTask.cacheKey, CoverStatus.Failed)
            } finally {
                queueMutex.withLock {
                    inFlightKeys.remove(nextTask.cacheKey)
                }
            }
        }
    }

    private suspend fun dequeueNextTask(): PendingCoverTask? {
        return queueMutex.withLock {
            if (pendingTasks.isEmpty()) return@withLock null
            val best = pendingTasks.values.minWithOrNull(
                compareBy<PendingCoverTask> { it.priority }.thenBy { it.sequence }
            ) ?: return@withLock null
            pendingTasks.remove(best.cacheKey)
            inFlightKeys.add(best.cacheKey)
            best
        }
    }

    private suspend fun processTask(task: PendingCoverTask) {
        val key = task.cacheKey
        val memHit = memoryCache.get(key)
        if (memHit != null) {
            if (_coverStates.value[key] !is CoverStatus.Ready) {
                setCoverState(key, CoverStatus.Ready(sequenceCounter.incrementAndGet()))
            }
            return
        }

        val diskFile = webpFileFor(key)
        if (diskFile.exists() && diskFile.length() > 0L) {
            val fromDisk = BitmapDecodeHelper.decodeThumbnailFile(
                file = diskFile,
                targetWidthPx = task.targetWidthPx,
                targetHeightPx = task.targetHeightPx
            )
            if (fromDisk != null) {
                memoryCache.put(key, fromDisk)
                setCoverState(key, CoverStatus.Ready(sequenceCounter.incrementAndGet()))
                if (task.comic.coverPath != diskFile.absolutePath) {
                    runCatching { onCoverPersisted(task.comic.uriString, diskFile.absolutePath, 0) }
                }
                return
            } else {
                // Corrupt disk thumbnail; delete so we regenerate cleanly
                diskFile.delete()
            }
        }

        val uri = Uri.parse(task.comic.uriString)
        val detected = ArchiveFormatDetector.detectFromUri(context.contentResolver, uri)
        val extIsPdf = task.comic.fileName.lowercase().endsWith(".pdf")

        val generated: Pair<Bitmap, CoverDiskResult>? = when {
            detected == DetectedArchiveFormat.PDF || (detected == DetectedArchiveFormat.UNKNOWN && extIsPdf) ->
                extractPdfCover(uri, diskFile, task.targetWidthPx, task.targetHeightPx)

            detected == DetectedArchiveFormat.ZIP ||
                detected == DetectedArchiveFormat.RAR4 ||
                detected == DetectedArchiveFormat.RAR5 ||
                detected == DetectedArchiveFormat.SEVEN_Z ->
                extractArchiveCover(uri, diskFile, task.targetWidthPx, task.targetHeightPx)

            else -> null
        }

        if (generated == null) {
            setCoverState(key, CoverStatus.Failed)
            return
        }

        val (bitmap, diskResult) = generated
        memoryCache.put(key, bitmap)
        setCoverState(key, CoverStatus.Ready(sequenceCounter.incrementAndGet()))
        runCatching {
            onCoverPersisted(task.comic.uriString, diskResult.coverPath, diskResult.pageCount)
        }
    }

    private suspend fun extractPdfCover(
        uri: Uri,
        outFile: File,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): Pair<Bitmap, CoverDiskResult>? {
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (_: Throwable) {
            null
        } ?: return null

        return pfd.use { descriptor ->
            PdfRenderLock.mutex.withLock {
                try {
                    PdfRenderer(descriptor).use { renderer ->
                        val pages = renderer.pageCount
                        if (pages <= 0) return@withLock null
                        renderer.openPage(0).use { page ->
                            val reqW = targetWidthPx.coerceIn(280, 680)
                            val aspect = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                            var outW = reqW
                            var outH = (outW * aspect).roundToInt().coerceAtLeast(1)
                            val maxH = targetHeightPx.coerceIn(360, 960)
                            if (outH > maxH) {
                                outH = maxH
                                outW = (outH / aspect).roundToInt().coerceAtLeast(1)
                            }
                            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                            Canvas(bitmap).drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            saveWebpAtomically(bitmap, outFile)
                            bitmap to CoverDiskResult(outFile.absolutePath, pages)
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
            }
        }
    }

    private fun extractArchiveCover(
        uri: Uri,
        outFile: File,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): Pair<Bitmap, CoverDiskResult>? {
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (_: Throwable) {
            null
        } ?: return null

        var stream: FileChannelInStream? = null
        return try {
            RarDocumentSession.ensureInitialized()
            stream = FileChannelInStream(pfd)
            SevenZip.openInArchive(null, stream).use { inArchive ->
                val imageItems = inArchive.simpleInterface.archiveItems
                    .filter { !it.isFolder && ArchiveFormatDetector.isSupportedImageName(it.path ?: "") }
                    .sortedWith { a, b ->
                        val pathA = (a.path ?: "").replace('\\', '/')
                        val pathB = (b.path ?: "").replace('\\', '/')
                        NaturalOrderComparator.compare(pathA, pathB)
                    }

                val first = imageItems.firstOrNull() ?: return null
                if (first.isEncrypted) return null

                val out = ByteArrayOutputStream()
                val res = first.extractSlow { data ->
                    out.write(data)
                    data.size
                }
                if (res != ExtractOperationResult.OK) return null

                val bitmap = BitmapDecodeHelper.decodeThumbnailBytes(
                    bytes = out.toByteArray(),
                    targetWidthPx = targetWidthPx,
                    targetHeightPx = targetHeightPx
                ) ?: return null

                saveWebpAtomically(bitmap, outFile)
                bitmap to CoverDiskResult(outFile.absolutePath, imageItems.size)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } finally {
            try {
                stream?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun saveWebpAtomically(bitmap: Bitmap, outFile: File) {
        val tmpOut = File(coverDir, "${outFile.name}.tmp.${System.nanoTime()}")
        try {
            FileOutputStream(tmpOut).use { fos ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val compressed = bitmap.compress(format, 85, fos)
                if (!compressed) throw IOException("WebP compression returned false")
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Exception) {
                }
            }
            if (!tmpOut.renameTo(outFile)) {
                tmpOut.copyTo(outFile, overwrite = true)
                tmpOut.delete()
            }
        } catch (t: Throwable) {
            tmpOut.delete()
            throw t
        }
    }

    private fun setCoverState(cacheKey: String, status: CoverStatus) {
        _coverStates.update { current ->
            if (current[cacheKey] == status) current else current + (cacheKey to status)
        }
    }

    private fun webpFileFor(cacheKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(cacheKey.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }
        return File(coverDir, "$hex.webp")
    }
}
