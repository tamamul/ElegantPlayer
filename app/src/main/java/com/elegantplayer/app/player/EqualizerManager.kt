package com.elegantplayer.app.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object EqualizerManagerHolder {
    private val _current = MutableStateFlow<EqualizerManager?>(null)
    val current: StateFlow<EqualizerManager?> = _current

    fun update(manager: EqualizerManager?) {
        _current.value = manager
    }
}

/**
 * Independent audio effects that do NOT rely on system volume.
 * Attached to the audio session of Media3 / ExoPlayer.
 */
class EqualizerManager(audioSessionId: Int) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    val bandFrequencies: List<Int>
        get() = equalizer?.let { eq ->
            (0 until eq.numberOfBands).map { band ->
                eq.getCenterFreq(band.toShort()).coerceAtLeast(0) / 1000
            }
        } ?: emptyList()

    init {
        initializeEffect("equalizer") {
            equalizer = Equalizer(0, audioSessionId).apply {
                enabled = true
            }
        }
        initializeEffect("bass boost") {
            bassBoost = BassBoost(0, audioSessionId).apply {
                enabled = false
                setStrength(0)
            }
        }
        initializeEffect("virtualizer") {
            virtualizer = Virtualizer(0, audioSessionId).apply {
                enabled = false
                setStrength(0)
            }
        }
        initializeEffect("volume boost") {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(0)
                enabled = true
            }
        }
    }

    private inline fun initializeEffect(name: String, create: () -> Unit) {
        try {
            create()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to initialize $name for audio session", e)
        }
    }

    val numberOfBands: Int
        get() = equalizer?.numberOfBands?.toInt() ?: 0

    fun getBandLevelRange(): ShortArray {
        return equalizer?.bandLevelRange ?: shortArrayOf(-1500, 1500)
    }

    fun setBandLevel(band: Int, levelMillibel: Short) {
        equalizer?.let {
            if (band in 0 until it.numberOfBands) {
                val range = it.bandLevelRange
                it.setBandLevel(band.toShort(), levelMillibel.coerceIn(range[0], range[1]))
            }
        }
    }

    fun getBandLevel(band: Int): Short {
        return equalizer?.getBandLevel(band.toShort()) ?: 0
    }

    fun setEnabled(enabled: Boolean) {
        equalizer?.enabled = enabled
    }

    fun isEnabled(): Boolean = equalizer?.enabled == true

    /** Independent volume boost (mB). Positive = louder than system volume. */
    fun setVolumeBoost(millibel: Int) {
        loudnessEnhancer?.setTargetGain(millibel.coerceIn(0, 3000))
    }

    fun getVolumeBoost(): Int = loudnessEnhancer?.targetGain?.toInt() ?: 0

    fun setBassBoost(strength: Short) { // 0..1000
        bassBoost?.setStrength(strength.coerceIn(0, 1000))
        bassBoost?.enabled = strength > 0
    }

    fun setVirtualizer(strength: Short) {
        virtualizer?.setStrength(strength.coerceIn(0, 1000))
        virtualizer?.enabled = strength > 0
    }

    fun applyPreset(preset: EqPreset) {
        val sourceFrequencies = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        bandFrequencies.forEachIndexed { band, frequency ->
            val upperIndex = sourceFrequencies.indexOfFirst { it >= frequency }
                .takeIf { it >= 0 } ?: sourceFrequencies.lastIndex
            val lowerIndex = (upperIndex - 1).coerceAtLeast(0)
            val lowerFrequency = sourceFrequencies[lowerIndex].toFloat()
            val upperFrequency = sourceFrequencies[upperIndex].toFloat()
            val fraction = if (upperIndex == lowerIndex) 0f else {
                ((kotlin.math.ln(frequency.coerceAtLeast(1).toFloat()) - kotlin.math.ln(lowerFrequency)) /
                    (kotlin.math.ln(upperFrequency) - kotlin.math.ln(lowerFrequency))).coerceIn(0f, 1f)
            }
            val gain = preset.gains[lowerIndex] +
                (preset.gains[upperIndex] - preset.gains[lowerIndex]) * fraction
            setBandLevel(band, gain.toInt().toShort())
        }
        setBassBoost(preset.bassBoost)
        setVirtualizer(preset.virtualizer)
        setVolumeBoost(preset.volumeBoostMb)
    }

    fun release() {
        equalizer?.release()
        bassBoost?.release()
        virtualizer?.release()
        loudnessEnhancer?.release()
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
    }

    data class EqPreset(
        val name: String,
        val gains: ShortArray, // size 10, millibel
        val bassBoost: Short = 0,
        val virtualizer: Short = 0,
        val volumeBoostMb: Int = 0
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as EqPreset
            return name == other.name && gains.contentEquals(other.gains)
        }
        override fun hashCode(): Int = name.hashCode()
    }

    companion object {
        private const val TAG = "EqualizerManager"

        val PRESETS = listOf(
            EqPreset("Flat", ShortArray(10) { 0 }),
            EqPreset("Bass Booster", shortArrayOf(600, 500, 300, 100, 0, 0, 0, 0, 0, 0), bassBoost = 400),
            EqPreset("Treble Booster", shortArrayOf(0, 0, 0, 0, 0, 100, 300, 500, 600, 700)),
            EqPreset("Vocal", shortArrayOf(-200, -100, 0, 300, 400, 300, 100, 0, -100, -200)),
            EqPreset("Rock", shortArrayOf(400, 300, 100, 0, -100, 0, 200, 300, 400, 400)),
            EqPreset("Jazz", shortArrayOf(200, 100, 0, 100, 200, 200, 100, 0, 100, 200)),
            EqPreset("Classical", shortArrayOf(300, 200, 0, 0, 0, 0, -100, -100, 200, 300)),
            EqPreset("Electronic", shortArrayOf(500, 400, 100, 0, -100, 100, 200, 300, 400, 500)),
            EqPreset("Loudness", ShortArray(10) { 200 }, volumeBoostMb = 800)
        )
    }
}
