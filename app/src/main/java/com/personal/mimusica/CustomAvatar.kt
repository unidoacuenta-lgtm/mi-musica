package com.personal.mimusica

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Tu propio avatar: eliges un GIF (p. ej. tu avatar de Roblox bailando) y la app le quita el fondo
 * para que solo quede el personaje bailando.
 * - Fondo liso (lo más común en esos GIF): se recorta desde las orillas, cuadro por cuadro. Rápido y limpio.
 * - Fondo complicado: se usa la IA de Google (ML Kit, en el teléfono) que separa a la figura principal.
 * Los cuadros ya recortados se guardan en el teléfono como PNG.
 */
object CustomAvatar {
    class Frames(val frames: List<ImageBitmap>, val delays: IntArray, val removedBg: Boolean, val method: String)

    /** Cuadros listos para mostrar (null si no hay GIF propio). */
    var frames by mutableStateOf<Frames?>(null)
        private set
    /** true si tu avatar viene de un video. */
    var isVideo by mutableStateOf(false)
        private set

    private const val MAX_FRAMES = 90
    private const val MAX_SIDE = 360

    private fun dir(ctx: Context) = File(ctx.filesDir, "avatar_gif").apply { mkdirs() }
    private fun original(ctx: Context) = File(dir(ctx), "original.gif")
    private fun isVideoFile(ctx: Context) = File(dir(ctx), "is_video").exists()

    /** Cuánto fondo quitar (más alto = quita también sombras y bordes parecidos al fondo). */
    fun tolerance(ctx: Context) = ctx.getSharedPreferences("mimusica", Context.MODE_PRIVATE).getInt("avatar_tol", 46)
    fun setTolerance(ctx: Context, v: Int) = ctx.getSharedPreferences("mimusica", Context.MODE_PRIVATE).edit().putInt("avatar_tol", v).apply()
    private fun meta(ctx: Context) = File(dir(ctx), "meta.json")

    fun exists(ctx: Context) = meta(ctx).exists()

    /** Copia el GIF elegido y lo procesa. */
    suspend fun import(ctx: Context, uri: Uri, removeBg: Boolean, onProgress: (Float) -> Unit): String = withContext(Dispatchers.IO) {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("No pude abrir ese archivo")
        original(ctx).writeBytes(bytes)
        // ¿Es video? (MP4, WebM…): se guardan unos cuadros y se procesan igual que un GIF
        val video = ctx.contentResolver.getType(uri)?.startsWith("video") == true
        File(dir(ctx), "is_video").let { if (video) it.writeText("1") else it.delete() }
        process(ctx, removeBg, onProgress)
    }

    /** Vuelve a procesar el GIF guardado (por ejemplo para quitar o dejar el fondo). */
    suspend fun process(ctx: Context, removeBg: Boolean, onProgress: (Float) -> Unit): String = withContext(Dispatchers.Default) {
        val file = original(ctx).takeIf { it.exists() } ?: error("Primero elige un GIF o video")
        val (raw, delays) = if (isVideoFile(ctx)) decodeVideo(file) else decode(file.readBytes())
        if (raw.isEmpty()) error("No pude leer ese GIF")
        var method = "original"
        val out: List<Bitmap> = if (!removeBg) raw else {
            // ¿El fondo es liso? (bordes casi del mismo color)
            val flat = flatBackground(raw.first()) != null
            if (flat) {
                method = "liso"
                val tol = tolerance(ctx)
                raw.mapIndexed { i, b -> onProgress((i + 1f) / raw.size); removeFlat(b, tol) ?: b }
            } else {
                method = "ia"
                val seg = runCatching {
                    SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
                }.getOrNull()
                raw.mapIndexed { i, b ->
                    onProgress((i + 1f) / raw.size)
                    val fg = seg?.let { s -> runCatching { Tasks.await(s.process(InputImage.fromBitmap(b, 0))).foregroundBitmap }.getOrNull() }
                    if (fg == null && i == 0) method = "sin-ia"
                    fg ?: b
                }
            }
        }
        // Guardar cuadros
        dir(ctx).listFiles()?.filter { it.name.startsWith("f_") }?.forEach { it.delete() }
        out.forEachIndexed { i, b -> File(dir(ctx), "f_%03d.png".format(i)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        meta(ctx).writeText(JSONObject().put("n", out.size).put("delays", JSONArray(delays.toList()))
            .put("removed", removeBg && method != "sin-ia" && method != "original").put("method", method).toString())
        load(ctx)
        method
    }

    /** Carga los cuadros guardados. */
    suspend fun load(ctx: Context) = withContext(Dispatchers.IO) {
        val m = runCatching { JSONObject(meta(ctx).readText()) }.getOrNull() ?: run { frames = null; return@withContext }
        isVideo = isVideoFile(ctx)
        val n = m.optInt("n")
        val list = (0 until n).mapNotNull { i -> BitmapFactory.decodeFile(File(dir(ctx), "f_%03d.png".format(i)).path)?.asImageBitmap() }
        val d = m.optJSONArray("delays")
        val delays = IntArray(list.size) { d?.optInt(it, 60) ?: 60 }
        frames = if (list.isEmpty()) null else Frames(list, delays, m.optBoolean("removed"), m.optString("method"))
    }

    fun clear(ctx: Context) { dir(ctx).deleteRecursively(); frames = null }

    // ---------- Leer los cuadros de un video (hasta ~90, unos 12 por segundo) ----------
    private fun decodeVideo(f: File): Pair<List<Bitmap>, IntArray> {
        val mmr = android.media.MediaMetadataRetriever()
        try {
            mmr.setDataSource(f.path)
            val dur = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (dur <= 0) return emptyList<Bitmap>() to IntArray(0)
            val step = max(80L, dur / MAX_FRAMES)
            val list = ArrayList<Bitmap>()
            var t = 0L
            while (t < dur && list.size < MAX_FRAMES) {
                val b = runCatching { mmr.getFrameAtTime(t * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST) }.getOrNull()
                if (b != null) list += scale(b)
                t += step
            }
            return list to IntArray(list.size) { step.toInt() }
        } finally { runCatching { mmr.release() } }
    }

    // ---------- Leer los cuadros del GIF ----------

    @Suppress("DEPRECATION")
    private fun decode(bytes: ByteArray): Pair<List<Bitmap>, IntArray> {
        val movie = runCatching { android.graphics.Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        if (movie == null || movie.duration() <= 0 || movie.width() <= 0) {
            // Imagen fija (PNG/JPG/GIF de un cuadro)
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return emptyList<Bitmap>() to IntArray(0)
            return listOf(scale(b)) to intArrayOf(1000)
        }
        val dur = movie.duration()
        val step = max(40, dur / MAX_FRAMES)
        val s = min(1f, MAX_SIDE / max(movie.width(), movie.height()).toFloat())
        val w = max(1, (movie.width() * s).toInt()); val h = max(1, (movie.height() * s).toInt())
        val list = ArrayList<Bitmap>()
        var t = 0
        while (t < dur && list.size < MAX_FRAMES) {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.scale(s, s)
            movie.setTime(t); movie.draw(c, 0f, 0f)
            list += b
            t += step
        }
        return list to IntArray(list.size) { step }
    }

    private fun scale(b: Bitmap): Bitmap {
        val s = min(1f, MAX_SIDE / max(b.width, b.height).toFloat())
        return if (s >= 1f) b.copy(Bitmap.Config.ARGB_8888, false)
        else Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true)
    }

    // ---------- Quitar fondo liso (desde las orillas) ----------

    /** Color del fondo si la mayoría de la orilla es de un solo color; null si el fondo es complicado. */
    private fun flatBackground(b: Bitmap): Int? {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val counts = HashMap<Int, Int>(); var total = 0
        fun add(c: Int) { if ((c ushr 24) < 40) return; val q = (c shr 4 and 0x0F0F0F); counts[q] = (counts[q] ?: 0) + 1; total++ }
        for (x in 0 until w) { add(px[x]); add(px[(h - 1) * w + x]) }
        for (y in 0 until h) { add(px[y * w]); add(px[y * w + w - 1]) }
        // Si la orilla ya es transparente, no hay nada que quitar
        if (total < (2 * (w + h)) / 3) return null
        val best = counts.maxByOrNull { it.value } ?: return null
        if (best.value < total * 0.6f) return null
        // Color real promedio de esa familia
        var r = 0L; var g = 0L; var bl = 0L; var n = 0
        fun acc(c: Int) { if ((c shr 4 and 0x0F0F0F) == best.key) { r += c shr 16 and 255; g += c shr 8 and 255; bl += c and 255; n++ } }
        for (x in 0 until w) { acc(px[x]); acc(px[(h - 1) * w + x]) }
        for (y in 0 until h) { acc(px[y * w]); acc(px[y * w + w - 1]) }
        return if (n == 0) null else (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (bl / n).toInt()
    }

    private fun removeFlat(b: Bitmap, tol: Int = 46): Bitmap? {
        val bg = flatBackground(b) ?: return null
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val br = bg shr 16 and 255; val bgG = bg shr 8 and 255; val bb = bg and 255
        fun near(c: Int): Boolean {
            if ((c ushr 24) < 40) return true
            val dr = (c shr 16 and 255) - br; val dg = (c shr 8 and 255) - bgG; val db = (c and 255) - bb
            return dr * dr + dg * dg + db * db < tol * tol
        }
        val removed = BooleanArray(w * h)
        val queue = IntArray(w * h); var head = 0; var tail = 0
        fun seed(i: Int) { if (!removed[i] && near(px[i])) { removed[i] = true; queue[tail++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        while (head < tail) {
            val i = queue[head++]; val x = i % w; val y = i / w
            if (x > 0) seed(i - 1); if (x < w - 1) seed(i + 1)
            if (y > 0) seed(i - w); if (y < h - 1) seed(i + w)
        }
        for (i in px.indices) {
            if (removed[i]) { px[i] = 0; continue }
            // Borde suave: los pixeles pegados al fondo quitado se hacen semitransparentes
            val x = i % w; val y = i / w
            val edge = (x > 0 && removed[i - 1]) || (x < w - 1 && removed[i + 1]) || (y > 0 && removed[i - w]) || (y < h - 1 && removed[i + w])
            if (edge && near(px[i] or (0xFF shl 24))) px[i] = (px[i] and 0x00FFFFFF) or (110 shl 24)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).also { Log.d("MiMusica", "Fondo liso quitado") }
    }
}
