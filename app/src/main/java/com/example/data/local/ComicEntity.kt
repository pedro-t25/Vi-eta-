package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "comics")
data class ComicEntity(
    @PrimaryKey val uriString: String,
    val title: String,
    val fileName: String,
    val relativeFolder: String,
    val format: String,
    val fileSize: Long,
    val lastModified: Long,
    val coverPath: String? = null,
    val coverFailed: Boolean = false,
    val totalPages: Int = 0,
    val lastPage: Int = 0,
    val folderUri: String
) {
    val progressFraction: Float
        get() = when {
            totalPages <= 0 -> 0f
            lastPage <= 0 -> 0f
            lastPage >= totalPages - 1 -> 1f
            else -> (lastPage + 1).toFloat() / totalPages.toFloat()
        }
}
