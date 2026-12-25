package com.elegantplayer.app.player

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val isPlaying: Boolean = false,
    val title: String = "Not Playing",
    val artist: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val isConnected: Boolean = false,
    val volumeBoostPercent: Int = 0, // 0..100 independent of system volume
    val eqEnabled: Boolean = true,
    val currentPresetName: String = "Flat",
    val bandLevels: List<Float> = emptyList(), // normalized 0..1 for UI
    val bandFrequencies: List<Int> = emptyList(),
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleMode: Boolean = false
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var equalizerBinder: PlayerService.EqualizerBinder? = null
    private var equalizerManager: EqualizerManager? = null
    private var equalizerServiceBound = false
    private val equalizerConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            equalizerBinder = service as? PlayerService.EqualizerBinder
            equalizerBinder?.setEqualizerListener(::attachEqualizer)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            equalizerBinder = null
            attachEqualizer(null)
        }
    }

    init {
        connect()
        val intent = Intent(application, PlayerService::class.java).apply {
            action = PlayerService.ACTION_BIND_EQUALIZER
        }
        equalizerServiceBound =
            application.bindService(intent, equalizerConnection, Context.BIND_AUTO_CREATE)
    }

    private fun connect() {
        val sessionToken = SessionToken(
            getApplication(),
            ComponentName(getApplication(), PlayerService::class.java)
        )
        controllerFuture = MediaController.Builder(getApplication(), sessionToken).buildAsync()
        controllerFuture?.addListener({
            controller = controllerFuture?.get()
            controller?.addListener(playerListener)
            _uiState.update { it.copy(isConnected = true) }
            startPositionUpdates()
        }, MoreExecutors.directExecutor())
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val meta = mediaItem?.mediaMetadata
            _uiState.update {
                it.copy(
                    title = meta?.title?.toString() ?: "Unknown",
                    artist = meta?.artist?.toString() ?: ""
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                _uiState.update {
                    it.copy(durationMs = controller?.duration ?: 0L)
                }
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _uiState.update { it.copy(repeatMode = repeatMode) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.update { it.copy(shuffleMode = shuffleModeEnabled) }
        }
    }

    private fun startPositionUpdates() {
        positionJob?.cancel()
        positionJob = viewModelScope.launch {
            while (isActive) {
                controller?.let { c ->
                    _uiState.update {
                        it.copy(
                            positionMs = c.currentPosition,
                            bufferedMs = c.bufferedPosition,
                            durationMs = c.duration.coerceAtLeast(0)
                        )
                    }
                }
                delay(200)
            }
        }
    }

    fun playPause() {
        controller?.let {
            if (it.isPlaying) it.pause() else it.play()
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun skipToNext() {
        controller?.seekToNextMediaItem()
    }

    fun skipToPrevious() {
        controller?.seekToPreviousMediaItem()
    }

    fun setRepeatMode(mode: Int) {
        controller?.repeatMode = mode
    }

    fun toggleShuffle() {
        controller?.let {
            it.shuffleModeEnabled = !it.shuffleModeEnabled
        }
    }

    fun playMedia(uri: Uri, title: String = "Track", artist: String = "") {
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .build()
            )
            .build()
        controller?.setMediaItem(item)
        controller?.prepare()
        controller?.play()
    }

    // Independent volume boost (0..100 maps to 0..2000 mB roughly)
    fun setVolumeBoost(percent: Int) {
        val p = percent.coerceIn(0, 100)
        equalizerManager?.setVolumeBoost(p * 20)
        _uiState.update { it.copy(volumeBoostPercent = p) }
    }

    fun setEqBand(band: Int, normalized: Float) {
        val safeNormalized = normalized.coerceIn(0f, 1f)
        val range = equalizerManager?.getBandLevelRange() ?: shortArrayOf(-1500, 1500)
        val level = (range[0] + safeNormalized * (range[1] - range[0])).toInt().toShort()
        equalizerManager?.setBandLevel(band, level)
        _uiState.update { state ->
            val newLevels = state.bandLevels.toMutableList()
            if (band in newLevels.indices) newLevels[band] = safeNormalized
            state.copy(bandLevels = newLevels, currentPresetName = "Custom")
        }
    }

    fun applyPreset(preset: EqualizerManager.EqPreset) {
        equalizerManager?.applyPreset(preset)
        val range = equalizerManager?.getBandLevelRange() ?: shortArrayOf(-1500, 1500)
        val normalized = equalizerManager?.let { manager ->
            manager.bandFrequencies.indices.map { band ->
                val level = manager.getBandLevel(band)
                ((level - range[0]).toFloat() / (range[1] - range[0])).coerceIn(0f, 1f)
            }
        } ?: emptyList()
        val frequencies = equalizerManager?.bandFrequencies.orEmpty()
        val appliedVolume = (preset.volumeBoostMb / 20).coerceIn(0, 100)
        equalizerManager?.setVolumeBoost(appliedVolume * 20)
        _uiState.update {
            it.copy(
                currentPresetName = preset.name,
                bandLevels = normalized,
                bandFrequencies = frequencies,
                volumeBoostPercent = appliedVolume
            )
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        equalizerManager?.setEnabled(enabled)
        _uiState.update { it.copy(eqEnabled = enabled) }
    }

    /** Call this after service is bound / audio session is known */
    fun attachEqualizer(manager: EqualizerManager?) {
        equalizerManager = manager
        if (manager == null) {
            _uiState.update { it.copy(bandLevels = emptyList(), bandFrequencies = emptyList()) }
            return
        }
        val currentState = _uiState.value
        EqualizerManager.PRESETS.firstOrNull { it.name == currentState.currentPresetName }
            ?.let(manager::applyPreset)
        val range = manager.getBandLevelRange()
        val levels = manager.bandFrequencies.indices.map { band ->
            ((manager.getBandLevel(band) - range[0]).toFloat() / (range[1] - range[0]))
                .coerceIn(0f, 1f)
        }
        if (currentState.currentPresetName == "Custom") {
            currentState.bandLevels.forEachIndexed { band, normalized ->
                val level = (range[0] + normalized * (range[1] - range[0])).toInt().toShort()
                manager.setBandLevel(band, level)
            }
        }
        manager.setEnabled(currentState.eqEnabled)
        manager.setVolumeBoost(currentState.volumeBoostPercent * 20)
        val appliedLevels = manager.bandFrequencies.indices.map { band ->
            ((manager.getBandLevel(band) - range[0]).toFloat() / (range[1] - range[0]))
                .coerceIn(0f, 1f)
        }
        _uiState.update {
            it.copy(
                bandLevels = if (currentState.currentPresetName == "Custom") appliedLevels else levels,
                bandFrequencies = manager.bandFrequencies,
                eqEnabled = manager.isEnabled()
            )
        }
    }

    override fun onCleared() {
        positionJob?.cancel()
        equalizerBinder?.setEqualizerListener(null)
        if (equalizerServiceBound) {
            getApplication<Application>().unbindService(equalizerConnection)
        }
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }
}
