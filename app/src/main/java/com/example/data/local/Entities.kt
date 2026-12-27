package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
}

@Entity(
    tableName = "reciters",
    primaryKeys = ["id", "language"]
)
data class ReciterEntity(
    val id: Int,
    val language: String,
    val name: String,
    val letter: String
)

@Entity(
    tableName = "moshafs",
    primaryKeys = ["id", "reciterId", "language"],
    indices = [Index(value = ["reciterId", "language"])]
)
data class MoshafEntity(
    val id: Int,
    val reciterId: Int,
    val language: String,
    val name: String,
    val server: String,
    val surahTotal: Int,
    val surahListCsv: String
)

@Entity(
    tableName = "suwar",
    primaryKeys = ["id", "language"]
)
data class SurahEntity(
    val id: Int,
    val language: String,
    val name: String,
    val startPage: Int,
    val endPage: Int,
    val makkia: Int
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val reciterId: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["reciterId", "moshafId"]),
        Index(value = ["status"])
    ]
)
data class DownloadEntity(
    @PrimaryKey val key: String, // "$reciterId-$moshafId-$surahId"
    val reciterId: Int,
    val reciterName: String,
    val moshafId: Int,
    val moshafName: String,
    val surahId: Int,
    val surahName: String,
    val url: String,
    val status: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val storageMode: String, // "internal" or "saf"
    val localUri: String? = null,
    val folderName: String,
    val fileName: String,
    val errorMessage: String? = null,
    val workId: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey val id: Int = 1,
    val reciterId: Int,
    val reciterName: String,
    val moshafId: Int,
    val moshafName: String,
    val surahId: Int,
    val surahName: String,
    val positionMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "moshaf_files",
    primaryKeys = ["reciterId", "moshafId", "surahId"]
)
data class MoshafFileEntity(
    val reciterId: Int,
    val moshafId: Int,
    val surahId: Int,
    val url: String,
    val sizeBytes: Long = 0L,
    val displayTitle: String? = null,
    val isMultiSurah: Boolean = false
)
