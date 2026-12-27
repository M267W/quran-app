package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogDao {
    @Query("SELECT * FROM reciters WHERE language = :language")
    fun observeReciters(language: String): Flow<List<ReciterEntity>>

    @Query("SELECT * FROM reciters WHERE id = :reciterId AND language = :language LIMIT 1")
    fun observeReciter(reciterId: Int, language: String): Flow<ReciterEntity?>

    @Query("SELECT * FROM moshafs WHERE language = :language")
    fun observeMoshafs(language: String): Flow<List<MoshafEntity>>

    @Query("SELECT * FROM moshafs WHERE reciterId = :reciterId AND language = :language ORDER BY id ASC")
    fun observeMoshafsForReciter(reciterId: Int, language: String): Flow<List<MoshafEntity>>

    @Query("SELECT * FROM suwar WHERE language = :language ORDER BY id ASC")
    fun observeSuwar(language: String): Flow<List<SurahEntity>>

    @Query("SELECT COUNT(*) FROM reciters WHERE language = :language")
    suspend fun countReciters(language: String): Int

    @Query("SELECT COUNT(*) FROM suwar WHERE language = :language")
    suspend fun countSuwar(language: String): Int

    @Query("SELECT * FROM reciters WHERE language = :language AND id = :reciterId LIMIT 1")
    suspend fun getReciterOnce(reciterId: Int, language: String): ReciterEntity?

    @Query("SELECT * FROM moshafs WHERE language = :language AND reciterId = :reciterId ORDER BY id ASC")
    suspend fun getMoshafsForReciterOnce(reciterId: Int, language: String): List<MoshafEntity>

    @Query("SELECT * FROM suwar WHERE language = :language ORDER BY id ASC")
    suspend fun getSuwarOnce(language: String): List<SurahEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReciters(items: List<ReciterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMoshafs(items: List<MoshafEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuwar(items: List<SurahEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMoshafFiles(items: List<MoshafFileEntity>)

    @Query("SELECT * FROM moshaf_files")
    fun observeAllMoshafFiles(): Flow<List<MoshafFileEntity>>

    @Query("SELECT * FROM moshaf_files WHERE reciterId = :reciterId AND moshafId = :moshafId")
    suspend fun getMoshafFilesOnce(reciterId: Int, moshafId: Int): List<MoshafFileEntity>

    @Query("DELETE FROM moshaf_files WHERE reciterId = :reciterId AND moshafId = :moshafId")
    suspend fun clearMoshafFiles(reciterId: Int, moshafId: Int)

    @Query("DELETE FROM reciters WHERE language = :language AND id < 900000")
    suspend fun clearMp3QuranReciters(language: String)

    @Query("DELETE FROM moshafs WHERE language = :language AND reciterId < 900000")
    suspend fun clearMp3QuranMoshafs(language: String)

    @Query("DELETE FROM suwar WHERE language = :language")
    suspend fun clearSuwar(language: String)

    @Transaction
    suspend fun replaceCatalog(
        language: String,
        reciters: List<ReciterEntity>,
        moshafs: List<MoshafEntity>,
        suwar: List<SurahEntity>
    ) {
        clearMp3QuranReciters(language)
        clearMp3QuranMoshafs(language)
        clearSuwar(language)
        insertReciters(reciters)
        insertMoshafs(moshafs)
        insertSuwar(suwar)
    }

    @Query("DELETE FROM reciters WHERE id = :reciterId")
    suspend fun deleteReciterAllLanguages(reciterId: Int)

    @Query("DELETE FROM moshafs WHERE reciterId = :reciterId")
    suspend fun deleteMoshafsForReciterAllLanguages(reciterId: Int)

    @Transaction
    suspend fun deleteCatalogReciter(reciterId: Int) {
        deleteReciterAllLanguages(reciterId)
        deleteMoshafsForReciterAllLanguages(reciterId)
    }

    @Transaction
    suspend fun upsertCustomReciter(
        reciter: ReciterEntity,
        moshaf: MoshafEntity,
        files: List<MoshafFileEntity>
    ) {
        insertReciters(listOf(reciter))
        insertMoshafs(listOf(moshaf))
        clearMoshafFiles(reciter.id, moshaf.id)
        insertMoshafFiles(files)
    }
}

@Dao
interface FavoriteDao {
    @Query("SELECT reciterId FROM favorites")
    fun observeFavoriteIds(): Flow<List<Int>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE reciterId = :reciterId")
    suspend fun removeFavorite(reciterId: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE reciterId = :reciterId)")
    suspend fun isFavorite(reciterId: Int): Boolean
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY updatedAt DESC")
    fun observeAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE reciterId = :reciterId AND moshafId = :moshafId ORDER BY surahId ASC")
    fun observeDownloadsForMoshaf(reciterId: Int, moshafId: Int): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE reciterId = :reciterId")
    suspend fun getByReciter(reciterId: Int): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE status IN (:statuses)")
    suspend fun getByStatuses(statuses: List<String>): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<DownloadEntity>)

    @Query(
        "UPDATE downloads SET status = :status, downloadedBytes = :downloaded, totalBytes = :total, " +
            "errorMessage = :error, updatedAt = :updatedAt WHERE `key` = :key"
    )
    suspend fun updateProgress(
        key: String,
        status: String,
        downloaded: Long,
        total: Long,
        error: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE downloads SET status = :status, localUri = :localUri, downloadedBytes = :downloaded, " +
            "totalBytes = :total, errorMessage = NULL, updatedAt = :updatedAt WHERE `key` = :key"
    )
    suspend fun markCompleted(
        key: String,
        status: String = DownloadStatus.COMPLETED,
        localUri: String,
        downloaded: Long,
        total: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET status = :status, workId = :workId, updatedAt = :updatedAt WHERE `key` = :key")
    suspend fun updateStatusAndWorkId(
        key: String,
        status: String,
        workId: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM downloads WHERE `key` = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM downloads WHERE reciterId = :reciterId")
    suspend fun deleteByReciter(reciterId: Int)

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()
}

@Dao
interface PlaybackHistoryDao {
    @Query("SELECT * FROM playback_history WHERE id = 1 LIMIT 1")
    fun observeLastPlayed(): Flow<PlaybackHistoryEntity?>

    @Query("SELECT * FROM playback_history WHERE id = 1 LIMIT 1")
    suspend fun getLastPlayedOnce(): PlaybackHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLastPlayed(entity: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history")
    suspend fun clearAll()
}
