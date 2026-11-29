package com.personal.mimusica

import android.media.audiofx.Visualizer
import android.view.Choreographer
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * "Escucha" lo que suena en el teléfono (el visualizador de audio de Android) para que las ondas
 * y los avatares se muevan con la música de verdad. NO usa el micrófono: lee la salida de audio.
 * Android pide el permiso de "grabar audio" para esto. Si no hay permiso o el teléfono no lo permite,
 * todo sigue funcionando con la animación al ritmo de siempre.
 */
object AudioReactive {
    const val BANDS = 26

    /** true si se está leyendo la música de verdad. */
    var active by mutableStateOf(false)
        private set
    /** Energía de cada banda (graves → agudos), 0..1. */
    var bands by mutableStateOf(FloatArray(BANDS))
        private set
    /** Energía general (sobre todo graves: el "golpe"), 0..1. */
    var level by mutableFloatStateOf(0f)
        private set
    /** Sube un instante en cada golpe de bajo (para que los avatares "marquen" el ritmo). */
    var kick by mutableFloatStateOf(0f)
        private set

    private var viz: Visualizer? = null
    // Android entrega el sonido ~20 veces por segundo: guardamos ese "objetivo" y en cada cuadro de la
    // pantalla (60/90/120 Hz) las barras se acercan suavemente a él. Así se mueven fluidas, sin saltos.
    private val target = FloatArray(BANDS)
    private val shown = FloatArray(BANDS)
    private var targetLevel = 0f
    private var targetKick = 0f
    private var shownLevel = 0f
    private var shownKick = 0f
    private var lastFrame = 0L
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (viz == null) return
            val dt = if (lastFrame == 0L) 1f / 60f else ((now - lastFrame) / 1e9f).coerceIn(0.001f, 0.05f)
            lastFrame = now
            val up = 1f - exp(-dt * 30f)    // sube rápido (golpe)
            val down = 1f - exp(-dt * 7f)   // baja despacio
            for (b in 0 until BANDS) {
                val t = target[b]
                shown[b] += (t - shown[b]) * (if (t > shown[b]) up else down)
            }
            shownLevel += (targetLevel - shownLevel) * (if (targetLevel > shownLevel) up else down)
            shownKick = max(targetKick, shownKick * exp(-dt * 6f))
            targetKick *= exp(-dt * 10f)
            bands = shown.copyOf(); level = shownLevel; kick = shownKick
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private var users = 0
    private val main = Handler(Looper.getMainLooper())
    private val smooth = FloatArray(BANDS)
    private var peak = 1f
    private var bassAvg = 0f

    /** Empieza a escuchar (se cuenta cuántas pantallas lo usan). */
    @Synchronized
    fun start(): Boolean {
        users++
        if (viz != null) return true
        return try {
            val v = Visualizer(0) // 0 = lo que sale por el teléfono
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            runCatching { v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED }
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vz: Visualizer?, wave: ByteArray?, rate: Int) {}
                override fun onFftDataCapture(vz: Visualizer?, fft: ByteArray?, rate: Int) { if (fft != null) onFft(fft, rate) }
            }, Visualizer.getMaxCaptureRate(), false, true) // lo más seguido que permita el teléfono
            v.enabled = true
            viz = v
            active = true
            lastFrame = 0L
            Choreographer.getInstance().postFrameCallback(frame)
            true
        } catch (e: Throwable) {
            Log.w("MiMusica", "Visualizador de audio no disponible: ${e.message}")
            users = max(0, users - 1)
            active = false
            false
        }
    }

    @Synchronized
    fun stop() {
        users = max(0, users - 1)
        if (users > 0) return
        runCatching { viz?.enabled = false; viz?.release() }
        viz = null
        Choreographer.getInstance().removeFrameCallback(frame)
        target.fill(0f); shown.fill(0f); targetLevel = 0f; shownLevel = 0f; targetKick = 0f; shownKick = 0f
        active = false
        level = 0f; kick = 0f; bands = FloatArray(BANDS)
    }

    /** FFT → bandas logarítmicas (60 Hz…12 kHz), suavizadas: suben rápido y bajan despacio. */
    private fun onFft(fft: ByteArray, samplingRateMilliHz: Int) {
        val n = fft.size / 2
        if (n < 8) return
        val sr = samplingRateMilliHz / 1000f
        val hzPerBin = sr / fft.size
        val out = FloatArray(BANDS)
        val fLo = 60f; val fHi = min(12_000f, sr / 2)
        for (b in 0 until BANDS) {
            val f0 = fLo * (fHi / fLo).pow(b / BANDS.toFloat())
            val f1 = fLo * (fHi / fLo).pow((b + 1) / BANDS.toFloat())
            val k0 = max(1, (f0 / hzPerBin).toInt()); val k1 = min(n - 1, max(k0 + 1, (f1 / hzPerBin).toInt()))
            var sum = 0f
            for (k in k0 until k1) sum += hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
            val mag = sum / (k1 - k0)
            out[b] = (20 * log10(mag + 1f)) // 0..~45 dB
        }
        // Ganancia automática: se adapta al volumen
        val frameMax = out.maxOrNull() ?: 0f
        peak = max(peak * 0.995f, max(frameMax, 12f))
        for (b in 0 until BANDS) smooth[b] = (out[b] / peak).coerceIn(0f, 1f).pow(1.6f)
        val bass = (smooth[0] + smooth[1] + smooth[2] + smooth[3]) / 4f
        bassAvg = bassAvg * 0.92f + bass * 0.08f
        val hit = bass > bassAvg * 1.35f && bass > 0.25f
        val lvl = (bass * 0.65f + smooth.average().toFloat() * 0.35f).coerceIn(0f, 1f)
        val snapshot = smooth.copyOf()
        main.post {
            System.arraycopy(snapshot, 0, target, 0, BANDS)
            targetLevel = lvl
            if (hit) targetKick = 1f
        }
    }
}
