package com.example.data.engine

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt

class PdfDocumentSession private constructor(
    private val fileDescriptor: ParcelFileDescriptor,
    private val pdfRenderer: PdfRenderer,
    private val tempFile: File? = null
) : ComicPageSession {

    private var isClosed = false

    override val pageCount: Int
        get() = pdfRenderer.pageCount

    override suspend fun renderPage(index: Int, targetWidthPx: Int, zoomScale: Float): Bitmap? {
        if (index !in 0 until pageCount) return null
        return withContext(Dispatchers.IO) {
            PdfRenderLock.mutex.withLock {
                if (isClosed) return@withLock null
                var page: PdfRenderer.Page? = null
                try {
                    page = pdfRenderer.openPage(index)
                    val safeWidth = targetWidthPx.coerceAtLeast(480)
                    val desiredWidth = (safeWidth * zoomScale.coerceIn(1f, 3f)).roundToInt()
                    val aspect = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)

                    var outWidth = desiredWidth.coerceAtMost(3200)
                    var outHeight = (outWidth * aspect).roundToInt().coerceAtLeast(1)
                    if (outHeight > 3600) {
                        outHeight = 3600
                        outWidth = (outHeight / aspect).roundToInt().coerceAtLeast(1)
                    }

                    val bitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                } catch (_: OutOfMemoryError) {
                    null
                } catch (_: Exception) {
                    null
                } finally {
                    try {
                        page?.close()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        try {
            pdfRenderer.close()
        } catch (_: Exception) {
        }
        try {
            fileDescriptor.close()
        } catch (_: Exception) {
        }
        try {
            tempFile?.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        fun open(
            contentResolver: ContentResolver,
            uri: Uri,
            fallbackCacheDir: File? = null
        ): PdfDocumentSession {
            val pfd = try {
                contentResolver.openFileDescriptor(uri, "r")
            } catch (e: SecurityException) {
                throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, e)
            } catch (_: Exception) {
                null
            }

            if (pfd != null) {
                try {
                    val renderer = PdfRenderer(pfd)
                    if (renderer.pageCount <= 0) {
                        renderer.close()
                        pfd.close()
                        throw DocumentOpenException(DocumentErrorReason.EMPTY_ARCHIVE)
                    }
                    return PdfDocumentSession(pfd, renderer)
                } catch (e: SecurityException) {
                    try { pfd.close() } catch (_: Exception) {}
                    throw DocumentOpenException(DocumentErrorReason.PASSWORD_PROTECTED, e)
                } catch (e: DocumentOpenException) {
                    throw e
                } catch (e: IOException) {
                    try { pfd.close() } catch (_: Exception) {}
                    if (fallbackCacheDir == null) {
                        throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
                    }
                } catch (e: Exception) {
                    try { pfd.close() } catch (_: Exception) {}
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

        fun open(file: File, deleteOnClose: Boolean = false): PdfDocumentSession {
            val pfd = try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (e: Exception) {
                if (deleteOnClose) file.delete()
                throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, e)
            }
            return try {
                val renderer = PdfRenderer(pfd)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    pfd.close()
                    if (deleteOnClose) file.delete()
                    throw DocumentOpenException(DocumentErrorReason.EMPTY_ARCHIVE)
                }
                PdfDocumentSession(pfd, renderer, if (deleteOnClose) file else null)
            } catch (e: SecurityException) {
                try { pfd.close() } catch (_: Exception) {}
                if (deleteOnClose) file.delete()
                throw DocumentOpenException(DocumentErrorReason.PASSWORD_PROTECTED, e)
            } catch (e: DocumentOpenException) {
                if (deleteOnClose) file.delete()
                throw e
            } catch (e: Exception) {
                try { pfd.close() } catch (_: Exception) {}
                if (deleteOnClose) file.delete()
                throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
            }
        }

        private fun openViaCacheCopy(
            contentResolver: ContentResolver,
            uri: Uri,
            cacheDir: File
        ): PdfDocumentSession {
            cacheDir.mkdirs()
            val tempFile = File(cacheDir, "ext_pdf_${System.nanoTime()}.pdf")
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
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
            return open(tempFile, deleteOnClose = true)
        }
    }
}
