package com.personal.mimusica

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Ecualizador + refuerzo de graves con los efectos de audio de Android.
 * - Descargas (archivos del teléfono): siempre, en su propia sesión de audio.
 * - YouTube / SoundCloud: opcional y experimental, ecualizando la salida general
 *   (no todos los teléfonos lo permiten).
 * - Spotify suena dentro de la app de Spotify, que tiene su propio ecualizador.
 */
class AudioFx(context: Context, private val prefs: Prefs) {

    /** Sesión de audio fija para el reproductor de archivos: el ecualizador queda unido a ella. */
    val sessionId: Int = context.getSystemService(AudioManager::class.java).generateAudioSessionId()

    private val eq: Equalizer? = runCatching { Equalizer(0, sessionId) }.getOrNull()
    private val bass: BassBoost? = runCatching { BassBoost(0, sessionId) }.getOrNull()
    private var globalEq: Equalizer? = null
    private var globalBass: BassBoost? = null

    val available get() = eq != null
    val bandCount: Int = eq?.numberOfBands?.toInt() ?: 0
    val minLevel: Int = eq?.bandLevelRange?.get(0)?.toInt() ?: -1500
    val maxLevel: Int = eq?.bandLevelRange?.get(1)?.toInt() ?: 1500
    /** Frecuencia central de cada banda en Hz. */
    val frequencies: List<Int> = (0 until bandCount).map { b -> (eq?.getCenterFreq(b.toShort()) ?: 0) / 1000 }
    val presets: List<String> = eq?.let { e -> (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()) } } ?: emptyList()
    val bassSupported = bass?.strengthSupported == true

    var enabled by mutableStateOf(prefs.eqEnabled)
        private set
    var preset by mutableIntStateOf(prefs.eqPreset)   // -1 = personalizado
        private set
    var bassStrength by mutableIntStateOf(prefs.eqBass) // 0..1000
        private set
    var global by mutableStateOf(false)
        private set
    val levels = mutableStateListOf<Int>()

    init {
        val saved = prefs.eqLevels
        levels.addAll(if (saved.size == bandCount) saved else List(bandCount) { 0 })
        apply()
        if (prefs.eqGlobal) setGlobal(true)
    }

    fun toggle(on: Boolean) { enabled = on; apply() }

    fun setLevel(band: Int, level: Int) {
        if (band !in levels.indices) return
        levels[band] = level.coerceIn(minLevel, maxLevel)
        preset = -1
        apply()
    }

    fun usePreset(i: Int) {
        val e = eq ?: return
        runCatching {
            e.usePreset(i.toShort())
            for (b in 0 until bandCount) levels[b] = e.getBandLevel(b.toShort()).toInt()
        }
        preset = i
        if (!enabled) enabled = true
        apply()
    }

    fun setBass(v: Int) { bassStrength = v.coerceIn(0, 1000); apply() }

    fun reset() {
        for (b in 0 until bandCount) levels[b] = 0
        bassStrength = 0; preset = -1
        apply()
    }

    /** Devuelve false si el teléfono no permite ecualizar la salida general. */
    fun setGlobal(on: Boolean): Boolean {
        runCatching { globalEq?.release(); globalBass?.release() }
        globalEq = null; globalBass = null
        if (on) {
            globalEq = runCatching { Equalizer(0, 0) }.getOrNull()
            globalBass = runCatching { BassBoost(0, 0) }.getOrNull()
            if (globalEq == null) { global = false; prefs.eqGlobal = false; return false }
        }
        global = on
        prefs.eqGlobal = on
        apply()
        return true
    }

    private fun applyTo(e: Equalizer?, b: BassBoost?) {
        runCatching {
            e?.let { eqz ->
                levels.forEachIndexed { i, l -> eqz.setBandLevel(i.toShort(), l.toShort()) }
                eqz.enabled = enabled
            }
        }
        runCatching {
            b?.let { bb ->
                if (bb.strengthSupported) bb.setStrength(bassStrength.toShort())
                bb.enabled = enabled && bassStrength > 0
            }
        }
    }

    private fun apply() {
        applyTo(eq, bass)
        if (global) applyTo(globalEq, globalBass)
        prefs.eqEnabled = enabled
        prefs.eqLevels = levels.toList()
        prefs.eqBass = bassStrength
        prefs.eqPreset = preset
    }

    fun release() {
        runCatching { eq?.release(); bass?.release(); globalEq?.release(); globalBass?.release() }
    }
}
