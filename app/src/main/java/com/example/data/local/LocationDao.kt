package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {

    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAllLocations(): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllLocations(): List<LocationEntity>

    @Query("SELECT * FROM locations WHERE uriString = :uriString LIMIT 1")
    suspend fun getLocationByUri(uriString: String): LocationEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM locations")
    suspend fun getMaxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(location: LocationEntity): Long

    @Query("UPDATE locations SET displayName = :newName WHERE uriString = :uriString")
    suspend fun renameLocation(uriString: String, newName: String)

    @Query("UPDATE locations SET lastCarouselIndex = :index WHERE uriString = :uriString")
    suspend fun updateCarouselIndex(uriString: String, index: Int)

    @Query("UPDATE locations SET isCollapsed = :collapsed WHERE uriString = :uriString")
    suspend fun updateCollapsed(uriString: String, collapsed: Boolean)

    @Query("DELETE FROM locations WHERE uriString = :uriString")
    suspend fun deleteLocation(uriString: String)
}
