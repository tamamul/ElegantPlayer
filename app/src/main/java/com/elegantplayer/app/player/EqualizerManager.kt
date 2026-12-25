package com.elegantplayer.app.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer

/**
 * Independent audio effects that do NOT rely on system volume.
 * Attached to the audio session of Media3 / ExoPlayer.
 */
class EqualizerManager(audioSessionId: Int) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    // 10-band typical centers (Hz)
    val bandFrequencies = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    // Current gains in millibels (-1500 .. +1500 typical)
    private val currentGains = FloatArray(10) { 0f }

    init {
        try {
            equalizer = Equalizer(0, audioSessionId).apply {
                enabled = true
            }
            bassBoost = BassBoost(0, audioSessionId).apply {
                enabled = false
                setStrength(0)
            }
            virtualizer = Virtualizer(0, audioSessionId).apply {
                enabled = false
                setStrength(0)
            }
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(0)
                enabled = true
            }
        } catch (e: Exception) {
            // Some devices restrict audio effects
            e.printStackTrace()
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
                it.setBandLevel(band.toShort(), levelMillibel)
                if (band < currentGains.size) currentGains[band] = levelMillibel.toFloat()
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
        preset.gains.forEachIndexed { index, gain ->
            setBandLevel(index, gain)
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
