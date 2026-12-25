package com.elegantplayer.app.player

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.elegantplayer.app.library.MusicFolder
import com.elegantplayer.app.library.MusicLibrary
import com.elegantplayer.app.library.MusicLibrarySnapshot
import com.elegantplayer.app.library.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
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
    val volumePercent: Int = 100,
    val eqEnabled: Boolean = true,
    val currentPresetName: String = "Flat",
    val bandLevels: List<Float> = emptyList(), // normalized 0..1 for UI
    val bandFrequencies: List<Int> = emptyList(),
    val libraryFolders: List<MusicFolder> = emptyList(),
    val libraryTracks: List<MusicTrack> = emptyList(),
    val isLibraryLoading: Boolean = true,
    val isIndexing: Boolean = false,
    val libraryMessage: String? = null,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleMode: Boolean = false
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var equalizerManager: EqualizerManager? = null
    private val musicLibrary = MusicLibrary(application)
    private val playerSettings = PlayerSettings(application)
    private var settingsJob: Job? = null
    private var settingsLoaded = false
    private var savedSettings = SavedPlayerSettings()

    init {
        connect()
        viewModelScope.launch {
            EqualizerManagerHolder.current.collect(::attachEqualizer)
        }
        viewModelScope.launch {
            try {
                savedSettings = playerSettings.load()
                settingsLoaded = true
                _uiState.update {
                    it.copy(
                        volumePercent = savedSettings.volumePercent,
                        eqEnabled = savedSettings.eqEnabled,
                        currentPresetName = savedSettings.presetName
                    )
                }
                controller?.volume = savedSettings.volumePercent / 100f
                attachEqualizer(equalizerManager)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not load player settings", e)
                _uiState.update {
                    it.copy(libraryMessage = "Pengaturan tidak dapat dimuat: ${e.localizedMessage}")
                }
                settingsLoaded = true
                attachEqualizer(equalizerManager)
            }
        }
        loadLibrary()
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
            _uiState.update {
                it.copy(
                    isConnected = true,
                    volumePercent = if (settingsLoaded) {
                        savedSettings.volumePercent
                    } else {
                        ((controller?.volume ?: 1f) * 100).toInt().coerceIn(0, 100)
                    }
                )
            }
            if (settingsLoaded) controller?.volume = savedSettings.volumePercent / 100f
            startPositionUpdates()
        }, MoreExecutors.directExecutor())
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onVolumeChanged(volume: Float) {
            _uiState.update {
                it.copy(volumePercent = (volume * 100).toInt().coerceIn(0, 100))
            }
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

    fun setVolumePercent(percent: Int) {
        val p = percent.coerceIn(0, 100)
        controller?.volume = p / 100f
        _uiState.update { it.copy(volumePercent = p) }
        saveSettingsSoon()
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
        saveSettingsSoon()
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
        _uiState.update {
            it.copy(
                currentPresetName = preset.name,
                bandLevels = normalized,
                bandFrequencies = frequencies
            )
        }
        saveSettingsSoon()
    }

    fun setEqEnabled(enabled: Boolean) {
        equalizerManager?.setEnabled(enabled)
        _uiState.update { it.copy(eqEnabled = enabled) }
        saveSettingsSoon()
    }

    /** Call this after service is bound / audio session is known */
    fun attachEqualizer(manager: EqualizerManager?) {
        equalizerManager = manager
        if (manager == null) {
            _uiState.update { it.copy(bandLevels = emptyList(), bandFrequencies = emptyList()) }
            return
        }
        if (!settingsLoaded) return
        val currentState = _uiState.value
        val range = manager.getBandLevelRange()
        if (savedSettings.presetName != "Custom") {
            EqualizerManager.PRESETS.firstOrNull { it.name == savedSettings.presetName }
                ?.let(manager::applyPreset)
        }
        if (savedSettings.bandGains.isNotEmpty()) {
            manager.bandFrequencies.forEachIndexed { band, frequency ->
                manager.setBandLevel(band, interpolateGain(frequency, savedSettings.bandGains))
            }
        } else {
            EqualizerManager.PRESETS.firstOrNull { it.name == currentState.currentPresetName }
                ?.let(manager::applyPreset)
        }
        manager.setEnabled(currentState.eqEnabled)
        val levels = manager.bandFrequencies.indices.map { band ->
            ((manager.getBandLevel(band) - range[0]).toFloat() / (range[1] - range[0]))
                .coerceIn(0f, 1f)
        }
        savedSettings = savedSettings.copy(
            bandGains = manager.bandFrequencies.indices.associate { band ->
                manager.bandFrequencies[band] to manager.getBandLevel(band)
            }
        )
        _uiState.update {
            it.copy(
                bandLevels = levels,
                bandFrequencies = manager.bandFrequencies,
                eqEnabled = manager.isEnabled()
            )
        }
        saveSettingsSoon()
    }

    fun addMusicFolder(uri: Uri, displayName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isIndexing = true, libraryMessage = "Memindai $displayName…") }
            try {
                getApplication<Application>().contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                publishLibrary(musicLibrary.indexFolder(uri, displayName))
                _uiState.update { it.copy(libraryMessage = "Folder $displayName berhasil dipindai.") }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not index folder $uri", e)
                publishLibrary(musicLibrary.load())
                _uiState.update {
                    it.copy(libraryMessage = "Folder tidak dapat dipindai: ${e.localizedMessage}")
                }
            } finally {
                _uiState.update { it.copy(isIndexing = false) }
            }
        }
    }

    fun rescanMusicFolders() {
        viewModelScope.launch {
            val folders = _uiState.value.libraryFolders
            if (folders.isEmpty()) {
                _uiState.update { it.copy(libraryMessage = "Tambahkan folder musik terlebih dahulu.") }
                return@launch
            }
            _uiState.update { it.copy(isIndexing = true, libraryMessage = "Memindai folder musik…") }
            var indexed = 0
            try {
                folders.forEach { folder ->
                    val uri = Uri.parse(folder.uri)
                    val hasPermission = getApplication<Application>().contentResolver
                        .persistedUriPermissions.any {
                            it.uri == uri && it.isReadPermission
                        }
                    if (!hasPermission) {
                        throw SecurityException("Izin untuk folder ${folder.name} sudah dicabut.")
                    }
                    publishLibrary(musicLibrary.indexFolder(uri, folder.name))
                    indexed++
                }
                _uiState.update { it.copy(libraryMessage = "Selesai memindai $indexed folder.") }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not rescan music folders", e)
                _uiState.update {
                    it.copy(libraryMessage = "Pemindaian terhenti: ${e.localizedMessage}")
                }
            } finally {
                _uiState.update { it.copy(isIndexing = false) }
            }
        }
    }

    fun removeMusicFolder(folder: MusicFolder) {
        viewModelScope.launch {
            try {
                val uri = Uri.parse(folder.uri)
                if (getApplication<Application>().contentResolver.persistedUriPermissions.any {
                        it.uri == uri && it.isReadPermission
                    }
                ) {
                    getApplication<Application>().contentResolver.releasePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                publishLibrary(musicLibrary.removeFolder(folder.uri))
                _uiState.update { it.copy(libraryMessage = "Folder ${folder.name} dihapus.") }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not remove folder ${folder.uri}", e)
                _uiState.update {
                    it.copy(libraryMessage = "Folder tidak dapat dihapus: ${e.localizedMessage}")
                }
            }
        }
    }

    fun playLibraryTracks(tracks: List<MusicTrack>, startIndex: Int) {
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        val mediaItems = tracks.map { track ->
            MediaItem.Builder()
                .setUri(Uri.parse(track.uri))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .build()
                )
                .build()
        }
        controller?.setMediaItems(mediaItems, startIndex, 0L)
        controller?.prepare()
        controller?.play()
    }

    private fun loadLibrary() {
        viewModelScope.launch {
            try {
                publishLibrary(musicLibrary.load())
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not load music library", e)
                _uiState.update {
                    it.copy(libraryMessage = "Daftar musik tidak dapat dimuat: ${e.localizedMessage}")
                }
            } finally {
                _uiState.update { it.copy(isLibraryLoading = false) }
            }
        }
    }

    private fun publishLibrary(snapshot: MusicLibrarySnapshot) {
        _uiState.update {
            it.copy(libraryFolders = snapshot.folders, libraryTracks = snapshot.tracks)
        }
    }

    private fun saveSettingsSoon() {
        if (!settingsLoaded) return
        val state = _uiState.value
        val gains = equalizerManager?.let { manager ->
            manager.bandFrequencies.indices.associate { band ->
                manager.bandFrequencies[band] to manager.getBandLevel(band)
            }
        } ?: savedSettings.bandGains
        savedSettings = savedSettings.copy(
            volumePercent = state.volumePercent,
            eqEnabled = state.eqEnabled,
            presetName = state.currentPresetName,
            bandGains = gains
        )
        settingsJob?.cancel()
        settingsJob = viewModelScope.launch {
            delay(250)
            try {
                playerSettings.save(savedSettings)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Could not save player settings", e)
                _uiState.update {
                    it.copy(libraryMessage = "Pengaturan tidak dapat disimpan: ${e.localizedMessage}")
                }
            }
        }
    }

    private fun interpolateGain(frequency: Int, gains: Map<Int, Short>): Short {
        val sorted = gains.toSortedMap().entries.toList()
        val lower = sorted.lastOrNull { it.key <= frequency }
        val upper = sorted.firstOrNull { it.key >= frequency }
        if (lower == null) return upper?.value ?: 0
        if (upper == null || lower.key == upper.key) return lower.value
        val fraction = (
            (kotlin.math.ln(frequency.toFloat()) - kotlin.math.ln(lower.key.toFloat())) /
                (kotlin.math.ln(upper.key.toFloat()) - kotlin.math.ln(lower.key.toFloat()))
            ).coerceIn(0f, 1f)
        return (lower.value + (upper.value - lower.value) * fraction).toInt().toShort()
    }

    override fun onCleared() {
        positionJob?.cancel()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onCleared()
    }

    companion object {
        private const val TAG = "PlayerViewModel"
    }
}
