package com.example

import com.example.data.engine.ArchiveFormatDetector
import com.example.data.engine.DetectedArchiveFormat
import com.example.data.engine.DocumentErrorReason
import com.example.data.engine.DocumentOpenException
import com.example.data.engine.NaturalOrderComparator
import com.example.data.engine.ZipDocumentSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentEngineUnitTest {

    @Test
    fun naturalOrderComparator_sortsNumericPagesCorrectly() {
        val input = listOf("page_10.jpg", "page_2.jpg", "page_1.jpg", "page_20.jpg", "page_03.jpg")
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("page_1.jpg", "page_2.jpg", "page_03.jpg", "page_10.jpg", "page_20.jpg"),
            sorted
        )
    }

    @Test
    fun naturalOrderComparator_handlesPlainNumbersAndSubfolders() {
        val input = listOf(
            "cap1/10.png",
            "cap1/1.png",
            "cap1/2.png",
            "cap2/1.png",
            "cap10/1.png"
        )
        val sorted = input.sortedWith(NaturalOrderComparator)
        assertEquals(
            listOf("cap1/1.png", "cap1/2.png", "cap1/10.png", "cap2/1.png", "cap10/1.png"),
            sorted
        )
    }

    @Test
    fun archiveFormatDetector_identifiesCbzCbrPdfExtensionsCaseInsensitively() {
        assertEquals("CBZ", ArchiveFormatDetector.detectDisplayFormatFromFileName("comic.cbz"))
        assertEquals("CBZ", ArchiveFormatDetector.detectDisplayFormatFromFileName("Comic.CBZ"))
        assertEquals("CBZ", ArchiveFormatDetector.detectDisplayFormatFromFileName("Manga.Cbz"))
        assertEquals("CBR", ArchiveFormatDetector.detectDisplayFormatFromFileName("Issue01.CBR"))
        assertEquals("PDF", ArchiveFormatDetector.detectDisplayFormatFromFileName("Book.Pdf"))
        assertEquals(null, ArchiveFormatDetector.detectDisplayFormatFromFileName("readme.txt"))
        assertEquals(null, ArchiveFormatDetector.detectDisplayFormatFromFileName("archive.zip"))
    }

    @Test
    fun archiveFormatDetector_identifiesMagicBytes() {
        val pdf = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x37)
        val zip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        val rar4 = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00, 0x01)
        val rar5 = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)
        val sevenZ = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
        val unknown = byteArrayOf(0x00, 0x01, 0x02, 0x03)

        assertEquals(DetectedArchiveFormat.PDF, ArchiveFormatDetector.detectFromBytes(pdf))
        assertEquals(DetectedArchiveFormat.ZIP, ArchiveFormatDetector.detectFromBytes(zip))
        assertEquals(DetectedArchiveFormat.RAR4, ArchiveFormatDetector.detectFromBytes(rar4))
        assertEquals(DetectedArchiveFormat.RAR5, ArchiveFormatDetector.detectFromBytes(rar5))
        assertEquals(DetectedArchiveFormat.SEVEN_Z, ArchiveFormatDetector.detectFromBytes(sevenZ))
        assertEquals(DetectedArchiveFormat.UNKNOWN, ArchiveFormatDetector.detectFromBytes(unknown))
    }

    @Test
    fun archiveFormatDetector_filtersImageEntriesAndMacOsxProperly() {
        assertTrue(ArchiveFormatDetector.isSupportedImageName("chapter1/001.jpg"))
        assertTrue(ArchiveFormatDetector.isSupportedImageName("Cover.WEBP"))
        assertTrue(ArchiveFormatDetector.isSupportedImageName("vol1\\sub\\page_2.PNG"))
        assertFalse(ArchiveFormatDetector.isSupportedImageName("__MACOSX/._001.jpg"))
        assertFalse(ArchiveFormatDetector.isSupportedImageName("comic/__MACOSX/001.jpg"))
        assertFalse(ArchiveFormatDetector.isSupportedImageName("__macosx/folder/page1.png"))
        assertFalse(ArchiveFormatDetector.isSupportedImageName(".DS_Store"))
        assertFalse(ArchiveFormatDetector.isSupportedImageName("ComicInfo.xml"))
        assertFalse(ArchiveFormatDetector.isSupportedImageName("folder/.hidden.png"))
    }

    @Test
    fun zipDocumentSession_opensValidCbzWithSubfoldersAndIgnoresMacOsx() {
        val tempCbz = File.createTempFile("test_comic", ".cbz")
        try {
            ZipOutputStream(tempCbz.outputStream()).use { zos ->
                fun put(name: String, bytes: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
                put("__MACOSX/._001.jpg", byteArrayOf(1, 2, 3))
                put("ComicInfo.xml", "<ComicInfo/>".toByteArray())
                put("ch1/10.jpg", byteArrayOf(10))
                put("ch1/2.jpg", byteArrayOf(2))
                put("ch1/1.jpg", byteArrayOf(1))
            }

            assertEquals(DetectedArchiveFormat.ZIP, ArchiveFormatDetector.detectFromFile(tempCbz))
            ZipDocumentSession.open(tempCbz).use { session ->
                assertEquals(3, session.pageCount)
            }
        } finally {
            tempCbz.delete()
        }
    }

    @Test
    fun zipDocumentSession_rejectsEmptyAndCorruptCbzWithClearReasons() {
        val emptyCbz = File.createTempFile("empty_comic", ".cbz")
        val corruptCbz = File.createTempFile("corrupt_comic", ".cbz")
        try {
            ZipOutputStream(emptyCbz.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("__MACOSX/001.jpg"))
                zos.write(byteArrayOf(1, 2))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("readme.txt"))
                zos.write("no images".toByteArray())
                zos.closeEntry()
            }
            corruptCbz.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))

            try {
                ZipDocumentSession.open(emptyCbz)
                fail("Expected EMPTY_ARCHIVE")
            } catch (e: DocumentOpenException) {
                assertEquals(DocumentErrorReason.EMPTY_ARCHIVE, e.reason)
            }

            try {
                ZipDocumentSession.open(corruptCbz)
                fail("Expected CORRUPT")
            } catch (e: DocumentOpenException) {
                assertEquals(DocumentErrorReason.CORRUPT, e.reason)
            }
        } finally {
            emptyCbz.delete()
            corruptCbz.delete()
        }
    }
}
