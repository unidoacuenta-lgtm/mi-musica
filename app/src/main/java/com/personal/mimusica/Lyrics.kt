package com.personal.mimusica

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class LyricLine(val timeMs: Long, val text: String)

/** [synced] = letra con tiempos (karaoke); [plain] = solo texto. */
data class Lyrics(val synced: List<LyricLine>, val plain: String?, val instrumental: Boolean)

/** Letras de LRCLIB (lrclib.net): base de datos abierta y gratuita, sin claves. */
class LyricsService {
    private val cache = HashMap<String, Lyrics?>()

    suspend fun get(t: Track, durationMs: Long): Lyrics? {
        if (cache.containsKey(t.ref)) return cache[t.ref]
        val (artist, title) = clean(t)
        val sec = durationMs / 1000.0
        val found = search(mapOf("track_name" to title, "artist_name" to artist), sec)
            ?: search(mapOf("q" to "$artist $title"), sec)
            ?: search(mapOf("q" to title), sec, strictDuration = true)
        cache[t.ref] = found
        return found
    }

    private suspend fun search(params: Map<String, String>, sec: Double, strictDuration: Boolean = false): Lyrics? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val body = runCatching {
            Http.call(Request.Builder().url(url).header("User-Agent", "MiMusica/1.0 (app Android personal)").build())
        }.getOrNull() ?: return null
        val results = runCatching { JSONArray(body).mapObjects { it } }.getOrNull().orEmpty()
        if (results.isEmpty()) return null
        fun diff(j: JSONObject) = if (sec > 0) kotlin.math.abs(j.optDouble("duration", 0.0) - sec) else 0.0
        val candidates = results.filter { !strictDuration || sec <= 0 || diff(it) < 4 }
        val best = candidates
            .sortedWith(compareBy<JSONObject>({ it.optString("syncedLyrics").isBlank() || it.isNull("syncedLyrics") }, { diff(it) }))
            .firstOrNull { sec <= 0 || diff(it) < 15 } ?: return null
        val synced = if (best.isNull("syncedLyrics")) emptyList() else parseLrc(best.optString("syncedLyrics"))
        val plain = if (best.isNull("plainLyrics")) null else best.optString("plainLyrics").ifBlank { null }
        return Lyrics(synced, plain, best.optBoolean("instrumental"))
    }

    companion object {
        private val timeTag = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")

        fun parseLrc(lrc: String): List<LyricLine> = lrc.lines().flatMap { line ->
            val tags = timeTag.findAll(line).toList()
            if (tags.isEmpty()) return@flatMap emptyList()
            val text = line.substring(tags.last().range.last + 1).trim()
            tags.map { m ->
                val ms = (m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toDouble() * 1000).toLong()
                LyricLine(ms, text)
            }
        }.sortedBy { it.timeMs }

        /** Artista y título "limpios" para buscar la letra. */
        fun clean(t: Track): Pair<String, String> {
            var title = t.title
            if (t.source != Source.SPOTIFY && title.contains(" - ")) title = title.substringAfter(" - ")
            if (t.source == Source.SPOTIFY && title.contains(" - ")) title = title.substringBefore(" - ")
            title = title
                .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ")
                .replace(Regex("""(?i)\s(ft|feat|featuring)\.?\s.*$"""), " ")
                .replace(Regex("""(?i)\b(official|oficial|video|videoclip|lyrics?|letra|audio|visualizer|hd|4k)\b"""), " ")
                .replace(Regex("""[|•].*$"""), " ")
                .replace(Regex("\\s+"), " ").trim()
            return PlayLog.primaryArtist(t) to title
        }
    }
}
