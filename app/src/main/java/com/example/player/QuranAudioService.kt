package com.example.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.R
import com.example.TilawaApplication
import com.example.ui.i18n.EqualizerPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class QuranAudioService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var loudnessAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var currentPreset: EqualizerPreset = EqualizerPreset.OFF

    private val sessionCallback = object : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ConnectionResult {
            val playerCommands = ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .add(Player.COMMAND_PLAY_PAUSE)
                .add(Player.COMMAND_PREPARE)
                .add(Player.COMMAND_STOP)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SET_REPEAT_MODE)
                .build()

            return ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(playerCommands)
                .build()
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        ensurePlaybackChannel()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setChannelName(R.string.notification_channel_playback)
            .setNotificationId(PLAYBACK_NOTIFICATION_ID)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_stat_tilawa)
            }
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        // Request original uncompressed audio bytes directly (no gzip/recompression)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(mapOf("Accept-Encoding" to "identity"))
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                // Keep exact original speed (1.0x), pitch (1.0x), and silence untouched
                playbackParameters = PlaybackParameters.DEFAULT
                skipSilenceEnabled = false
            }

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachLoudnessEnhancer(audioSessionId)
                attachEqualizerIfNeeded(audioSessionId)
            }
        })

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId > 0) {
            attachLoudnessEnhancer(player.audioSessionId)
            attachEqualizerIfNeeded(player.audioSessionId)
        }

        // Observe optional Equalizer preset preference (default: OFF)
        val app = application as? TilawaApplication
        if (app != null) {
            serviceScope.launch {
                app.container.userPreferences.settings
                    .map { it.equalizerPreset }
                    .distinctUntilChanged()
                    .collect { preset ->
                        currentPreset = preset
                        applyEqualizerPreset(preset)
                    }
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .setCallback(sessionCallback)
            .build()

        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                // Avoid crashing when Android restricts background FGS start
            }
        })
    }

    private fun attachEqualizerIfNeeded(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        if (audioSessionId == currentAudioSessionId && equalizer != null) {
            applyEqualizerPreset(currentPreset)
            return
        }
        releaseEqualizer()
        currentAudioSessionId = audioSessionId
        // Only allocate/attach when the user has actually turned the equalizer on, or keep disabled
        if (currentPreset == EqualizerPreset.OFF) return
        runCatching {
            equalizer = Equalizer(0, audioSessionId)
            applyEqualizerPreset(currentPreset)
        }
    }

    private fun applyEqualizerPreset(preset: EqualizerPreset) {
        if (preset == EqualizerPreset.OFF) {
            runCatching { equalizer?.enabled = false }
            releaseEqualizer()
            return
        }
        val sessionId = currentAudioSessionId
        if (equalizer == null && sessionId > 0 && sessionId != C.AUDIO_SESSION_ID_UNSET) {
            runCatching { equalizer = Equalizer(0, sessionId) }
        }
        val eq = equalizer ?: return
        runCatching {
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minLevel = range[0].toInt()
            val maxLevel = range[1].toInt()

            for (band in 0 until bands) {
                val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                val targetMb = when (preset) {
                    EqualizerPreset.OFF -> 0
                    EqualizerPreset.NORMAL -> 0
                    EqualizerPreset.CLEAR_VOICE -> when {
                        freqHz < 120 -> -200
                        freqHz < 400 -> 0
                        freqHz < 1200 -> 150
                        freqHz < 4000 -> 350
                        freqHz < 8000 -> 200
                        else -> 0
                    }
                    EqualizerPreset.WARM_VOICE -> when {
                        freqHz < 120 -> 150
                        freqHz < 400 -> 300
                        freqHz < 1200 -> 100
                        freqHz < 4000 -> -100
                        freqHz < 8000 -> -250
                        else -> -350
                    }
                }
                val clamped = targetMb.coerceIn(minLevel, maxLevel).toShort()
                eq.setBandLevel(band.toShort(), clamped)
            }
            eq.enabled = true
        }
    }

    private fun releaseEqualizer() {
        runCatching {
            equalizer?.enabled = false
            equalizer?.release()
        }
        equalizer = null
    }

    private fun attachLoudnessEnhancer(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        if (audioSessionId == loudnessAudioSessionId && loudnessEnhancer != null) {
            runCatching {
                loudnessEnhancer?.setTargetGain(LOUDNESS_TARGET_GAIN_MB)
                loudnessEnhancer?.enabled = true
            }
            return
        }
        releaseLoudnessEnhancer()
        loudnessAudioSessionId = audioSessionId
        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(LOUDNESS_TARGET_GAIN_MB)
                enabled = true
            }
        }
    }

    private fun releaseLoudnessEnhancer() {
        runCatching {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        }
        loudnessEnhancer = null
        loudnessAudioSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        releaseLoudnessEnhancer()
        releaseEqualizer()
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        clearListener()
        super.onDestroy()
    }

    private fun ensurePlaybackChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(PLAYBACK_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    PLAYBACK_CHANNEL_ID,
                    getString(R.string.notification_channel_playback),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "tilawa_playback_channel"
        const val PLAYBACK_NOTIFICATION_ID = 1001
        const val LOUDNESS_TARGET_GAIN_MB = 400
    }
}
