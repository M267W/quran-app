package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.TilawaApplication
import com.example.data.MoshafItem
import com.example.data.PlayableTrack
import com.example.data.QuranRepository
import com.example.data.QuranUrlBuilder
import com.example.data.ReciterItem
import com.example.data.SurahInfo
import com.example.data.SyncResult
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.UserPreferences
import com.example.data.local.UserSettings
import com.example.data.remote.ArchiveOrgApi
import com.example.download.TilawaDownloadManager
import com.example.player.PlaybackUiState
import com.example.player.PlayerController
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StorageMode
import com.example.ui.i18n.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PendingDownloadTarget {
    data class SingleSurah(
        val reciter: ReciterItem,
        val moshaf: MoshafItem,
        val surah: SurahInfo
    ) : PendingDownloadTarget

    data class AllSurahs(
        val reciter: ReciterItem,
        val moshaf: MoshafItem
    ) : PendingDownloadTarget
}

data class DownloadAllPreview(
    val reciter: ReciterItem,
    val moshaf: MoshafItem,
    val destination: StorageMode,
    val missingCount: Int,
    val estimatedBytes: Long,
    val isEstimating: Boolean
)

data class MainUiState(
    val settings: UserSettings = UserSettings(),
    val isLoadingCatalog: Boolean = false,
    val isRefreshingCatalog: Boolean = false,
    val catalogOfflineNotice: Boolean = false,
    val catalogError: String? = null,
    val reciters: List<ReciterItem> = emptyList(),
    val suwar: List<SurahInfo> = emptyList(),
    val downloads: List<DownloadEntity> = emptyList(),
    val lastPlayed: PlaybackHistoryEntity? = null,
    val reciterSearchQuery: String = "",
    val showFavoritesOnlyOnHome: Boolean = false,
    val pendingDownloadTarget: PendingDownloadTarget? = null,
    val downloadAllPreview: DownloadAllPreview? = null
) {
    val suwarMap: Map<Int, SurahInfo> get() = suwar.associateBy { it.id }

    val favoriteReciters: List<ReciterItem> get() = reciters.filter { it.isFavorite }

    val filteredReciters: List<ReciterItem>
        get() {
            val base = if (showFavoritesOnlyOnHome) favoriteReciters else reciters
            val q = QuranUrlBuilder.normalizeForSearch(reciterSearchQuery)
            if (q.isEmpty()) return base
            return base.filter { r ->
                QuranUrlBuilder.normalizeForSearch(r.name).contains(q) ||
                    r.moshafs.any { QuranUrlBuilder.normalizeForSearch(it.name).contains(q) }
            }
        }

    val totalDownloadedBytes: Long
        get() = downloads
            .filter { it.status == DownloadStatus.COMPLETED }
            .sumOf { it.totalBytes.coerceAtLeast(it.downloadedBytes) }

    val activeDownloads: List<DownloadEntity>
        get() = downloads.filter { it.status != DownloadStatus.COMPLETED }
            .sortedWith(
                compareBy<DownloadEntity> {
                    when (it.status) {
                        DownloadStatus.DOWNLOADING -> 0
                        DownloadStatus.QUEUED -> 1
                        DownloadStatus.PAUSED -> 2
                        else -> 3
                    }
                }.thenBy { it.reciterId }.thenBy { it.surahId }
            )

    val completedDownloadsGrouped: Map<Int, List<DownloadEntity>>
        get() = downloads
            .filter { it.status == DownloadStatus.COMPLETED }
            .groupBy { it.reciterId }
            .mapValues { (_, items) ->
                items.sortedWith(compareBy({ it.surahId }, { it.moshafId }))
            }
            .entries
            .sortedBy { (rid, items) ->
                val displayName = reciters.firstOrNull { it.id == rid }?.name
                    ?: items.first().reciterName
                QuranUrlBuilder.normalizeForSearch(displayName)
            }
            .associate { it.key to it.value }

    val internalCompletedCount: Int
        get() = downloads.count {
            it.status == DownloadStatus.COMPLETED && it.storageMode != StorageMode.PHONE_MUSIC.code
        }

    val phoneCompletedCount: Int
        get() = downloads.count {
            it.status == DownloadStatus.COMPLETED && it.storageMode == StorageMode.PHONE_MUSIC.code
        }
}

sealed interface UiEvent {
    data object CatalogRefreshed : UiEvent
    data object AllSurahsAlreadyDownloaded : UiEvent
    data class ShowMessage(val text: String) : UiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class TilawaViewModel(
    application: Application,
    private val repository: QuranRepository,
    private val preferences: UserPreferences,
    private val downloadManager: TilawaDownloadManager,
    private val playerController: PlayerController
) : AndroidViewModel(application) {

    private val _searchQuery = MutableStateFlow("")
    private val _favFilter = MutableStateFlow(false)
    private val _loadingState = MutableStateFlow(Triple(false, false, false)) // loading, refreshing, offlineNotice
    private val _catalogError = MutableStateFlow<String?>(null)
    private val _pendingDownloadTarget = MutableStateFlow<PendingDownloadTarget?>(null)
    private val _downloadAllPreview = MutableStateFlow<DownloadAllPreview?>(null)

    private val _events = MutableSharedFlow<UiEvent>()
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val playbackState: StateFlow<PlaybackUiState> = playerController.state

    private val settingsFlow: StateFlow<UserSettings> = preferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val languageFlow = settingsFlow.map { it.language }.distinctUntilChanged()

    private val recitersFlow = languageFlow.flatMapLatest { repository.observeReciters(it) }
    private val suwarFlow = languageFlow.flatMapLatest { repository.observeSuwar(it) }
    private val downloadsFlow = repository.observeAllDownloads()
    private val lastPlayedFlow = repository.observeLastPlayed()

    val uiState: StateFlow<MainUiState> = combine(
        combine(settingsFlow, _loadingState, _catalogError) { s, l, err -> Triple(s, l, err) },
        combine(recitersFlow, suwarFlow, downloadsFlow, lastPlayedFlow) { r, su, d, lp ->
            CatalogBundle(r, su, d, lp)
        },
        combine(_searchQuery, _favFilter, _pendingDownloadTarget, _downloadAllPreview) { q, f, target, preview ->
            UiDialogState(q, f, target, preview)
        }
    ) { (settings, loading, err), bundle, dialog ->
        MainUiState(
            settings = settings,
            isLoadingCatalog = loading.first,
            isRefreshingCatalog = loading.second,
            catalogOfflineNotice = loading.third,
            catalogError = err,
            reciters = bundle.reciters,
            suwar = bundle.suwar,
            downloads = bundle.downloads,
            lastPlayed = bundle.lastPlayed,
            reciterSearchQuery = dialog.query,
            showFavoritesOnlyOnHome = dialog.favOnly,
            pendingDownloadTarget = dialog.pendingDownloadTarget,
            downloadAllPreview = dialog.downloadAllPreview
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MainUiState())

    private data class UiDialogState(
        val query: String,
        val favOnly: Boolean,
        val pendingDownloadTarget: PendingDownloadTarget?,
        val downloadAllPreview: DownloadAllPreview?
    )

    private data class CatalogBundle(
        val reciters: List<ReciterItem>,
        val suwar: List<SurahInfo>,
        val downloads: List<DownloadEntity>,
        val lastPlayed: PlaybackHistoryEntity?
    )

    init {
        playerController.connect()
        viewModelScope.launch {
            if (!preferences.isAudioPurgeV4Done()) {
                playerController.stopAndClear()
                downloadManager.purgeAllDownloadedAudio()
                repository.clearPlaybackHistory()
                preferences.markAudioPurgeV4Done()
            }
            if (!preferences.isMaherArchiveMigrationDone()) {
                if (playbackState.value.currentTrack?.reciterId == ArchiveOrgApi.MP3QURAN_MAHER_OLD_RECITER_ID) {
                    playerController.stopAndClear()
                }
                downloadManager.deleteLegacyMaherFiles()
                repository.removeOldMaherMp3QuranData()
                preferences.markMaherArchiveMigrationDone()
            }
            languageFlow.collect { lang ->
                // Always refresh live from mp3quran.net API so reciters & servers are never stale
                ensureCatalogLoaded(lang, forceRefresh = true)
            }
        }
    }

    private suspend fun ensureCatalogLoaded(language: AppLanguage, forceRefresh: Boolean) {
        val hasCache = repository.hasCachedCatalog(language)
        if (hasCache && !forceRefresh) {
            _loadingState.value = Triple(false, false, false)
            _catalogError.value = null
            if (!repository.hasCachedAlaaAqel(language)) {
                repository.syncAlaaAqelFromArchive(language)
            }
            if (!repository.hasCachedMaher(language)) {
                repository.syncMaherFromArchive(language)
            }
            return
        }

        _loadingState.value = Triple(!hasCache, hasCache, false)
        _catalogError.value = null

        when (val result = repository.refreshCatalog(language)) {
            is SyncResult.Success -> {
                _loadingState.value = Triple(false, false, false)
                _catalogError.value = null
                if (hasCache && forceRefresh) {
                    _events.emit(UiEvent.CatalogRefreshed)
                }
            }
            is SyncResult.Error -> {
                _loadingState.value = Triple(false, false, hasCache)
                _catalogError.value = result.message ?: "API error"
                if (hasCache) {
                    _events.emit(UiEvent.ShowMessage("API error: ${result.message ?: "mp3quran.net"}"))
                }
            }
        }
    }

    fun refreshCatalogManually() {
        viewModelScope.launch {
            ensureCatalogLoaded(uiState.value.settings.language, forceRefresh = true)
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFavoritesOnlyOnHome(enabled: Boolean) {
        _favFilter.value = enabled
    }

    fun toggleFavorite(reciterId: Int) {
        viewModelScope.launch {
            repository.toggleFavorite(reciterId)
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferences.setLanguage(language)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferences.setThemeMode(mode)
        }
    }

    fun setEqualizerPreset(preset: com.example.ui.i18n.EqualizerPreset) {
        viewModelScope.launch {
            preferences.setEqualizerPreset(preset)
        }
    }

    fun playSurahFromMoshaf(reciter: ReciterItem, moshaf: MoshafItem, surahId: Int) {
        val currentState = uiState.value
        val suwarMap = currentState.suwarMap
        val sortedIds = moshaf.surahIds.sorted()
        if (surahId !in sortedIds) return

        val completedMap = currentState.downloads
            .filter {
                it.reciterId == reciter.id &&
                    it.moshafId == moshaf.id &&
                    it.status == DownloadStatus.COMPLETED &&
                    downloadManager.isLocalUriAccessible(it.localUri)
            }
            .associateBy { it.surahId }

        val playlist = sortedIds.map { id ->
            val key = QuranUrlBuilder.downloadKey(reciter.id, moshaf.id, id)
            val expectedUrl = moshaf.buildAudioUrl(id)
            val verifiedDownload = completedMap[id]?.takeIf { it.url == expectedUrl }
            PlayableTrack(
                key = key,
                reciterId = reciter.id,
                reciterName = reciter.name,
                moshafId = moshaf.id,
                moshafName = moshaf.name,
                surahId = id,
                surahName = moshaf.displayTitles[id] ?: suwarMap[id]?.name ?: "#$id",
                remoteUrl = expectedUrl,
                localUri = verifiedDownload?.localUri
            )
        }
        val startIndex = sortedIds.indexOf(surahId).coerceAtLeast(0)
        playerController.playPlaylist(playlist, startIndex)
    }

    fun resumeLastPlayed() {
        val lp = uiState.value.lastPlayed ?: return
        viewModelScope.launch {
            val playlist = repository.buildReciterPlaylistOnce(
                reciterId = lp.reciterId,
                moshafId = lp.moshafId,
                language = uiState.value.settings.language,
                downloads = uiState.value.downloads.filter {
                    it.status == DownloadStatus.COMPLETED &&
                        downloadManager.isLocalUriAccessible(it.localUri)
                }
            )
            if (playlist.isNotEmpty()) {
                val idx = playlist.indexOfFirst { it.surahId == lp.surahId }.coerceAtLeast(0)
                playerController.playPlaylist(playlist, idx, lp.positionMs)
            }
        }
    }

    fun playDownloadedForReciter(reciterId: Int, startKey: String) {
        val valid = uiState.value.downloads
            .filter {
                it.reciterId == reciterId &&
                    it.status == DownloadStatus.COMPLETED &&
                    downloadManager.isLocalUriAccessible(it.localUri)
            }
            .sortedWith(compareBy({ it.surahId }, { it.moshafId }))
        if (valid.isEmpty()) return

        val tracks = valid.map { d ->
            PlayableTrack(
                key = d.key,
                reciterId = d.reciterId,
                reciterName = d.reciterName,
                moshafId = d.moshafId,
                moshafName = d.moshafName,
                surahId = d.surahId,
                surahName = d.surahName,
                remoteUrl = d.url,
                localUri = d.localUri
            )
        }
        val idx = tracks.indexOfFirst { it.key == startKey }.coerceAtLeast(0)
        playerController.playPlaylist(tracks, idx)
    }

    fun togglePlayPause() = playerController.togglePlayPause()
    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)
    fun skipToNext() = playerController.skipToNext()
    fun skipToPrevious() = playerController.skipToPrevious()
    fun cycleRepeatMode() = playerController.cycleRepeatMode()
    fun stopPlayer() = playerController.stopAndClear()

    fun requestDownloadSurah(reciter: ReciterItem, moshaf: MoshafItem, surah: SurahInfo) {
        _pendingDownloadTarget.value = PendingDownloadTarget.SingleSurah(reciter, moshaf, surah)
    }

    fun requestDownloadCurrentTrack() {
        val track = playbackState.value.currentTrack ?: return
        val state = uiState.value
        val reciter = state.reciters.firstOrNull { it.id == track.reciterId } ?: return
        val moshaf = reciter.moshafs.firstOrNull { it.id == track.moshafId } ?: return
        val surah = if (track.surahId in moshaf.multiSurahIds) {
            SurahInfo(track.surahId, moshaf.displayTitles[track.surahId] ?: track.surahName, 0, 0, false)
        } else {
            state.suwarMap[track.surahId] ?: SurahInfo(track.surahId, track.surahName, 0, 0, false)
        }
        requestDownloadSurah(reciter, moshaf, surah)
    }

    fun requestDownloadAllDestination(reciter: ReciterItem, moshaf: MoshafItem) {
        _pendingDownloadTarget.value = PendingDownloadTarget.AllSurahs(reciter, moshaf)
    }

    fun dismissDownloadDestination() {
        _pendingDownloadTarget.value = null
    }

    fun onDownloadDestinationSelected(destination: StorageMode) {
        val target = _pendingDownloadTarget.value ?: return
        _pendingDownloadTarget.value = null
        when (target) {
            is PendingDownloadTarget.SingleSurah -> {
                viewModelScope.launch {
                    downloadManager.enqueueSurah(target.reciter, target.moshaf, target.surah, destination)
                }
            }
            is PendingDownloadTarget.AllSurahs -> {
                prepareDownloadAllPreview(target.reciter, target.moshaf, destination)
            }
        }
    }

    private fun prepareDownloadAllPreview(
        reciter: ReciterItem,
        moshaf: MoshafItem,
        destination: StorageMode
    ) {
        val state = uiState.value
        val completedIds = state.downloads
            .filter {
                it.reciterId == reciter.id &&
                    it.moshafId == moshaf.id &&
                    it.storageMode == destination.code &&
                    it.status == DownloadStatus.COMPLETED &&
                    downloadManager.isLocalUriAccessible(it.localUri)
            }
            .map { it.surahId }
            .toSet()

        val missingIds = moshaf.surahIds.filterNot { it in completedIds }
        if (missingIds.isEmpty()) {
            viewModelScope.launch { _events.emit(UiEvent.AllSurahsAlreadyDownloaded) }
            return
        }

        _downloadAllPreview.value = DownloadAllPreview(
            reciter = reciter,
            moshaf = moshaf,
            destination = destination,
            missingCount = missingIds.size,
            estimatedBytes = 0L,
            isEstimating = true
        )

        viewModelScope.launch {
            val estimate = repository.estimateTotalDownloadBytes(
                moshaf = moshaf,
                surahIds = missingIds,
                suwarMap = state.suwarMap
            )
            _downloadAllPreview.update { current ->
                if (current != null &&
                    current.reciter.id == reciter.id &&
                    current.moshaf.id == moshaf.id &&
                    current.destination == destination
                ) {
                    current.copy(estimatedBytes = estimate, isEstimating = false)
                } else {
                    current
                }
            }
        }
    }

    fun dismissDownloadAllPreview() {
        _downloadAllPreview.value = null
    }

    fun confirmDownloadAll() {
        val preview = _downloadAllPreview.value ?: return
        _downloadAllPreview.value = null
        val state = uiState.value
        viewModelScope.launch {
            downloadManager.enqueueAllForMoshaf(
                reciter = preview.reciter,
                moshaf = preview.moshaf,
                suwarMap = state.suwarMap,
                destination = preview.destination
            )
        }
    }

    fun pauseDownload(key: String) {
        viewModelScope.launch { downloadManager.pauseDownload(key) }
    }

    fun resumeDownload(key: String) {
        viewModelScope.launch {
            downloadManager.resumeDownload(key)
        }
    }

    fun pauseAllDownloads() {
        viewModelScope.launch { downloadManager.pauseAllActive() }
    }

    fun resumeAllDownloads() {
        viewModelScope.launch {
            downloadManager.resumeAllPausedOrFailed()
        }
    }

    fun deleteDownload(key: String) {
        viewModelScope.launch { downloadManager.deleteDownload(key) }
    }

    fun deleteAllForReciter(reciterId: Int) {
        viewModelScope.launch { downloadManager.deleteAllForReciter(reciterId) }
    }

    override fun onCleared() {
        playerController.release()
        super.onCleared()
    }

    class Factory(private val app: TilawaApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val c = app.container
            return TilawaViewModel(
                application = app,
                repository = c.repository,
                preferences = c.userPreferences,
                downloadManager = c.downloadManager,
                playerController = c.playerController
            ) as T
        }
    }
}
