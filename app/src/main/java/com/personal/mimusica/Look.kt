package com.personal.mimusica

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject

enum class BgMode { ARTWORK, PHOTO, GRADIENT }

/**
 * Apariencia personalizable (se guarda en el teléfono).
 * Todo es "estado observable": al cambiar algo, la app se redibuja al instante.
 */
object Look {
    val defaultAccent = Color(0xFF9D8CFF)

    val swatches = listOf(
        Color(0xFF9D8CFF), Color(0xFF4F7CFF), Color(0xFF35D0FF), Color(0xFF00E0B0), Color(0xFF1DB954),
        Color(0xFFFFC542), Color(0xFFFF8A3D), Color(0xFFFF3B5C), Color(0xFFFF6FB5), Color(0xFFF5F3FF),
    )

    /** Degradados de fondo: nombre → colores de arriba a abajo. */
    val gradients: List<Pair<String, List<Color>>> = listOf(
        "Noche" to listOf(Color(0xFF14102A), Color(0xFF0B0A14), Color(0xFF07070C)),
        "Aurora" to listOf(Color(0xFF0B3D3A), Color(0xFF14254A), Color(0xFF0A0A16)),
        "Atardecer" to listOf(Color(0xFF5B1E4F), Color(0xFF2B1236), Color(0xFF0C0712)),
        "Océano" to listOf(Color(0xFF0A3A5C), Color(0xFF0A1C33), Color(0xFF050A14)),
        "Bosque" to listOf(Color(0xFF16402A), Color(0xFF0E2418), Color(0xFF060D09)),
        "Fuego" to listOf(Color(0xFF6A1B0A), Color(0xFF2E0E0A), Color(0xFF0D0505)),
        "Neón" to listOf(Color(0xFF3A0CA3), Color(0xFF1A0B4D), Color(0xFF07041A)),
        "Carbón" to listOf(Color(0xFF2A2A2E), Color(0xFF151517), Color(0xFF09090A)),
    )

    var accent by mutableStateOf(defaultAccent)
    var bgMode by mutableStateOf(BgMode.ARTWORK)
    var photo by mutableStateOf<String?>(null)
    var gradient by mutableIntStateOf(0)
    /** 0 = nítido · 1 = muy difuminado */
    var blur by mutableFloatStateOf(0.85f)
    /** 0 = sin oscurecer · 1 = casi negro */
    var dim by mutableFloatStateOf(0.45f)
    /** Intensidad del efecto vidrio (0.4 .. 1.8) */
    var glass by mutableFloatStateOf(1f)
    var title by mutableStateOf("Mi Música")
    /** En la pantalla de reproducción, usar la portada de la canción como fondo. */
    var nowPlayingArtwork by mutableStateOf(true)

    // Efectos animados
    var effect by mutableStateOf(Effect.NONE)
    /** 0..1 → de 12 a 240 partículas */
    var effAmount by mutableFloatStateOf(0.35f)
    /** 0.2 .. 3 */
    var effSpeed by mutableFloatStateOf(1f)
    /** 0.5 .. 2 */
    var effSize by mutableFloatStateOf(1f)
    /** 0.15 .. 1 */
    var effOpacity by mutableFloatStateOf(0.8f)
    /** Pintar las partículas con el color principal */
    var effAccent by mutableStateOf(false)

    fun load(prefs: Prefs) {
        val j = runCatching { JSONObject(prefs.look) }.getOrNull() ?: return
        accent = Color(j.optInt("accent", defaultAccent.toArgb()))
        bgMode = runCatching { BgMode.valueOf(j.optString("bg", "ARTWORK")) }.getOrDefault(BgMode.ARTWORK)
        photo = j.optString("photo").ifBlank { null }
        gradient = j.optInt("gradient", 0).coerceIn(0, gradients.lastIndex)
        blur = j.optDouble("blur", 0.85).toFloat()
        dim = j.optDouble("dim", 0.45).toFloat()
        glass = j.optDouble("glass", 1.0).toFloat()
        title = j.optString("title", "Mi Música").ifBlank { "Mi Música" }
        nowPlayingArtwork = j.optBoolean("npArt", true)
        effect = runCatching { Effect.valueOf(j.optString("fx", "NONE")) }.getOrDefault(Effect.NONE)
        effAmount = j.optDouble("fxAmount", 0.35).toFloat()
        effSpeed = j.optDouble("fxSpeed", 1.0).toFloat()
        effSize = j.optDouble("fxSize", 1.0).toFloat()
        effOpacity = j.optDouble("fxOpacity", 0.8).toFloat()
        effAccent = j.optBoolean("fxAccent", false)
    }

    fun save(prefs: Prefs) {
        prefs.look = JSONObject()
            .put("accent", accent.toArgb()).put("bg", bgMode.name).put("photo", photo ?: "")
            .put("gradient", gradient).put("blur", blur.toDouble()).put("dim", dim.toDouble())
            .put("glass", glass.toDouble()).put("title", title).put("npArt", nowPlayingArtwork)
            .put("fx", effect.name).put("fxAmount", effAmount.toDouble()).put("fxSpeed", effSpeed.toDouble())
            .put("fxSize", effSize.toDouble()).put("fxOpacity", effOpacity.toDouble()).put("fxAccent", effAccent)
            .toString()
    }

    fun reset(prefs: Prefs) {
        accent = defaultAccent; bgMode = BgMode.ARTWORK; photo = null; gradient = 0
        blur = 0.85f; dim = 0.45f; glass = 1f; title = "Mi Música"; nowPlayingArtwork = true
        effect = Effect.NONE; effAmount = 0.35f; effSpeed = 1f; effSize = 1f; effOpacity = 0.8f; effAccent = false
        save(prefs)
    }
}
