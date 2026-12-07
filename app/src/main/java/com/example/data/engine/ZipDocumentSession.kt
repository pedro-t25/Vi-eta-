package com.example.data.engine

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

class ZipDocumentSession private constructor(
    private val tempFile: File?,
    private val zipFile: ZipFile,
    private val sortedEntries: List<ZipEntry>
) : ComicPageSession {

    private val mutex = Mutex()
    private var isClosed = false

    override val pageCount: Int
        get() = sortedEntries.size

    override suspend fun renderPage(index: Int, targetWidthPx: Int, zoomScale: Float): Bitmap? {
        if (index !in 0 until pageCount) return null
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                if (isClosed) return@withLock null
                try {
                    val entry = sortedEntries[index]
                    val bytes = zipFile.getInputStream(entry).use { it.readBytes() }
                    BitmapDecodeHelper.decodeSampledBitmap(bytes, targetWidthPx, zoomScale)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        try {
            zipFile.close()
        } catch (_: Exception) {
        }
        try {
            tempFile?.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        fun open(file: File, deleteOnClose: Boolean = false): ZipDocumentSession {
            var zipFile: ZipFile? = null
            return try {
                zipFile = ZipFile(file)
                val entries = zipFile.entries().asSequence()
                    .filter { !it.isDirectory && ArchiveFormatDetector.isSupportedImageName(it.name) }
                    .sortedWith { a, b ->
                        NaturalOrderComparator.compare(
                            a.name.replace('\\', '/'),
                            b.name.replace('\\', '/')
                        )
                    }
                    .toList()

                if (entries.isEmpty()) {
                    zipFile.close()
                    if (deleteOnClose) file.delete()
                    throw DocumentOpenException(DocumentErrorReason.EMPTY_ARCHIVE)
                }

                // Probe first image entry to detect password-protected ZIPs on open
                zipFile.getInputStream(entries.first()).use { input ->
                    input.read()
                }

                ZipDocumentSession(
                    tempFile = if (deleteOnClose) file else null,
                    zipFile = zipFile,
                    sortedEntries = entries
                )
            } catch (e: DocumentOpenException) {
                try { zipFile?.close() } catch (_: Exception) {}
                if (deleteOnClose) file.delete()
                throw e
            } catch (e: ZipException) {
                try { zipFile?.close() } catch (_: Exception) {}
                if (deleteOnClose) file.delete()
                val msg = e.message.orEmpty().lowercase()
                if (msg.contains("encrypted") || msg.contains("password")) {
                    throw DocumentOpenException(DocumentErrorReason.PASSWORD_PROTECTED, e)
                }
                throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
            } catch (e: Exception) {
                try { zipFile?.close() } catch (_: Exception) {}
                if (deleteOnClose) file.delete()
                throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
            }
        }
    }
}
