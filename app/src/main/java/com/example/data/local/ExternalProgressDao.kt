package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ExternalProgressDao {

    @Query("SELECT * FROM external_progress WHERE stableId = :stableId LIMIT 1")
    suspend fun getById(stableId: String): ExternalProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ExternalProgressEntity)
}
