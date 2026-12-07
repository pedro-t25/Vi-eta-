package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class FolderFileCount(
    val folderUri: String,
    val count: Int
)

@Dao
interface ComicDao {

    @Query("SELECT * FROM comics")
    fun observeAllComics(): Flow<List<ComicEntity>>

    @Query("SELECT * FROM comics WHERE folderUri = :folderUri")
    fun observeComicsByFolder(folderUri: String): Flow<List<ComicEntity>>

    @Query("SELECT folderUri, COUNT(*) AS count FROM comics GROUP BY folderUri")
    fun observeFolderFileCounts(): Flow<List<FolderFileCount>>

    @Query("SELECT DISTINCT folderUri FROM comics")
    suspend fun getDistinctFolderUris(): List<String>

    @Query("SELECT * FROM comics WHERE folderUri = :folderUri")
    suspend fun getComicsByFolder(folderUri: String): List<ComicEntity>

    @Query("SELECT * FROM comics WHERE uriString = :uriString LIMIT 1")
    suspend fun getComicByUri(uriString: String): ComicEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(comics: List<ComicEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(comic: ComicEntity)

    @Query("UPDATE comics SET coverPath = :coverPath, coverFailed = :failed, totalPages = CASE WHEN :totalPages > 0 THEN :totalPages ELSE totalPages END WHERE uriString = :uriString")
    suspend fun updateCoverResult(uriString: String, coverPath: String?, failed: Boolean, totalPages: Int)

    @Query("UPDATE comics SET lastPage = :lastPage, totalPages = CASE WHEN :totalPages > 0 THEN :totalPages ELSE totalPages END WHERE uriString = :uriString")
    suspend fun updateReadingProgress(uriString: String, lastPage: Int, totalPages: Int)

    @Query("DELETE FROM comics WHERE folderUri = :folderUri AND uriString NOT IN (:activeUris)")
    suspend fun deleteMissingInFolder(folderUri: String, activeUris: List<String>)

    @Query("DELETE FROM comics WHERE folderUri = :folderUri")
    suspend fun deleteAllInFolder(folderUri: String)
}
