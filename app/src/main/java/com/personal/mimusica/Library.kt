package com.personal.mimusica

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

/**
 * Canciones guardadas en el teléfono para escuchar sin señal.
 * - Importadas desde los archivos del teléfono (MP3, M4A, FLAC, OGG, WAV…)
 * - Descargadas de SoundCloud cuando el artista permite la descarga
 */
class Library(private val context: Context) {

    private val dir = File(context.filesDir, "music").apply { mkdirs() }
    private val index = File(dir, "library.json")

    /** Lista observable por la interfaz. */
    val items = mutableStateListOf<Track>()

    /** ref original (p. ej. URL de SoundCloud) → ruta local, para marcar "ya descargada". */
    private val origins = mutableMapOf<String, String>()

    init { load() }

    private fun load() {
        if (!index.exists()) return
        runCatching {
            JSONArray(index.readText()).mapObjects { j ->
                val f = File(j.getString("file"))
                if (!f.exists()) return@mapObjects null
                j.optString("origin").takeIf { it.isNotBlank() }?.let { origins[it] = f.absolutePath }
                Track(Source.LOCAL, f.absolutePath, j.optString("title"), j.optString("artist"),
                    j.optString("art").ifBlank { null }, j.optLong("duration"))
            }.let { items.addAll(it) }
        }
    }

    private fun save() {
        val origin = origins.entries.associate { it.value to it.key }
        val arr = JSONArray()
        items.forEach { t ->
            arr.put(JSONObject().put("file", t.ref).put("title", t.title).put("artist", t.artist)
                .put("art", t.artwork ?: "").put("duration", t.durationMs).put("origin", origin[t.ref] ?: ""))
        }
        index.writeText(arr.toString())
    }

    fun isDownloaded(originRef: String) = origins.containsKey(originRef)
    fun localFor(originRef: String): Track? = origins[originRef]?.let { p -> items.firstOrNull { it.ref == p } }

    val sizeBytes: Long get() = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun search(q: String): List<Track> {
        val words = norm(q).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return items.filter { t -> val hay = norm("${t.title} ${t.artist}"); words.all { hay.contains(it) } }
    }

    private fun norm(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    fun delete(t: Track) {
        File(t.ref).delete()
        t.artwork?.let { a -> Uri.parse(a).path?.let { File(it).takeIf { f -> f.parentFile == dir }?.delete() } }
        items.removeAll { it.ref == t.ref }
        origins.entries.removeAll { it.value == t.ref }
        save()
    }

    // ---------- Importar del teléfono ----------

    suspend fun import(uri: Uri): Track = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "cancion"
        val ext = name.substringAfterLast('.', "mp3").take(5)
        val file = File(dir, "imp_${System.currentTimeMillis()}.$ext")
        cr.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            ?: throw ApiException("No se pudo leer el archivo")
        addFile(file, fallbackTitle = name.substringBeforeLast('.'), fallbackArtist = "", fallbackArt = null, origin = null)
    }

    // ---------- Descargar de SoundCloud (solo si el artista lo permite) ----------

    suspend fun downloadSoundCloud(t: Track, token: String, onProgress: (Float) -> Unit): Track = withContext(Dispatchers.IO) {
        val id = t.apiId ?: throw ApiException("Falta el ID de la canción")
        if (!t.downloadable) throw ApiException("El artista no permite descargar esta canción")
        val req = Request.Builder().url("https://api.soundcloud.com/tracks/$id/download")
            .header("Authorization", "OAuth $token").build()
        val resp = try { Http.client.newCall(req).execute() } catch (e: java.io.IOException) {
            throw ApiException("Sin conexión a internet")
        }
        val file = resp.use { r ->
            if (!r.isSuccessful) throw ApiException("SoundCloud no permitió la descarga (HTTP ${r.code})")
            val body = r.body ?: throw ApiException("Descarga vacía")
            val type = body.contentType()?.subtype.orEmpty()
            val ext = when {
                type.contains("mpeg") || type.contains("mp3") -> "mp3"
                type.contains("wav") -> "wav"
                type.contains("flac") -> "flac"
                type.contains("ogg") -> "ogg"
                type.contains("aac") || type.contains("mp4") || type.contains("m4a") -> "m4a"
                type.contains("aiff") -> "aiff"
                else -> r.request.url.pathSegments.lastOrNull()?.substringAfterLast('.', "mp3")?.take(5) ?: "mp3"
            }
            val f = File(dir, "sc_$id.$ext")
            val total = body.contentLength()
            body.byteStream().use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            f
        }
        // Portada para verla sin señal
        val art = t.artwork?.let { url ->
            runCatching {
                val af = File(dir, "sc_$id.jpg")
                Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    r.body?.byteStream()?.use { i -> af.outputStream().use { i.copyTo(it) } }
                }
                Uri.fromFile(af).toString()
            }.getOrNull()
        }
        addFile(file, t.title, t.artist, art, origin = t.ref)
    }

    private suspend fun addFile(file: File, fallbackTitle: String, fallbackArtist: String, fallbackArt: String?, origin: String?): Track =
        withContext(Dispatchers.IO) {
            val mmr = MediaMetadataRetriever()
            var title = fallbackTitle; var artist = fallbackArtist; var art = fallbackArt; var dur = 0L
            runCatching {
                mmr.setDataSource(file.absolutePath)
                if (origin == null) {
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { title = it }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }?.let { artist = it }
                }
                dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                if (art == null) mmr.embeddedPicture?.let { pic ->
                    val af = File(dir, file.nameWithoutExtension + ".jpg"); af.writeBytes(pic); art = Uri.fromFile(af).toString()
                }
            }
            runCatching { mmr.release() }
            if (dur == 0L) { file.delete(); throw ApiException("El archivo no es un audio válido") }
            val t = Track(Source.LOCAL, file.absolutePath, title, artist, art, dur)
            withContext(Dispatchers.Main) {
                items.add(0, t)
                origin?.let { origins[it] = file.absolutePath }
                save()
            }
            t
        }
}
