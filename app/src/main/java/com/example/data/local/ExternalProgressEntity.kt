package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "external_progress")
data class ExternalProgressEntity(
    @PrimaryKey val stableId: String,
    val lastPage: Int = 0,
    val totalPages: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)
