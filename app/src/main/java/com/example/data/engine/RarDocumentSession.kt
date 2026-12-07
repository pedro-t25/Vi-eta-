package com.example.data.engine

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.SevenZipException
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import net.sf.sevenzipjbinding.simple.ISimpleInArchiveItem
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile

class RarDocumentSession private constructor(
    private val inArchive: IInArchive,
    private val sortedItems: List<ISimpleInArchiveItem>,
    private val closeables: List<Closeable>,
    private val tempFile: File? = null
) : ComicPageSession {

    private val mutex = Mutex()
    private var isClosed = false

    override val pageCount: Int
        get() = sortedItems.size

    override suspend fun renderPage(index: Int, targetWidthPx: Int, zoomScale: Float): Bitmap? {
        if (index !in 0 until pageCount) return null
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                if (isClosed) return@withLock null
                try {
                    val item = sortedItems[index]
                    if (item.isEncrypted) return@withLock null
                    val out = ByteArrayOutputStream()
                    val result = item.extractSlow { data ->
                        out.write(data)
                        data.size
                    }
                    if (result != ExtractOperationResult.OK) return@withLock null
                    BitmapDecodeHelper.decodeSampledBitmap(out.toByteArray(), targetWidthPx, zoomScale)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        for (resource in closeables) {
            try {
                resource.close()
            } catch (_: Exception) {
            }
        }
        try {
            tempFile?.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        @Volatile
        private var initialized = false

        @Synchronized
        fun ensureInitialized() {
            if (!initialized) {
                SevenZip.initSevenZipFromPlatformJAR()
                initialized = true
            }
        }

        fun open(
            contentResolver: ContentResolver,
            uri: Uri,
            fallbackCacheDir: File? = null
        ): RarDocumentSession {
            try {
                ensureInitialized()
            } catch (e: Throwable) {
                throw DocumentOpenException(DocumentErrorReason.UNSUPPORTED_FORMAT, e)
            }

            val pfd = try {
                contentResolver.openFileDescriptor(uri, "r")
            } catch (se: SecurityException) {
                throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, se)
            } catch (fnf: FileNotFoundException) {
                if (fallbackCacheDir == null) {
                    throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, fnf)
                }
                null
            } catch (e: Exception) {
                if (fallbackCacheDir == null) {
                    throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
                }
                null
            }

            if (pfd != null) {
                var stream: FileChannelInStream? = null
                var archive: IInArchive? = null
                try {
                    stream = FileChannelInStream(pfd)
                    archive = SevenZip.openInArchive(null, stream)
                    return buildSession(archive = archive, closeables = listOf(archive, stream), tempFile = null)
                } catch (e: DocumentOpenException) {
                    try { archive?.close() } catch (_: Exception) {}
                    try { stream?.close() ?: pfd.close() } catch (_: Exception) {}
                    throw e
                } catch (e: SevenZipException) {
                    try { archive?.close() } catch (_: Exception) {}
                    try { stream?.close() ?: pfd.close() } catch (_: Exception) {}
                    val msg = (e.message ?: "").lowercase()
                    if (isPasswordMessage(msg)) {
                        throw DocumentOpenException(DocumentErrorReason.PASSWORD_PROTECTED, e)
                    }
                    if (fallbackCacheDir == null || !msg.contains("seeking")) {
                        throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
                    }
                } catch (e: Throwable) {
                    try { archive?.close() } catch (_: Exception) {}
                    try { stream?.close() ?: pfd.close() } catch (_: Exception) {}
                    if (fallbackCacheDir == null) {
                        throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
                    }
                }
            }

            if (fallbackCacheDir != null) {
                return openViaCacheCopy(contentResolver, uri, fallbackCacheDir)
            }
            throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED)
        }

        private fun openViaCacheCopy(
            contentResolver: ContentResolver,
            uri: Uri,
            cacheDir: File
        ): RarDocumentSession {
            cacheDir.mkdirs()
            val tempFile = File(cacheDir, "ext_archive_${System.nanoTime()}.bin")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED)
            } catch (se: SecurityException) {
                tempFile.delete()
                throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, se)
            } catch (e: DocumentOpenException) {
                tempFile.delete()
                throw e
            } catch (e: Exception) {
                tempFile.delete()
                throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
            }
            return open(tempFile)
        }

        private fun isPasswordMessage(msg: String): Boolean {
            return msg.contains("password") ||
                msg.contains("encrypt") ||
                msg.contains("crypto") ||
                msg.contains("wrong password")
        }

        fun open(tempFile: File): RarDocumentSession {
            try {
                ensureInitialized()
            } catch (e: Throwable) {
                tempFile.delete()
                throw DocumentOpenException(DocumentErrorReason.UNSUPPORTED_FORMAT, e)
            }

            var raf: RandomAccessFile? = null
            var archive: IInArchive? = null
            return try {
                raf = RandomAccessFile(tempFile, "r")
                val inStream = RandomAccessFileInStream(raf)
                archive = SevenZip.openInArchive(null, inStream)
                buildSession(archive = archive, closeables = listOf(archive, raf), tempFile = tempFile)
            } catch (e: DocumentOpenException) {
                try { archive?.close() } catch (_: Exception) {}
                try { raf?.close() } catch (_: Exception) {}
                tempFile.delete()
                throw e
            } catch (e: SevenZipException) {
                try { archive?.close() } catch (_: Exception) {}
                try { raf?.close() } catch (_: Exception) {}
                tempFile.delete()
                val msg = (e.message ?: "").lowercase()
                if (msg.contains("password") || msg.contains("encrypt") || msg.contains("wrong password")) {
                    throw DocumentOpenException(DocumentErrorReason.PASSWORD_PROTECTED, e)
                }
                throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
            } catch (e: Throwable) {
                try { archive?.close() } catch (_: Exception) {}
                try { raf?.close() } catch (_: Exception) {}
                tempFile.delete()
                throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
            }
        }

        private fun buildSession(
            archive: IInArchive,
            closeables: List<Closeable>,
            tempFile: File?
        ): RarDocumentSession {
            val simpleItems = archive.simpleInterface.archiveItems

            val imageItems = simpleItems
                .filter { !it.isFolder && ArchiveFormatDetector.isSupportedImageName(it.path ?: "") }
                .sortedWith { a, b ->
                    val pathA = (a.path ?: "").replace('\\', '/')
                    val pathB = (b.path ?: "").replace('\\', '/')
                    NaturalOrderComparator.compare(pathA, pathB)
                }

            if (imageItems.isEmpty()) {
                throw DocumentOpenException(DocumentErrorReason.EMPTY_ARCHIVE)
            }

            if (imageItems.any { it.isEncrypted }) {
                throw DocumentOpenException(DocumentErrorReason.PASSWORD_PROTECTED)
            }

            return RarDocumentSession(
                inArchive = archive,
                sortedItems = imageItems,
                closeables = closeables,
                tempFile = tempFile
            )
        }
    }
}
