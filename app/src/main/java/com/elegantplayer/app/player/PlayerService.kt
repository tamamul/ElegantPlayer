package com.elegantplayer.app.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.elegantplayer.app.MainActivity

class PlayerService : MediaSessionService() {

    inner class EqualizerBinder : Binder() {
        fun setEqualizerListener(listener: ((EqualizerManager?) -> Unit)?) {
            equalizerListener = listener
            listener?.invoke(equalizerManager)
        }
    }

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private val equalizerBinder = EqualizerBinder()
    private var equalizerListener: ((EqualizerManager?) -> Unit)? = null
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
                exo.addListener(object : Player.Listener {
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        equalizerManager?.release()
                        equalizerManager = audioSessionId
                            .takeIf { it > 0 }
                            ?.let(::EqualizerManager)
                        equalizerListener?.invoke(equalizerManager)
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

    override fun onBind(intent: Intent): IBinder? {
        return if (intent.action == ACTION_BIND_EQUALIZER) {
            equalizerBinder
        } else {
            super.onBind(intent)
        }
    }

    override fun onDestroy() {
        equalizerManager?.release()
        equalizerManager = null
        equalizerListener?.invoke(null)
        equalizerListener = null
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

    companion object {
        const val ACTION_BIND_EQUALIZER =
            "com.elegantplayer.app.player.action.BIND_EQUALIZER"
    }
}
