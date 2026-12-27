package com.example.data

import com.example.data.local.CatalogDao
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.FavoriteDao
import com.example.data.local.FavoriteEntity
import com.example.data.local.MoshafEntity
import com.example.data.local.MoshafFileEntity
import com.example.data.local.PlaybackHistoryDao
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.ReciterEntity
import com.example.data.local.SurahEntity
import com.example.data.remote.ArchiveOrgApi
import com.example.data.remote.Mp3QuranApi
import com.example.ui.i18n.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface SyncResult {
    data object Success : SyncResult
    data class Error(val message: String?) : SyncResult
}

class QuranRepository(
    private val api: Mp3QuranApi,
    private val archiveApi: ArchiveOrgApi,
    private val httpClient: OkHttpClient,
    private val catalogDao: CatalogDao,
    private val favoriteDao: FavoriteDao,
    private val downloadDao: DownloadDao,
    private val historyDao: PlaybackHistoryDao
) {
    fun observeReciters(language: AppLanguage): Flow<List<ReciterItem>> =
        combine(
            catalogDao.observeReciters(language.code),
            catalogDao.observeMoshafs(language.code),
            catalogDao.observeAllMoshafFiles(),
            favoriteDao.observeFavoriteIds()
        ) { reciters, moshafs, customFiles, favoriteIds ->
            val favSet = favoriteIds.toSet()
            val moshafMap = moshafs.groupBy { it.reciterId }
            val filesMap = customFiles.groupBy { it.reciterId to it.moshafId }

            val mapped = reciters.mapNotNull { reciter ->
                val list = moshafMap[reciter.id].orEmpty().map { m ->
                    val fileEntries = filesMap[m.reciterId to m.id].orEmpty()
                    MoshafItem(
                        id = m.id,
                        reciterId = m.reciterId,
                        name = m.name,
                        server = m.server,
                        surahTotal = m.surahTotal,
                        surahIds = QuranUrlBuilder.parseTrackList(m.surahListCsv),
                        customUrls = fileEntries.associate { it.surahId to it.url },
                        fileSizes = fileEntries.filter { it.sizeBytes > 0L }.associate { it.surahId to it.sizeBytes },
                        displayTitles = fileEntries.mapNotNull { e ->
                            e.displayTitle?.takeIf { it.isNotBlank() }?.let { e.surahId to it }
                        }.toMap(),
                        multiSurahIds = fileEntries.filter { it.isMultiSurah }.map { it.surahId }.toSet()
                    )
                }.filter { it.surahIds.isNotEmpty() && it.server.isNotBlank() }

                if (list.isEmpty()) return@mapNotNull null

                val firstLetter = reciter.letter.trim().ifEmpty {
                    reciter.name.trim().take(1)
                }
                ReciterItem(
                    id = reciter.id,
                    name = reciter.name.trim(),
                    letter = firstLetter,
                    moshafs = QuranUrlBuilder.sortMoshafsByHighestQuality(list),
                    isFavorite = reciter.id in favSet
                )
            }
            QuranUrlBuilder.sortRecitersAlphabetically(mapped, language)
        }

    fun observeReciterDetail(reciterId: Int, language: AppLanguage): Flow<ReciterItem?> =
        combine(
            catalogDao.observeReciter(reciterId, language.code),
            catalogDao.observeMoshafsForReciter(reciterId, language.code),
            catalogDao.observeAllMoshafFiles(),
            favoriteDao.observeFavoriteIds()
        ) { reciter, moshafs, customFiles, favoriteIds ->
            if (reciter == null) return@combine null
            val filesMap = customFiles.groupBy { it.reciterId to it.moshafId }
            val mappedMoshafs = moshafs.map { m ->
                val fileEntries = filesMap[m.reciterId to m.id].orEmpty()
                MoshafItem(
                    id = m.id,
                    reciterId = m.reciterId,
                    name = m.name,
                    server = m.server,
                    surahTotal = m.surahTotal,
                    surahIds = QuranUrlBuilder.parseTrackList(m.surahListCsv),
                    customUrls = fileEntries.associate { it.surahId to it.url },
                    fileSizes = fileEntries.filter { it.sizeBytes > 0L }.associate { it.surahId to it.sizeBytes },
                    displayTitles = fileEntries.mapNotNull { e ->
                        e.displayTitle?.takeIf { it.isNotBlank() }?.let { e.surahId to it }
                    }.toMap(),
                    multiSurahIds = fileEntries.filter { it.isMultiSurah }.map { it.surahId }.toSet()
                )
            }.filter { it.surahIds.isNotEmpty() && it.server.isNotBlank() }

            ReciterItem(
                id = reciter.id,
                name = reciter.name.trim(),
                letter = reciter.letter.trim().ifEmpty { reciter.name.trim().take(1) },
                moshafs = QuranUrlBuilder.sortMoshafsByHighestQuality(mappedMoshafs),
                isFavorite = reciter.id in favoriteIds
            )
        }

    fun observeSuwar(language: AppLanguage): Flow<List<SurahInfo>> =
        catalogDao.observeSuwar(language.code).map { list ->
            list.map {
                SurahInfo(
                    id = it.id,
                    name = it.name.trim(),
                    startPage = it.startPage,
                    endPage = it.endPage,
                    makkia = it.makkia == 1
                )
            }
        }

    fun observeAllDownloads(): Flow<List<DownloadEntity>> = downloadDao.observeAllDownloads()

    fun observeDownloadsForMoshaf(reciterId: Int, moshafId: Int): Flow<Map<Int, DownloadEntity>> =
        downloadDao.observeDownloadsForMoshaf(reciterId, moshafId).map { list ->
            list.associateBy { it.surahId }
        }

    fun observeLastPlayed(): Flow<PlaybackHistoryEntity?> = historyDao.observeLastPlayed()

    suspend fun saveLastPlayed(track: PlayableTrack, positionMs: Long = 0L) {
        historyDao.saveLastPlayed(
            PlaybackHistoryEntity(
                id = 1,
                reciterId = track.reciterId,
                reciterName = track.reciterName,
                moshafId = track.moshafId,
                moshafName = track.moshafName,
                surahId = track.surahId,
                surahName = track.surahName,
                positionMs = positionMs,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun hasCachedCatalog(language: AppLanguage): Boolean =
        catalogDao.countReciters(language.code) > 0 && catalogDao.countSuwar(language.code) > 0

    suspend fun hasCachedAlaaAqel(language: AppLanguage): Boolean =
        catalogDao.getReciterOnce(ArchiveOrgApi.ALAA_AQEL_RECITER_ID, language.code) != null &&
            catalogDao.getMoshafFilesOnce(
                ArchiveOrgApi.ALAA_AQEL_RECITER_ID,
                ArchiveOrgApi.ALAA_AQEL_MOSHAF_ID
            ).isNotEmpty()

    suspend fun hasCachedMaher(language: AppLanguage): Boolean =
        catalogDao.getReciterOnce(ArchiveOrgApi.MAHER_RECITER_ID, language.code) != null &&
            catalogDao.getMoshafFilesOnce(
                ArchiveOrgApi.MAHER_RECITER_ID,
                ArchiveOrgApi.MAHER_MOSHAF_ID
            ).isNotEmpty()

    /**
     * Fetches the real MP3 file list from https://archive.org/metadata/Maher_AL_Muaiqly and adds
     * "ماهر المعيقلي" using the leading 3-digit surah number from each MP3 file name.
     */
    suspend fun syncMaherFromArchive(language: AppLanguage): SyncResult = withContext(Dispatchers.IO) {
        try {
            val metadata = archiveApi.getItemMetadata(ArchiveOrgApi.MAHER_ITEM_ID)
            val originals = metadata.files.filter { file ->
                file.name.endsWith(".mp3", ignoreCase = true) &&
                    (file.source == null || file.source.equals("original", ignoreCase = true))
            }

            val entriesBySurah = linkedMapOf<Int, MoshafFileEntity>()
            originals.sortedBy { it.name }.forEach { file ->
                val surahId = QuranUrlBuilder.parseLeadingThreeDigitSurah(file.name)
                    ?: return@forEach
                if (surahId in entriesBySurah) return@forEach

                val encodedName = file.name.split("/").joinToString("/") { segment ->
                    QuranUrlBuilder.encodeUrlPathSegment(segment)
                }
                val url = "${ArchiveOrgApi.MAHER_DOWNLOAD_BASE}$encodedName"
                val sizeBytes = file.size?.toLongOrNull() ?: 0L

                entriesBySurah[surahId] = MoshafFileEntity(
                    reciterId = ArchiveOrgApi.MAHER_RECITER_ID,
                    moshafId = ArchiveOrgApi.MAHER_MOSHAF_ID,
                    surahId = surahId,
                    url = url,
                    sizeBytes = sizeBytes,
                    displayTitle = null,
                    isMultiSurah = false
                )
            }

            val matchedFiles = entriesBySurah.values.sortedBy { it.surahId }
            if (matchedFiles.isEmpty()) {
                return@withContext SyncResult.Error("No matched MP3 files in archive.org/${ArchiveOrgApi.MAHER_ITEM_ID}")
            }

            val reciterName = when (language) {
                AppLanguage.ARABIC -> "ماهر المعيقلي"
                AppLanguage.FRENCH, AppLanguage.ENGLISH -> "Maher Al-Muaiqly"
            }
            val letter = when (language) {
                AppLanguage.ARABIC -> "م"
                AppLanguage.FRENCH, AppLanguage.ENGLISH -> "M"
            }
            val moshafName = when (language) {
                AppLanguage.ARABIC -> "حفص عن عاصم - مرتل (archive.org)"
                AppLanguage.FRENCH -> "Hafs 'an 'Asim - Murattal (archive.org)"
                AppLanguage.ENGLISH -> "Hafs 'an Asim - Murattal (archive.org)"
            }

            catalogDao.upsertCustomReciter(
                reciter = ReciterEntity(
                    id = ArchiveOrgApi.MAHER_RECITER_ID,
                    language = language.code,
                    name = reciterName,
                    letter = letter
                ),
                moshaf = MoshafEntity(
                    id = ArchiveOrgApi.MAHER_MOSHAF_ID,
                    reciterId = ArchiveOrgApi.MAHER_RECITER_ID,
                    language = language.code,
                    name = moshafName,
                    server = ArchiveOrgApi.MAHER_DOWNLOAD_BASE,
                    surahTotal = matchedFiles.size,
                    surahListCsv = matchedFiles.joinToString(",") { it.surahId.toString() }
                ),
                files = matchedFiles
            )
            SyncResult.Success
        } catch (e: Exception) {
            SyncResult.Error(e.localizedMessage)
        }
    }

    suspend fun removeOldMaherMp3QuranData() = withContext(Dispatchers.IO) {
        catalogDao.deleteCatalogReciter(ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID)
        if (favoriteDao.isFavorite(ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID)) {
            favoriteDao.removeFavorite(ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID)
            favoriteDao.addFavorite(FavoriteEntity(reciterId = ArchiveOrgApi.MAHER_RECITER_ID))
        }
        if (historyDao.getLastPlayedOnce()?.reciterId == ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID) {
            historyDao.clearAll()
        }
    }

    /**
     * Fetches the real file list from https://archive.org/metadata/20230912_20230912_0800 and adds
     * "علاء عقل" (Hafs) by matching Arabic surah names inside the file names (never leading numbers).
     * Labels multi-surah compilations clearly and skips dua/ruqyah files.
     */
    suspend fun syncAlaaAqelFromArchive(language: AppLanguage): SyncResult = withContext(Dispatchers.IO) {
        try {
            // Always match against real Arabic surah names from mp3quran.net/api/v3/suwar?language=ar
            var arabicSuwar = catalogDao.getSuwarOnce(AppLanguage.ARABIC.code)
            if (arabicSuwar.isEmpty()) {
                val suwarResp = api.getSuwar(AppLanguage.ARABIC.apiCode)
                arabicSuwar = suwarResp.suwar
                    .filter { it.id in 1..114 }
                    .sortedBy { it.id }
                    .map { s ->
                        SurahEntity(
                            id = s.id,
                            language = AppLanguage.ARABIC.code,
                            name = s.name.trim(),
                            startPage = s.startPage ?: 0,
                            endPage = s.endPage ?: 0,
                            makkia = s.makkia ?: 0
                        )
                    }
            }
            if (arabicSuwar.isEmpty()) {
                return@withContext SyncResult.Error("Arabic surah list unavailable for matching")
            }

            val metadata = archiveApi.getItemMetadata(ArchiveOrgApi.ALAA_AQEL_ITEM_ID)
            val originals = metadata.files.filter { file ->
                file.name.endsWith(".mp3", ignoreCase = true) &&
                    (file.source == null || file.source.equals("original", ignoreCase = true))
            }

            val singleEntries = mutableListOf<MoshafFileEntity>()
            val multiEntries = mutableListOf<MoshafFileEntity>()
            var nextMultiTrackId = 1001

            originals.sortedBy { it.name }.forEach { file ->
                val match = ArchiveSurahMatcher.matchFileName(file.name, arabicSuwar)
                    ?: return@forEach // skip dua, ruqyah, or unmatched files

                val encodedName = file.name.split("/").joinToString("/") { segment ->
                    QuranUrlBuilder.encodeUrlPathSegment(segment)
                }
                val url = "${ArchiveOrgApi.ALAA_AQEL_DOWNLOAD_BASE}$encodedName"
                val sizeBytes = file.size?.toLongOrNull() ?: 0L

                if (match.isMultiSurah) {
                    val trackId = nextMultiTrackId++
                    multiEntries += MoshafFileEntity(
                        reciterId = ArchiveOrgApi.ALAA_AQEL_RECITER_ID,
                        moshafId = ArchiveOrgApi.ALAA_AQEL_MOSHAF_ID,
                        surahId = trackId,
                        url = url,
                        sizeBytes = sizeBytes,
                        displayTitle = match.displayTitle,
                        isMultiSurah = true
                    )
                } else {
                    val surahId = match.surahIds.first()
                    // Keep first matched single-surah file for each surah ID
                    if (singleEntries.none { it.surahId == surahId }) {
                        singleEntries += MoshafFileEntity(
                            reciterId = ArchiveOrgApi.ALAA_AQEL_RECITER_ID,
                            moshafId = ArchiveOrgApi.ALAA_AQEL_MOSHAF_ID,
                            surahId = surahId,
                            url = url,
                            sizeBytes = sizeBytes,
                            displayTitle = null,
                            isMultiSurah = false
                        )
                    }
                }
            }

            val matchedFiles = singleEntries.sortedBy { it.surahId } + multiEntries.sortedBy { it.surahId }
            if (matchedFiles.isEmpty()) {
                return@withContext SyncResult.Error("No matched MP3 files in archive.org/${ArchiveOrgApi.ALAA_AQEL_ITEM_ID}")
            }

            val reciterName = when (language) {
                AppLanguage.ARABIC -> "علاء عقل"
                AppLanguage.FRENCH -> "Alaa Aqel"
                AppLanguage.ENGLISH -> "Alaa Aqel"
            }
            val letter = when (language) {
                AppLanguage.ARABIC -> "ع"
                AppLanguage.FRENCH, AppLanguage.ENGLISH -> "A"
            }
            val moshafName = when (language) {
                AppLanguage.ARABIC -> "حفص عن عاصم (archive.org)"
                AppLanguage.FRENCH -> "Hafs 'an 'Asim (archive.org)"
                AppLanguage.ENGLISH -> "Hafs 'an Asim (archive.org)"
            }

            catalogDao.upsertCustomReciter(
                reciter = ReciterEntity(
                    id = ArchiveOrgApi.ALAA_AQEL_RECITER_ID,
                    language = language.code,
                    name = reciterName,
                    letter = letter
                ),
                moshaf = MoshafEntity(
                    id = ArchiveOrgApi.ALAA_AQEL_MOSHAF_ID,
                    reciterId = ArchiveOrgApi.ALAA_AQEL_RECITER_ID,
                    language = language.code,
                    name = moshafName,
                    server = ArchiveOrgApi.ALAA_AQEL_DOWNLOAD_BASE,
                    surahTotal = matchedFiles.size,
                    surahListCsv = matchedFiles.joinToString(",") { it.surahId.toString() }
                ),
                files = matchedFiles
            )
            SyncResult.Success
        } catch (e: Exception) {
            SyncResult.Error(e.localizedMessage)
        }
    }

    suspend fun refreshCatalog(language: AppLanguage): SyncResult = withContext(Dispatchers.IO) {
        try {
            val recitersResponse = api.getReciters(language.apiCode)
            val suwarResponse = api.getSuwar(language.apiCode)

            val reciterEntities = mutableListOf<ReciterEntity>()
            val moshafEntities = mutableListOf<MoshafEntity>()

            recitersResponse.reciters.forEach { dto ->
                // Exclude old mp3quran Maher Al-Muaiqly entry; he is loaded exclusively from archive.org
                if (dto.id == ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID) return@forEach
                val validMoshafs = dto.moshaf.filter {
                    it.server.isNotBlank() && it.surahList.isNotBlank()
                }
                if (validMoshafs.isNotEmpty()) {
                    reciterEntities += ReciterEntity(
                        id = dto.id,
                        language = language.code,
                        name = dto.name.trim(),
                        letter = dto.letter?.trim().orEmpty().ifEmpty { dto.name.trim().take(1) }
                    )
                    validMoshafs.forEach { m ->
                        val parsedIds = QuranUrlBuilder.parseSurahList(m.surahList)
                        if (parsedIds.isNotEmpty()) {
                            moshafEntities += MoshafEntity(
                                id = m.id,
                                reciterId = dto.id,
                                language = language.code,
                                name = m.name.trim(),
                                server = QuranUrlBuilder.normalizeServer(m.server),
                                surahTotal = parsedIds.size,
                                surahListCsv = parsedIds.joinToString(",")
                            )
                        }
                    }
                }
            }

            val surahEntities = suwarResponse.suwar
                .filter { it.id in 1..114 }
                .sortedBy { it.id }
                .map { s ->
                    SurahEntity(
                        id = s.id,
                        language = language.code,
                        name = s.name.trim(),
                        startPage = s.startPage ?: 0,
                        endPage = s.endPage ?: 0,
                        makkia = s.makkia ?: 0
                    )
                }

            if (reciterEntities.isNotEmpty() && surahEntities.isNotEmpty()) {
                catalogDao.replaceCatalog(
                    language = language.code,
                    reciters = reciterEntities,
                    moshafs = moshafEntities,
                    suwar = surahEntities
                )
                // Also sync archive.org custom reciters without failing the whole refresh if archive.org is slow
                syncAlaaAqelFromArchive(language)
                syncMaherFromArchive(language)
                SyncResult.Success
            } else {
                SyncResult.Error("Empty response from mp3quran.net")
            }
        } catch (e: Exception) {
            // Still try syncing archive.org custom reciters independently if missing
            if (!hasCachedAlaaAqel(language)) {
                syncAlaaAqelFromArchive(language)
            }
            if (!hasCachedMaher(language)) {
                syncMaherFromArchive(language)
            }
            SyncResult.Error(e.localizedMessage)
        }
    }

    suspend fun toggleFavorite(reciterId: Int) {
        if (favoriteDao.isFavorite(reciterId)) {
            favoriteDao.removeFavorite(reciterId)
        } else {
            favoriteDao.addFavorite(FavoriteEntity(reciterId = reciterId))
        }
    }

    suspend fun clearPlaybackHistory() {
        historyDao.clearAll()
    }

    suspend fun buildReciterPlaylistOnce(
        reciterId: Int,
        moshafId: Int,
        language: AppLanguage,
        downloads: List<DownloadEntity>
    ): List<PlayableTrack> = withContext(Dispatchers.IO) {
        val reciter = catalogDao.getReciterOnce(reciterId, language.code) ?: return@withContext emptyList()
        val moshaf = catalogDao.getMoshafsForReciterOnce(reciterId, language.code)
            .firstOrNull { it.id == moshafId } ?: return@withContext emptyList()
        val moshafFiles = catalogDao.getMoshafFilesOnce(reciterId, moshafId).associateBy { it.surahId }
        val suwarMap = catalogDao.getSuwarOnce(language.code).associateBy { it.id }
        val completedMap = downloads
            .filter { it.reciterId == reciterId && it.moshafId == moshafId && it.localUri != null }
            .associateBy { it.surahId }

        QuranUrlBuilder.parseTrackList(moshaf.surahListCsv).map { surahId ->
            val key = QuranUrlBuilder.downloadKey(reciterId, moshafId, surahId)
            val fileMeta = moshafFiles[surahId]
            val remoteUrl = fileMeta?.url ?: QuranUrlBuilder.buildSurahUrl(moshaf.server, surahId)
            val matchingDownload = completedMap[surahId]?.takeIf { it.url == remoteUrl }
            PlayableTrack(
                key = key,
                reciterId = reciterId,
                reciterName = reciter.name,
                moshafId = moshafId,
                moshafName = moshaf.name,
                surahId = surahId,
                surahName = fileMeta?.displayTitle ?: suwarMap[surahId]?.name ?: "#$surahId",
                remoteUrl = remoteUrl,
                localUri = matchingDownload?.localUri
            )
        }
    }

    /**
     * Uses exact archive.org file sizes when available; otherwise estimates via up to 3 MP3 HEAD requests
     * weighted by page count ratio, falling back to a conservative page-based estimate if offline.
     */
    suspend fun estimateTotalDownloadBytes(
        moshaf: MoshafItem,
        surahIds: List<Int>,
        suwarMap: Map<Int, SurahInfo>
    ): Long = withContext(Dispatchers.IO) {
        if (surahIds.isEmpty()) return@withContext 0L

        if (moshaf.fileSizes.isNotEmpty() && surahIds.all { (moshaf.fileSizes[it] ?: 0L) > 0L }) {
            return@withContext surahIds.sumOf { moshaf.fileSizes[it] ?: 0L }
        }

        val totalPages = surahIds.sumOf { id ->
            val s = suwarMap[id]
            if (s != null && s.endPage >= s.startPage && s.startPage > 0) {
                (s.endPage - s.startPage + 1)
            } else {
                5
            }
        }.coerceAtLeast(1)

        val sampleIds = buildList {
            surahIds.firstOrNull()?.let { add(it) }
            if (surahIds.size > 2) add(surahIds[surahIds.size / 2])
            if (surahIds.size > 1) add(surahIds.last())
        }.distinct()

        val sampledBytesPerPage: Double? = try {
            coroutineScope {
                val results = sampleIds.map { sid ->
                    async {
                        val url = moshaf.buildAudioUrl(sid)
                        val req = Request.Builder()
                            .url(url)
                            .head()
                            .header("Accept-Encoding", "identity")
                            .build()
                        httpClient.newCall(req).execute().use { resp ->
                            val len = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                            val s = suwarMap[sid]
                            val pages = if (s != null && s.endPage >= s.startPage && s.startPage > 0) {
                                (s.endPage - s.startPage + 1)
                            } else 5
                            if (resp.isSuccessful && len > 0L) len to pages else null
                        }
                    }
                }.awaitAll().filterNotNull()

                if (results.isNotEmpty()) {
                    val sumLen = results.sumOf { it.first }.toDouble()
                    val sumPages = results.sumOf { it.second }.toDouble()
                    (sumLen / sumPages).coerceIn(100_000.0, 20_000_000.0)
                } else null
            }
        } catch (_: Exception) {
            null
        }

        val bytesPerPage = sampledBytesPerPage ?: 1_050_000.0
        (totalPages * bytesPerPage).toLong()
    }
}
