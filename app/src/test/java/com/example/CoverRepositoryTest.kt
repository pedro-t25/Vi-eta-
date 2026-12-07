package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ComicEntity
import com.example.data.repository.CoverRepository
import com.example.data.repository.CoverStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoverRepositoryTest {

    @Test
    fun coverRepository_reloadsWebpFromDiskAfterRestartAndNeverCachesPlaceholderOnFailure() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coverDir = File(context.cacheDir, "covers").apply {
            deleteRecursively()
            mkdirs()
        }

        val repo1 = CoverRepository(context) { _, _, _ -> }

        val validComic = ComicEntity(
            uriString = "content://test/comic1.cbr",
            title = "Comic 1",
            fileName = "comic1.cbr",
            relativeFolder = "",
            format = "CBR",
            fileSize = 12345L,
            lastModified = 99999L,
            folderUri = "content://test"
        )
        val brokenComic = ComicEntity(
            uriString = "content://test/nonexistent.cbr",
            title = "Broken",
            fileName = "nonexistent.cbr",
            relativeFolder = "",
            format = "CBR",
            fileSize = 555L,
            lastModified = 111L,
            folderUri = "content://test"
        )

        // Pre-write a valid WebP disk cache entry keyed by URI|size|mtime
        val key = repo1.cacheKeyFor(validComic)
        val sha = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val webpFile = File(coverDir, "$sha.webp")
        val sampleBmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        FileOutputStream(webpFile).use { fos ->
            @Suppress("DEPRECATION")
            sampleBmp.compress(Bitmap.CompressFormat.WEBP, 85, fos)
        }

        assertEquals(webpFile.absolutePath, repo1.getValidDiskCachePath(validComic.uriString, validComic.fileSize, validComic.lastModified))

        // Key must invalidate when size or lastModified changes
        assertNull(repo1.getValidDiskCachePath(validComic.uriString, validComic.fileSize + 1, validComic.lastModified))
        assertNull(repo1.getValidDiskCachePath(validComic.uriString, validComic.fileSize, validComic.lastModified + 1))

        // Fresh CoverRepository (simulating app reopen / empty LruCache) reloads from disk
        repo1.ensureCoverLoaded(validComic, 300, 420)
        repo1.ensureCoverLoaded(brokenComic, 300, 420)

        var loaded = repo1.getCachedBitmap(validComic)
        var brokenState = repo1.coverStates.value[repo1.cacheKeyFor(brokenComic)]
        var attempts = 0
        while ((loaded == null || brokenState !is CoverStatus.Failed) && attempts < 100) {
            Thread.sleep(25)
            loaded = repo1.getCachedBitmap(validComic)
            brokenState = repo1.coverStates.value[repo1.cacheKeyFor(brokenComic)]
            attempts++
        }

        assertNotNull(loaded)
        assertTrue(repo1.coverStates.value[key] is CoverStatus.Ready)
        assertTrue(brokenState is CoverStatus.Failed)
        // Broken file must never cache a placeholder in LruCache or disk
        assertNull(repo1.getCachedBitmap(brokenComic))
        assertNull(repo1.getValidDiskCachePath(brokenComic.uriString, brokenComic.fileSize, brokenComic.lastModified))
    }
}
