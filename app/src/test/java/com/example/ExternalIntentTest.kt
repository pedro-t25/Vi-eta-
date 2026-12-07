package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.engine.ArchiveFormatDetector
import com.example.data.engine.DetectedArchiveFormat
import com.example.data.engine.DocumentErrorReason
import com.example.data.engine.DocumentOpenException
import com.example.data.local.AppDatabase
import com.example.data.local.ExternalProgressEntity
import com.example.data.repository.CoverRepository
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExternalIntentTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: LibraryRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val coverRepo = CoverRepository(context) { _, _, _ -> }
        repository = LibraryRepository(
            context = context,
            comicDao = db.comicDao(),
            locationDao = db.locationDao(),
            coverRepository = coverRepo,
            externalProgressDao = db.externalProgressDao()
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun externalProgress_persistsWithoutPollutingLibraryOrLocations() = runTest {
        db.externalProgressDao().upsert(
            ExternalProgressEntity(
                stableId = "ext_fp_abc123",
                lastPage = 9,
                totalPages = 24
            )
        )

        val saved = db.externalProgressDao().getById("ext_fp_abc123")
        assertEquals(9, saved?.lastPage)
        assertEquals(24, saved?.totalPages)

        assertTrue(db.comicDao().observeAllComics().first().isEmpty())
        assertTrue(db.locationDao().getAllLocations().isEmpty())
    }

    @Test
    fun externalOpen_usesFileHeaderAndRejectsMismatchedOrUnsupportedContent() = runTest {
        val fakePdf = File(context.cacheDir, "fake_named_pdf.pdf").apply {
            writeBytes("<html>not a pdf</html>".toByteArray())
        }
        try {
            try {
                repository.openExternalDocument(Uri.fromFile(fakePdf))
                fail("Expected UNSUPPORTED_FORMAT when file header is invalid")
            } catch (e: DocumentOpenException) {
                assertEquals(DocumentErrorReason.UNSUPPORTED_FORMAT, e.reason)
            }
            assertTrue(db.comicDao().observeAllComics().first().isEmpty())
            assertTrue(db.locationDao().getAllLocations().isEmpty())
        } finally {
            fakePdf.delete()
        }
    }

    @Test
    fun detectFromStream_detectsPdfWithLeadingBytes() {
        val bytes = ("\r\n  %PDF-1.6\n").toByteArray()
        assertEquals(
            DetectedArchiveFormat.PDF,
            ArchiveFormatDetector.detectFromStream(ByteArrayInputStream(bytes))
        )
    }
}
