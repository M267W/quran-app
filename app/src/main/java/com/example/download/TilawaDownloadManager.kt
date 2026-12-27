package com.example.download

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.MoshafItem
import com.example.data.QuranUrlBuilder
import com.example.data.ReciterItem
import com.example.data.SurahInfo
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import com.example.data.local.UserSettings
import com.example.data.remote.ArchiveOrgApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class TilawaDownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    private val networkConstraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    suspend fun enqueueSurah(
        reciter: ReciterItem,
        moshaf: MoshafItem,
        surah: SurahInfo,
        settings: UserSettings
    ) = withContext(Dispatchers.IO) {
        val key = QuranUrlBuilder.downloadKey(reciter.id, moshaf.id, surah.id)
        val existing = downloadDao.getByKey(key)
        val expectedUrl = moshaf.buildAudioUrl(surah.id)
        if (existing?.status == DownloadStatus.COMPLETED &&
            existing.url == expectedUrl &&
            isLocalUriAccessible(existing.localUri)
        ) {
            return@withContext
        }

        val folderName = "r${reciter.id}_${QuranUrlBuilder.sanitizeFileName(reciter.name)}"
        val padded = surah.id.toString().padStart(3, '0')
        val fileName = "r${reciter.id}_m${moshaf.id}_${padded}.mp3"

        val workRequest = buildWorkRequest(key, settings.safTreeUri)

        val entity = (existing ?: DownloadEntity(
            key = key,
            reciterId = reciter.id,
            reciterName = reciter.name,
            moshafId = moshaf.id,
            moshafName = moshaf.name,
            surahId = surah.id,
            surahName = surah.name,
            url = moshaf.buildAudioUrl(surah.id),
            status = DownloadStatus.QUEUED,
            storageMode = settings.storageMode.code,
            folderName = folderName,
            fileName = fileName
        )).copy(
            url = moshaf.buildAudioUrl(surah.id),
            folderName = folderName,
            fileName = fileName,
            status = DownloadStatus.QUEUED,
            workId = workRequest.id.toString(),
            errorMessage = null,
            storageMode = settings.storageMode.code,
            updatedAt = System.currentTimeMillis()
        )
        downloadDao.upsert(entity)

        workManager.enqueueUniqueWork(
            "dl_$key",
            ExistingWorkPolicy.REPLACE,
            workRequest
        )
    }

    suspend fun enqueueAllForMoshaf(
        reciter: ReciterItem,
        moshaf: MoshafItem,
        suwarMap: Map<Int, SurahInfo>,
        settings: UserSettings
    ) = withContext(Dispatchers.IO) {
        val existingForMoshaf = downloadDao.getByReciter(reciter.id)
            .filter { it.moshafId == moshaf.id }
            .associateBy { it.surahId }

        val folderName = "r${reciter.id}_${QuranUrlBuilder.sanitizeFileName(reciter.name)}"
        val workRequests = mutableListOf<androidx.work.OneTimeWorkRequest>()
        val entities = mutableListOf<DownloadEntity>()

        moshaf.surahIds.sorted().forEach { surahId ->
            val expectedUrl = moshaf.buildAudioUrl(surahId)
            val existing = existingForMoshaf[surahId]
            if (existing?.status == DownloadStatus.COMPLETED &&
                existing.url == expectedUrl &&
                isLocalUriAccessible(existing.localUri)
            ) {
                return@forEach
            }
            val key = QuranUrlBuilder.downloadKey(reciter.id, moshaf.id, surahId)
            val surahName = moshaf.displayTitles[surahId] ?: suwarMap[surahId]?.name ?: "#$surahId"
            val padded = surahId.toString().padStart(3, '0')
            val fileName = "r${reciter.id}_m${moshaf.id}_${padded}.mp3"
            val req = buildWorkRequest(key, settings.safTreeUri)

            workRequests += req
            entities += (existing ?: DownloadEntity(
                key = key,
                reciterId = reciter.id,
                reciterName = reciter.name,
                moshafId = moshaf.id,
                moshafName = moshaf.name,
                surahId = surahId,
                surahName = surahName,
                url = expectedUrl,
                status = DownloadStatus.QUEUED,
                storageMode = settings.storageMode.code,
                folderName = folderName,
                fileName = fileName
            )).copy(
                url = expectedUrl,
                folderName = folderName,
                fileName = fileName,
                status = DownloadStatus.QUEUED,
                workId = req.id.toString(),
                errorMessage = null,
                storageMode = settings.storageMode.code,
                updatedAt = System.currentTimeMillis()
            )
        }

        if (entities.isNotEmpty()) {
            downloadDao.upsertAll(entities)
            // Chain work requests sequentially so downloads stay orderly, gentle on bandwidth & battery
            var continuation = workManager.beginUniqueWork(
                "${SurahDownloadWorker.WORK_QUEUE_NAME}_${reciter.id}_${moshaf.id}",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                workRequests.first()
            )
            workRequests.drop(1).forEach { req ->
                continuation = continuation.then(req)
            }
            continuation.enqueue()
        }
    }

    suspend fun pauseDownload(key: String) = withContext(Dispatchers.IO) {
        val entity = downloadDao.getByKey(key) ?: return@withContext
        downloadDao.updateStatusAndWorkId(key, DownloadStatus.PAUSED, null)
        entity.workId?.let { id ->
            runCatching { workManager.cancelWorkById(UUID.fromString(id)) }
        }
        workManager.cancelUniqueWork("dl_$key")
    }

    suspend fun resumeDownload(key: String, safTreeUri: String?) = withContext(Dispatchers.IO) {
        val entity = downloadDao.getByKey(key) ?: return@withContext
        if (entity.status == DownloadStatus.COMPLETED) return@withContext
        val req = buildWorkRequest(key, safTreeUri)
        downloadDao.updateStatusAndWorkId(key, DownloadStatus.QUEUED, req.id.toString())
        workManager.enqueueUniqueWork("dl_$key", ExistingWorkPolicy.REPLACE, req)
    }

    suspend fun pauseAllActive() = withContext(Dispatchers.IO) {
        val active = downloadDao.getByStatuses(listOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING))
        active.forEach { entity ->
            downloadDao.updateStatusAndWorkId(entity.key, DownloadStatus.PAUSED, null)
            entity.workId?.let { id ->
                runCatching { workManager.cancelWorkById(UUID.fromString(id)) }
            }
            workManager.cancelUniqueWork("dl_${entity.key}")
        }
    }

    suspend fun resumeAllPausedOrFailed(safTreeUri: String?) = withContext(Dispatchers.IO) {
        val pending = downloadDao.getByStatuses(listOf(DownloadStatus.PAUSED, DownloadStatus.FAILED))
            .sortedWith(compareBy({ it.reciterId }, { it.moshafId }, { it.surahId }))
        if (pending.isEmpty()) return@withContext

        val reqs = pending.map { entity ->
            val req = buildWorkRequest(entity.key, safTreeUri)
            downloadDao.updateStatusAndWorkId(entity.key, DownloadStatus.QUEUED, req.id.toString())
            req
        }
        var continuation = workManager.beginUniqueWork(
            "${SurahDownloadWorker.WORK_QUEUE_NAME}_resume_all",
            ExistingWorkPolicy.REPLACE,
            reqs.first()
        )
        reqs.drop(1).forEach { req -> continuation = continuation.then(req) }
        continuation.enqueue()
    }

    suspend fun deleteDownload(key: String) = withContext(Dispatchers.IO) {
        val entity = downloadDao.getByKey(key)
        if (entity != null) {
            entity.workId?.let { id ->
                runCatching { workManager.cancelWorkById(UUID.fromString(id)) }
            }
            workManager.cancelUniqueWork("dl_$key")
            deletePhysicalFile(entity.localUri)
            File(File(context.filesDir, "quran_tmp"), "${entity.key}.part").delete()
        }
        downloadDao.deleteByKey(key)
    }

    suspend fun deleteAllForReciter(reciterId: Int) = withContext(Dispatchers.IO) {
        val items = downloadDao.getByReciter(reciterId)
        items.forEach { entity ->
            entity.workId?.let { id ->
                runCatching { workManager.cancelWorkById(UUID.fromString(id)) }
            }
            workManager.cancelUniqueWork("dl_${entity.key}")
            deletePhysicalFile(entity.localUri)
            File(File(context.filesDir, "quran_tmp"), "${entity.key}.part").delete()
        }
        downloadDao.deleteByReciter(reciterId)
    }

    suspend fun deleteLegacyMaherFiles() = withContext(Dispatchers.IO) {
        val oldId = ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID
        val newPrefix = "r${ArchiveOrgApi.MAHER_RECITER_ID}_"
        deleteAllForReciter(oldId)

        val quranDir = File(context.filesDir, "quran")
        quranDir.listFiles()?.forEach { entry ->
            val name = entry.name
            if (name.startsWith(newPrefix)) return@forEach
            val isLegacyMaher = name.startsWith("r${oldId}_") ||
                name.contains("المعيقلي") ||
                name.contains("Muaiqly", ignoreCase = true) ||
                name.contains("Meaqli", ignoreCase = true)
            if (isLegacyMaher) {
                entry.deleteRecursively()
            }
        }

        val tmpDir = File(context.filesDir, "quran_tmp")
        tmpDir.listFiles()?.forEach { part ->
            if (part.name.startsWith("${oldId}-")) {
                part.delete()
            }
        }
    }

    suspend fun purgeAllDownloadedAudio() = withContext(Dispatchers.IO) {
        workManager.cancelAllWorkByTag("tilawa_download")
        File(context.filesDir, "quran").deleteRecursively()
        File(context.filesDir, "quran_tmp").deleteRecursively()
        context.cacheDir.listFiles()?.forEach { file ->
            if (file.name.contains("exo", ignoreCase = true) || file.name.endsWith(".mp3", ignoreCase = true)) {
                file.deleteRecursively()
            }
        }
        downloadDao.deleteAll()
    }

    private fun deletePhysicalFile(localUriStr: String?) {
        if (localUriStr.isNullOrBlank()) return
        runCatching {
            val uri = Uri.parse(localUriStr)
            when (uri.scheme) {
                "file" -> uri.path?.let { File(it).delete() }
                "content" -> DocumentFile.fromSingleUri(context, uri)?.delete()
            }
        }
    }

    fun isLocalUriAccessible(localUriStr: String?): Boolean {
        if (localUriStr.isNullOrBlank()) return false
        return runCatching {
            val uri = Uri.parse(localUriStr)
            when (uri.scheme) {
                "file" -> uri.path?.let { File(it).let { f -> f.exists() && f.length() > 0L } } ?: false
                "content" -> DocumentFile.fromSingleUri(context, uri)?.exists() == true
                else -> false
            }
        }.getOrDefault(false)
    }

    private fun buildWorkRequest(key: String, safTreeUri: String?) =
        OneTimeWorkRequestBuilder<SurahDownloadWorker>()
            .setConstraints(networkConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    SurahDownloadWorker.KEY_DOWNLOAD_ID to key,
                    SurahDownloadWorker.KEY_SAF_TREE_URI to safTreeUri
                )
            )
            .addTag("tilawa_download")
            .build()
}
