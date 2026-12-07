package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ComicEntity
import com.example.data.local.LocationEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocationPersistenceTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun locations_persistRenameCarouselAndPreventDuplicates() = runTest {
        val locationDao = db.locationDao()
        val comicDao = db.comicDao()

        val loc1 = LocationEntity(uriString = "content://tree/comics", displayName = "Comics", sortOrder = 0)
        val loc2 = LocationEntity(uriString = "content://tree/manga", displayName = "Manga", sortOrder = 1)
        val duplicateLoc1 = LocationEntity(uriString = "content://tree/comics", displayName = "Duplicate", sortOrder = 2)

        locationDao.insertIfAbsent(loc1)
        locationDao.insertIfAbsent(loc2)
        locationDao.insertIfAbsent(duplicateLoc1)

        val allAfterInsert = locationDao.getAllLocations()
        assertEquals(2, allAfterInsert.size)
        assertEquals("Comics", allAfterInsert[0].displayName)
        assertEquals("Manga", allAfterInsert[1].displayName)

        locationDao.renameLocation("content://tree/manga", "Manga Favorito")
        locationDao.updateCarouselIndex("content://tree/manga", 7)
        locationDao.updateCollapsed("content://tree/manga", true)

        val updated = locationDao.getLocationByUri("content://tree/manga")
        assertEquals("Manga Favorito", updated?.displayName)
        assertEquals(7, updated?.lastCarouselIndex)
        assertEquals(true, updated?.isCollapsed)

        comicDao.upsert(
            ComicEntity(
                uriString = "content://tree/comics/doc1",
                title = "Issue 1",
                fileName = "issue1.cbr",
                relativeFolder = "",
                format = "CBR",
                fileSize = 1024L,
                lastModified = 100L,
                folderUri = "content://tree/comics",
                lastPage = 5,
                totalPages = 20
            )
        )
        comicDao.upsert(
            ComicEntity(
                uriString = "content://tree/comics/doc3",
                title = "Issue 2",
                fileName = "issue2.CBZ",
                relativeFolder = "",
                format = "CBZ",
                fileSize = 4096L,
                lastModified = 150L,
                folderUri = "content://tree/comics",
                lastPage = 0,
                totalPages = 24
            )
        )
        comicDao.upsert(
            ComicEntity(
                uriString = "content://tree/manga/doc2",
                title = "Vol 1",
                fileName = "vol1.pdf",
                relativeFolder = "",
                format = "PDF",
                fileSize = 2048L,
                lastModified = 200L,
                folderUri = "content://tree/manga",
                lastPage = 2,
                totalPages = 100
            )
        )

        val counts = comicDao.observeFolderFileCounts().first().associate { it.folderUri to it.count }
        assertEquals(2, counts["content://tree/comics"])
        assertEquals(1, counts["content://tree/manga"])

        val grouped = comicDao.observeAllComics().first().groupBy { it.folderUri }
        assertEquals(2, grouped["content://tree/comics"]?.size)
        assertEquals(1, grouped["content://tree/manga"]?.size)

        // Removing Manga from app must leave Comics and its reading progress untouched
        locationDao.deleteLocation("content://tree/manga")
        comicDao.deleteAllInFolder("content://tree/manga")

        assertNull(locationDao.getLocationByUri("content://tree/manga"))
        assertEquals(5, comicDao.getComicByUri("content://tree/comics/doc1")?.lastPage)
    }
}
