package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.R
import com.example.data.PlayableTrack
import com.example.data.QuranRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatModeState {
    OFF, ONE, ALL;

    fun next(): RepeatModeState = when (this) {
        OFF -> ONE
        ONE -> ALL
        ALL -> OFF
    }
}

data class PlaybackUiState(
    val currentTrack: PlayableTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val errorOccurred: Boolean = false
)

class PlayerController(
    private val context: Context,
    private val repository: QuranRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var activePlaylist: List<PlayableTrack> = emptyList()
    private var pendingStart: Pair<List<PlayableTrack>, Int>? = null
    private var pendingStartPositionMs: Long = 0L

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val artworkUri: Uri =
        Uri.parse("android.resource://${context.packageName}/${R.drawable.img_player_artwork}")

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateUiFromPlayer()
            if (isPlaying) startProgressLoop() else stopProgressLoop()
            if (!isPlaying) persistCurrentPosition()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            updateUiFromPlayer()
            if (playbackState == Player.STATE_READY) {
                _state.update { it.copy(errorOccurred = false) }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updateUiFromPlayer()
            persistCurrentPosition()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            updateUiFromPlayer()
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(errorOccurred = true, isBuffering = false, isPlaying = false) }
        }
    }

    fun connect() {
        if (controllerFuture != null || mediaController != null) return
        val sessionToken = SessionToken(
            context,
            ComponentName(context, QuranAudioService::class.java)
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                val controller = future.get()
                mediaController = controller
                controller.addListener(playerListener)
                updateUiFromPlayer()
                if (controller.isPlaying) startProgressLoop()
                pendingStart?.let { (tracks, index) ->
                    val startPos = pendingStartPositionMs
                    pendingStart = null
                    pendingStartPositionMs = 0L
                    applyPlaylistAndPlay(controller, tracks, index, startPos)
                }
            } catch (_: Exception) {
                controllerFuture = null
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun playPlaylist(tracks: List<PlayableTrack>, startIndex: Int, startPositionMs: Long = 0L) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(tracks.indices)
        val controller = mediaController
        if (controller == null) {
            pendingStart = tracks to safeIndex
            pendingStartPositionMs = startPositionMs
            connect()
            return
        }
        applyPlaylistAndPlay(controller, tracks, safeIndex, startPositionMs)
    }

    private fun applyPlaylistAndPlay(
        controller: MediaController,
        tracks: List<PlayableTrack>,
        startIndex: Int,
        startPositionMs: Long
    ) {
        activePlaylist = tracks
        val items = tracks.map { it.toMediaItem() }
        controller.setMediaItems(items, startIndex, startPositionMs.coerceAtLeast(0L))
        controller.prepare()
        controller.play()
        _state.update { it.copy(errorOccurred = false, currentTrack = tracks[startIndex]) }
        updateUiFromPlayer()
        scope.launch {
            repository.saveLastPlayed(tracks[startIndex], startPositionMs)
        }
    }

    private fun PlayableTrack.toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putInt("reciter_id", reciterId)
            putInt("moshaf_id", moshafId)
            putInt("surah_id", surahId)
            putString("moshaf_name", moshafName)
            putString("remote_url", remoteUrl)
            putString("local_uri", localUri)
            putBoolean("is_offline", isOfflineAvailable)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(surahName)
            .setArtist(reciterName)
            .setAlbumTitle(moshafName)
            .setArtworkUri(artworkUri)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(key)
            .setUri(Uri.parse(playbackUri))
            .setMediaMetadata(metadata)
            .build()
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            controller.prepare()
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        val clamped = positionMs.coerceIn(0L, controller.duration.coerceAtLeast(0L))
        controller.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipToNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
            controller.play()
        }
    }

    fun skipToPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 5_000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
            controller.play()
        } else {
            controller.seekTo(0L)
        }
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        val next = _state.value.repeatMode.next()
        controller.repeatMode = when (next) {
            RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun stopAndClear() {
        persistCurrentPosition()
        mediaController?.let {
            it.stop()
            it.clearMediaItems()
        }
        activePlaylist = emptyList()
        stopProgressLoop()
        _state.value = PlaybackUiState()
    }

    private fun updateUiFromPlayer() {
        val controller = mediaController ?: return
        val mediaItem = controller.currentMediaItem
        val currentTrack = mediaItem?.let { item ->
            activePlaylist.firstOrNull { it.key == item.mediaId } ?: run {
                val md = item.mediaMetadata
                val extras = md.extras
                PlayableTrack(
                    key = item.mediaId,
                    reciterId = extras?.getInt("reciter_id") ?: 0,
                    reciterName = md.artist?.toString().orEmpty(),
                    moshafId = extras?.getInt("moshaf_id") ?: 0,
                    moshafName = extras?.getString("moshaf_name") ?: md.albumTitle?.toString().orEmpty(),
                    surahId = extras?.getInt("surah_id") ?: 1,
                    surahName = md.title?.toString().orEmpty(),
                    remoteUrl = extras?.getString("remote_url").orEmpty(),
                    localUri = extras?.getString("local_uri")
                )
            }
        }
        val mode = when (controller.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatModeState.ONE
            Player.REPEAT_MODE_ALL -> RepeatModeState.ALL
            else -> RepeatModeState.OFF
        }
        _state.update {
            it.copy(
                currentTrack = currentTrack,
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = controller.duration.coerceAtLeast(0L),
                repeatMode = mode,
                hasNext = controller.hasNextMediaItem(),
                hasPrevious = controller.hasPreviousMediaItem()
            )
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val controller = mediaController
                if (controller != null && controller.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = controller.currentPosition.coerceAtLeast(0L),
                            durationMs = controller.duration.coerceAtLeast(0L)
                        )
                    }
                }
                delay(400L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun persistCurrentPosition() {
        val current = _state.value.currentTrack ?: return
        val pos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
        scope.launch {
            repository.saveLastPlayed(current, pos)
        }
    }

    fun release() {
        stopProgressLoop()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }
}
