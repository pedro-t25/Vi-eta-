package com.example.data.engine

import android.content.ContentResolver
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream

enum class DetectedArchiveFormat {
    PDF,
    ZIP,
    RAR4,
    RAR5,
    SEVEN_Z,
    UNKNOWN
}

object ArchiveFormatDetector {

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

    fun detectDisplayFormatFromFileName(fileName: String): String? {
        val lower = fileName.trim().lowercase()
        return when {
            lower.endsWith(".pdf") -> "PDF"
            lower.endsWith(".cbr") -> "CBR"
            lower.endsWith(".cbz") -> "CBZ"
            else -> null
        }
    }

    fun isSupportedImageName(entryName: String): Boolean {
        val normalized = entryName.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return false
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return false
        val fileName = segments.last()
        if (fileName.startsWith(".") || fileName.isEmpty()) return false
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in IMAGE_EXTENSIONS
    }

    fun detectFromUri(contentResolver: ContentResolver, uri: Uri): DetectedArchiveFormat {
        return try {
            contentResolver.openInputStream(uri)?.use { input ->
                detectFromStream(input)
            } ?: DetectedArchiveFormat.UNKNOWN
        } catch (_: Exception) {
            DetectedArchiveFormat.UNKNOWN
        }
    }

    fun detectFromUriOrThrow(contentResolver: ContentResolver, uri: Uri): DetectedArchiveFormat {
        return try {
            contentResolver.openInputStream(uri)?.use { input ->
                detectFromStream(input)
            } ?: throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED)
        } catch (e: DocumentOpenException) {
            throw e
        } catch (se: SecurityException) {
            throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, se)
        } catch (fnf: FileNotFoundException) {
            throw DocumentOpenException(DocumentErrorReason.ACCESS_DENIED, fnf)
        } catch (e: Exception) {
            throw DocumentOpenException(DocumentErrorReason.CORRUPT, e)
        }
    }

    fun detectFromFile(file: File): DetectedArchiveFormat {
        return try {
            FileInputStream(file).use { input ->
                detectFromStream(input)
            }
        } catch (_: Exception) {
            DetectedArchiveFormat.UNKNOWN
        }
    }

    fun detectFromStream(input: InputStream): DetectedArchiveFormat {
        val header = ByteArray(1024)
        var totalRead = 0
        while (totalRead < header.size) {
            val read = input.read(header, totalRead, header.size - totalRead)
            if (read <= 0) break
            totalRead += read
        }
        val direct = detectFromBytes(header, totalRead)
        if (direct != DetectedArchiveFormat.UNKNOWN) return direct

        // Some PDFs carry leading BOM/whitespace or a short header preamble before %PDF-
        if (totalRead >= 5) {
            for (i in 0..(totalRead - 5)) {
                if (header[i] == 0x25.toByte() &&
                    header[i + 1] == 0x50.toByte() &&
                    header[i + 2] == 0x44.toByte() &&
                    header[i + 3] == 0x46.toByte() &&
                    header[i + 4] == 0x2D.toByte()
                ) {
                    return DetectedArchiveFormat.PDF
                }
            }
        }
        return DetectedArchiveFormat.UNKNOWN
    }

    fun detectFromBytes(header: ByteArray, length: Int = header.size): DetectedArchiveFormat {
        if (length >= 4 &&
            header[0] == 0x25.toByte() && // %
            header[1] == 0x50.toByte() && // P
            header[2] == 0x44.toByte() && // D
            header[3] == 0x46.toByte()    // F
        ) {
            return DetectedArchiveFormat.PDF
        }

        // ZIP: PK\x03\x04 or PK\x05\x06 (empty zip) or PK\x07\x08
        if (length >= 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()) ||
                (header[2] == 0x07.toByte() && header[3] == 0x08.toByte()))
        ) {
            return DetectedArchiveFormat.ZIP
        }

        // RAR5: 52 61 72 21 1A 07 01 00
        if (length >= 8 &&
            header[0] == 0x52.toByte() &&
            header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() &&
            header[3] == 0x21.toByte() &&
            header[4] == 0x1A.toByte() &&
            header[5] == 0x07.toByte() &&
            header[6] == 0x01.toByte() &&
            header[7] == 0x00.toByte()
        ) {
            return DetectedArchiveFormat.RAR5
        }

        // RAR4 (or older): 52 61 72 21 1A 07 00
        if (length >= 7 &&
            header[0] == 0x52.toByte() &&
            header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() &&
            header[3] == 0x21.toByte() &&
            header[4] == 0x1A.toByte() &&
            header[5] == 0x07.toByte() &&
            header[6] == 0x00.toByte()
        ) {
            return DetectedArchiveFormat.RAR4
        }

        // 7z: 37 7A BC AF 27 1C
        if (length >= 6 &&
            header[0] == 0x37.toByte() &&
            header[1] == 0x7A.toByte() &&
            header[2] == 0xBC.toByte() &&
            header[3] == 0xAF.toByte() &&
            header[4] == 0x27.toByte() &&
            header[5] == 0x1C.toByte()
        ) {
            return DetectedArchiveFormat.SEVEN_Z
        }

        return DetectedArchiveFormat.UNKNOWN
    }
}
