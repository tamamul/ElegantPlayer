package com.elegantplayer.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.elegantplayer.app.MainActivity

@OptIn(UnstableApi::class)
class PlayerService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private var equalizerSessionId = C.AUDIO_SESSION_ID_UNSET
    var equalizerManager: EqualizerManager? = null
        private set

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .also { exo ->
                val audioSessionId = Util.generateAudioSessionIdV21(this)
                if (audioSessionId > 0) {
                    exo.setAudioSessionId(audioSessionId)
                    updateEqualizerManager(audioSessionId)
                }
                exo.addListener(object : Player.Listener {
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        updateEqualizerManager(audioSessionId)
                    }
                })
            }

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player!!)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        equalizerManager?.release()
        equalizerManager = null
        equalizerSessionId = C.AUDIO_SESSION_ID_UNSET
        EqualizerManagerHolder.update(null)
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        player = null
        super.onDestroy()
    }

    fun playUri(uri: String, title: String? = null, artist: String? = null) {
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .build()
            )
            .build()
        player?.apply {
            setMediaItem(item)
            prepare()
            play()
        }
    }

    fun getPlayer(): ExoPlayer? = player

    private fun updateEqualizerManager(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == equalizerSessionId) return

        equalizerManager?.release()
        equalizerSessionId = audioSessionId
        equalizerManager = EqualizerManager(audioSessionId)
        EqualizerManagerHolder.update(equalizerManager)
    }
}
