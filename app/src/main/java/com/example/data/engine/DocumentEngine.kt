package com.example.data.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.sync.Mutex
import java.io.Closeable
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Global lock ensuring Android PdfRenderer is accessed by only one file/operation at a time.
 */
object PdfRenderLock {
    val mutex = Mutex()
}

enum class DocumentErrorReason {
    CORRUPT,
    PASSWORD_PROTECTED,
    UNSUPPORTED_FORMAT,
    RAR5_UNSUPPORTED,
    EMPTY_ARCHIVE,
    ACCESS_DENIED
}

class DocumentOpenException(
    val reason: DocumentErrorReason,
    cause: Throwable? = null
) : Exception(reason.name, cause)

interface ComicPageSession : Closeable {
    val pageCount: Int
    suspend fun renderPage(index: Int, targetWidthPx: Int, zoomScale: Float = 1f): Bitmap?
}

object BitmapDecodeHelper {

    private const val MAX_DECODED_DIMENSION = 3840

    fun decodeSampledBitmap(bytes: ByteArray, targetWidthPx: Int, zoomScale: Float): Bitmap? {
        if (bytes.isEmpty()) return null
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val desiredWidth = (targetWidthPx * zoomScale.coerceIn(1f, 3f))
            .roundToInt()
            .coerceIn(480, MAX_DECODED_DIMENSION)

        val sampleSize = calculateInSampleSize(
            srcWidth = boundsOpts.outWidth,
            srcHeight = boundsOpts.outHeight,
            reqWidth = desiredWidth,
            reqHeight = desiredWidth
        )

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: OutOfMemoryError) {
            val fallbackOpts = BitmapFactory.Options().apply {
                inSampleSize = max(sampleSize * 2, 2)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            try {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, fallbackOpts)
            } catch (_: OutOfMemoryError) {
                null
            }
        }
    }

    fun decodeThumbnailBytes(bytes: ByteArray, targetWidthPx: Int, targetHeightPx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val reqW = targetWidthPx.coerceIn(240, 720)
        val reqH = targetHeightPx.coerceIn(320, 1080)
        val sampleSize = calculateInSampleSize(
            srcWidth = boundsOpts.outWidth,
            srcHeight = boundsOpts.outHeight,
            reqWidth = reqW,
            reqHeight = reqH
        )
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null

        return scaleDownIfNeeded(decoded, reqW, reqH)
    }

    fun decodeThumbnailFile(file: File, targetWidthPx: Int, targetHeightPx: Int): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        val reqW = targetWidthPx.coerceIn(240, 720)
        val reqH = targetHeightPx.coerceIn(320, 1080)
        val sampleSize = calculateInSampleSize(
            srcWidth = boundsOpts.outWidth,
            srcHeight = boundsOpts.outHeight,
            reqWidth = reqW,
            reqHeight = reqH
        )
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = try {
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null

        return scaleDownIfNeeded(decoded, reqW, reqH)
    }

    private fun scaleDownIfNeeded(decoded: Bitmap, maxW: Int, maxH: Int): Bitmap {
        if (decoded.width <= maxW && decoded.height <= maxH) return decoded
        val scale = min(
            maxW.toFloat() / decoded.width.toFloat(),
            maxH.toFloat() / decoded.height.toFloat()
        ).coerceAtMost(1f)
        if (scale >= 0.98f) return decoded
        val outW = (decoded.width * scale).roundToInt().coerceAtLeast(1)
        val outH = (decoded.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, outW, outH, true)
        if (scaled !== decoded) {
            decoded.recycle()
        }
        return scaled
    }

    private fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        while ((srcWidth / (inSampleSize * 2)) >= reqWidth &&
            (srcHeight / (inSampleSize * 2)) >= reqHeight
        ) {
            inSampleSize *= 2
        }
        while ((srcWidth / inSampleSize) > MAX_DECODED_DIMENSION ||
            (srcHeight / inSampleSize) > MAX_DECODED_DIMENSION
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}
