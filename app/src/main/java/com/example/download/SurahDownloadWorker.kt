package com.example.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.R
import com.example.TilawaApplication
import com.example.data.local.DownloadStatus
import com.example.ui.i18n.StorageMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.resume

class SurahDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val key = inputData.getString(KEY_DOWNLOAD_ID) ?: return@withContext Result.failure()
        val app = applicationContext as TilawaApplication
        val downloadDao = app.container.database.downloadDao()
        val httpClient = app.container.downloadHttpClient

        val entity = downloadDao.getByKey(key) ?: return@withContext Result.failure()
        if (entity.status == DownloadStatus.COMPLETED) return@withContext Result.success()
        if (entity.status == DownloadStatus.PAUSED) return@withContext Result.success()

        val tmpDir = File(applicationContext.filesDir, "quran_tmp").apply { mkdirs() }
        val partFile = File(tmpDir, "${entity.key}.part")

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        val notifId = key.hashCode().and(0x7FFFFFFF) + 2000

        try {
            setForeground(createForegroundInfo(notifId, entity.surahName, entity.reciterName, 0, true))
        } catch (_: Exception) {
            // Continue gracefully if OS defers foreground promotion
        }

        downloadDao.updateProgress(
            key = key,
            status = DownloadStatus.DOWNLOADING,
            downloaded = existingBytes,
            total = entity.totalBytes
        )

        try {
            val requestBuilder = Request.Builder()
                .url(entity.url)
                .header("Accept-Encoding", "identity") // Ensure original uncompressed MP3 bytes

            if (existingBytes > 0L) {
                requestBuilder.header("Range", "bytes=$existingBytes-")
            }

            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                val code = response.code
                val isPartial = code == 206
                val body = response.body ?: return@withContext Result.retry()

                // If server didn't honor Range or file is already complete
                if (code == 416 && existingBytes > 0L) {
                    val savedUri = finalizeFile(
                        partFile = partFile,
                        folderName = entity.folderName,
                        fileName = entity.fileName,
                        storageMode = entity.storageMode,
                        surahName = entity.surahName,
                        reciterName = entity.reciterName
                    )
                    downloadDao.markCompleted(
                        key = key,
                        localUri = savedUri,
                        downloaded = existingBytes,
                        total = existingBytes
                    )
                    return@withContext Result.success()
                }

                if (!response.isSuccessful) {
                    downloadDao.updateProgress(
                        key = key,
                        status = DownloadStatus.FAILED,
                        downloaded = existingBytes,
                        total = entity.totalBytes,
                        error = "HTTP $code"
                    )
                    return@withContext if (code in 500..599) Result.retry() else Result.failure()
                }

                val appendMode = isPartial && existingBytes > 0L
                if (!appendMode) {
                    existingBytes = 0L
                }

                val contentLength = body.contentLength()
                val totalBytes = when {
                    isPartial && contentLength > 0L -> existingBytes + contentLength
                    !isPartial && contentLength > 0L -> contentLength
                    entity.totalBytes > 0L -> entity.totalBytes
                    else -> -1L
                }

                var downloadedBytes = existingBytes
                var lastUiUpdateMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile, appendMode).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (isStopped) {
                                // Preserve partial file for seamless resume
                                val current = downloadDao.getByKey(key)
                                if (current?.status != DownloadStatus.PAUSED) {
                                    downloadDao.updateProgress(
                                        key = key,
                                        status = DownloadStatus.PAUSED,
                                        downloaded = downloadedBytes,
                                        total = totalBytes.coerceAtLeast(0L)
                                    )
                                }
                                return@withContext Result.success()
                            }

                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read

                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdateMs >= 350L) {
                                lastUiUpdateMs = now
                                val pct = if (totalBytes > 0L) {
                                    ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else -1

                                downloadDao.updateProgress(
                                    key = key,
                                    status = DownloadStatus.DOWNLOADING,
                                    downloaded = downloadedBytes,
                                    total = totalBytes.coerceAtLeast(0L)
                                )
                                try {
                                    setForeground(
                                        createForegroundInfo(
                                            notifId = notifId,
                                            surahName = entity.surahName,
                                            reciterName = entity.reciterName,
                                            progressPercent = pct.coerceAtLeast(0),
                                            indeterminate = pct < 0
                                        )
                                    )
                                } catch (_: Exception) {
                                }
                            }
                        }
                        output.flush()
                    }
                }

                val finalUri = finalizeFile(
                    partFile = partFile,
                    folderName = entity.folderName,
                    fileName = entity.fileName,
                    storageMode = entity.storageMode,
                    surahName = entity.surahName,
                    reciterName = entity.reciterName
                )

                val finalTotal = if (totalBytes > 0L) totalBytes else downloadedBytes
                downloadDao.markCompleted(
                    key = key,
                    localUri = finalUri,
                    downloaded = downloadedBytes,
                    total = finalTotal
                )
                return@withContext Result.success()
            }
        } catch (e: IOException) {
            // Network drop -> WorkManager retries automatically when connectivity returns
            val current = downloadDao.getByKey(key)
            if (current?.status != DownloadStatus.PAUSED) {
                downloadDao.updateProgress(
                    key = key,
                    status = DownloadStatus.QUEUED,
                    downloaded = if (partFile.exists()) partFile.length() else existingBytes,
                    total = entity.totalBytes,
                    error = e.localizedMessage
                )
            }
            return@withContext Result.retry()
        } catch (e: Exception) {
            downloadDao.updateProgress(
                key = key,
                status = DownloadStatus.FAILED,
                downloaded = if (partFile.exists()) partFile.length() else existingBytes,
                total = entity.totalBytes,
                error = e.localizedMessage
            )
            return@withContext Result.failure()
        }
    }

    private suspend fun finalizeFile(
        partFile: File,
        folderName: String,
        fileName: String,
        storageMode: String,
        surahName: String,
        reciterName: String
    ): String {
        if (storageMode == StorageMode.PHONE_MUSIC.code) {
            return saveToPublicMusic(
                partFile = partFile,
                fileName = fileName,
                surahName = surahName,
                reciterName = reciterName
            )
        }

        val internalReciterDir = File(File(applicationContext.filesDir, "quran"), folderName).apply {
            mkdirs()
        }
        val destFile = File(internalReciterDir, fileName)
        if (destFile.exists()) destFile.delete()
        if (!partFile.renameTo(destFile)) {
            FileInputStream(partFile).use { input ->
                FileOutputStream(destFile).use { out ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                }
            }
            partFile.delete()
        }
        return Uri.fromFile(destFile).toString()
    }

    private suspend fun saveToPublicMusic(
        partFile: File,
        fileName: String,
        surahName: String,
        reciterName: String
    ): String {
        val resolver = applicationContext.contentResolver
        val musicRelativePath = "${Environment.DIRECTORY_MUSIC}/"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

            // Replace any previous copy created by this app with the same display name in Music/
            runCatching {
                resolver.delete(
                    collection,
                    "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                    arrayOf(musicRelativePath, fileName)
                )
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, musicRelativePath)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.TITLE, surahName)
                put(MediaStore.Audio.Media.ARTIST, reciterName)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val itemUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("MediaStore failed to create file in Music/")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(partFile).use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                    out.flush()
                } ?: throw IllegalStateException("Unable to open output stream for MediaStore URI")

                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
                partFile.delete()
                return itemUri.toString()
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            if (!musicDir.exists()) musicDir.mkdirs()
            val destFile = File(musicDir, fileName)
            if (destFile.exists()) destFile.delete()

            FileInputStream(partFile).use { input ->
                FileOutputStream(destFile).use { out ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                    out.flush()
                }
            }
            partFile.delete()

            val scannedUri = suspendCancellableCoroutine<Uri?> { cont ->
                MediaScannerConnection.scanFile(
                    applicationContext,
                    arrayOf(destFile.absolutePath),
                    arrayOf("audio/mpeg")
                ) { _, uri ->
                    if (cont.isActive) cont.resume(uri)
                }
            }

            // Ensure Music app metadata (IS_MUSIC, TITLE, ARTIST) is written on API 24-28
            if (scannedUri != null) {
                runCatching {
                    val meta = ContentValues().apply {
                        put(MediaStore.Audio.Media.IS_MUSIC, 1)
                        put(MediaStore.Audio.Media.TITLE, surahName)
                        put(MediaStore.Audio.Media.ARTIST, reciterName)
                    }
                    resolver.update(scannedUri, meta, null, null)
                }
                return scannedUri.toString()
            }

            val fallbackValues = ContentValues().apply {
                @Suppress("DEPRECATION")
                put(MediaStore.MediaColumns.DATA, destFile.absolutePath)
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.TITLE, surahName)
                put(MediaStore.Audio.Media.ARTIST, reciterName)
            }
            val inserted = runCatching {
                resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, fallbackValues)
            }.getOrNull()
            return (inserted ?: Uri.fromFile(destFile)).toString()
        }
    }

    private fun createForegroundInfo(
        notifId: Int,
        surahName: String,
        reciterName: String,
        progressPercent: Int,
        indeterminate: Boolean
    ): ForegroundInfo {
        ensureNotificationChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tilawa)
            .setContentTitle(surahName)
            .setContentText(reciterName)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent, indeterminate)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.notification_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW
                )
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "tilawa_downloads_channel"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val WORK_QUEUE_NAME = "tilawa_download_queue"
    }
}
