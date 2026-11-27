package com.personal.mimusica

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Una fila de "Para ti". */
data class RecSection(val id: String, val title: String, val subtitle: String?, val tracks: List<Track>)

/** Historial de lo que escuchas en Mi Música (solo en este teléfono). */
class PlayLog(context: Context) {
    private val file = File(context.filesDir, "historial.json")
    private val entries = mutableListOf<Pair<Long, Track>>()

    init {
        runCatching {
            JSONArray(file.readText()).mapObjects { j ->
                val t = Track(
                    Source.valueOf(j.getString("s")), j.getString("r"), j.optString("t"), j.optString("a"),
                    j.optString("img").ifBlank { null }, j.optLong("d"), j.optString("id").ifBlank { null }, j.optBoolean("dl"),
                )
                j.getLong("at") to t
            }.let { entries.addAll(it) }
        }
    }

    @Synchronized
    fun add(t: Track) {
        entries.add(0, System.currentTimeMillis() to t)
        while (entries.size > 400) entries.removeAt(entries.lastIndex)
        val arr = JSONArray()
        entries.forEach { (at, x) ->
            arr.put(JSONObject().put("at", at).put("s", x.source.name).put("r", x.ref).put("t", x.title).put("a", x.artist)
                .put("img", x.artwork ?: "").put("d", x.durationMs).put("id", x.apiId ?: "").put("dl", x.downloadable))
        }
        val text = arr.toString()
        Thread { runCatching { file.writeText(text) } }.start()
    }

    @Synchronized fun recentKeys(n: Int): Set<String> = entries.take(n).map { Merge.key(it.second) }.toSet()
    @Synchronized fun recent(n: Int): List<Track> = entries.map { it.second }.distinctBy { Merge.key(it) }.take(n)
    @Synchronized fun playedKeys(): Set<String> = entries.map { Merge.key(it.second) }.toSet()
    @Synchronized fun lastOf(s: Source): Track? = entries.firstOrNull { it.second.source == s }?.second
    val isEmpty get() = entries.isEmpty()

    /** Artistas que más escuchas (lo reciente pesa más). */
    @Synchronized
    fun topArtists(n: Int): List<String> {
        val now = System.currentTimeMillis()
        val score = mutableMapOf<String, Double>()
        val display = mutableMapOf<String, String>()
        entries.forEach { (at, t) ->
            val a = primaryArtist(t).ifBlank { return@forEach }
            val k = a.lowercase()
            val days = (now - at) / 86_400_000.0
            score[k] = (score[k] ?: 0.0) + 1.0 / (1.0 + days / 7.0)
            display.putIfAbsent(k, a)
        }
        return score.entries.sortedByDescending { it.value }.take(n).mapNotNull { display[it.key] }
    }

    companion object {
        /** Artista principal: en YouTube/SoundCloud el título suele ser "Artista - Canción". */
        fun primaryArtist(t: Track): String {
            var a = t.artist
            if (t.source != Source.SPOTIFY && t.title.contains(" - ")) a = t.title.substringBefore(" - ")
            return a.split(",", "&", " x ", " X ", " feat", " Feat", " ft.", " Ft.").first()
                .replace(Regex("(?i)vevo|official|oficial|- topic"), "").trim()
        }
    }
}

/**
 * Arma las filas de "Para ti" con lo que cada servicio permite:
 * - Tu historial en Mi Música y en Spotify
 * - Más canciones de tus artistas favoritos (Spotify o YouTube)
 * - Descubrimientos por género (Spotify) y relacionadas (SoundCloud)
 * - Tendencias de música en YouTube en tu país
 * Si algún servicio falla o no está conectado, su fila simplemente no aparece.
 */
class Recommender(
    private val log: PlayLog,
    private val spotify: SpotifyService,
    private val youtube: YouTubeService,
    private val soundcloud: SoundCloudService,
) {
    /** true si Spotify necesita volver a iniciar sesión para dar permisos de historial. */
    var spotifyNeedsRelogin = false
        private set

    /**
     * Autoplay: canciones para seguir cuando se acaba la cola, parecidas a [seed].
     * Mezcla: mismo artista, mismo género (Spotify), relacionadas (SoundCloud) y tus favoritos.
     */
    suspend fun autoplayFor(seed: Track, exclude: Set<String>): List<Track> = coroutineScope {
        val artist = PlayLog.primaryArtist(seed)
        val sp = spotify.isConfigured && spotify.isLoggedIn
        val yt = youtube.isConfigured

        suspend fun byArtist(a: String): List<Track> = runCatching {
            when {
                sp -> spotify.search("artist:\"$a\"")
                yt -> youtube.search(a)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())

        val same = async { if (artist.isBlank()) emptyList() else byArtist(artist).shuffled() }
        val genre = async {
            if (!sp || artist.isBlank()) return@async emptyList()
            runCatching {
                spotify.findArtist(artist)?.genres.orEmpty().take(2)
                    .flatMap { g -> runCatching { spotify.search("genre:\"$g\"") }.getOrDefault(emptyList()) }
                    .filter { !PlayLog.primaryArtist(it).equals(artist, true) }
                    .shuffled()
            }.getOrDefault(emptyList())
        }
        val related = async {
            if (seed.source == Source.SOUNDCLOUD && seed.apiId != null && soundcloud.isConfigured)
                runCatching { soundcloud.related(seed.apiId) }.getOrDefault(emptyList()) else emptyList()
        }
        val ytSame = async {
            // Si venía de YouTube, también seguimos con videos de YouTube
            if (yt && sp && seed.source == Source.YOUTUBE && artist.isNotBlank())
                runCatching { youtube.search(artist) }.getOrDefault(emptyList()).shuffled() else emptyList()
        }
        val favs = async {
            log.topArtists(8).filter { !it.equals(artist, true) }.shuffled().take(2)
                .flatMap { a -> byArtist(a).shuffled().take(3) }
        }

        // Intercalado para que no sea todo del mismo artista seguido
        val pools = listOf(related.await(), genre.await(), same.await(), ytSame.await(), favs.await())
        val seen = exclude.toMutableSet()
        val out = mutableListOf<Track>()
        var round = 0
        while (out.size < 10 && pools.any { it.size > round }) {
            for (pool in pools) {
                val t = pool.getOrNull(round) ?: continue
                if (seen.add(Merge.key(t))) out += t
                if (out.size >= 10) break
            }
            round++
        }
        out
    }

    suspend fun build(): List<RecSection> = coroutineScope {
        val sp = spotify.isConfigured && spotify.isLoggedIn
        val yt = youtube.isConfigured
        val played = log.playedKeys()

        // Lo que ya sabemos de tus gustos
        val spTopJob = async {
            if (!sp) emptyList() else runCatching { spotify.topArtists() }
                .onFailure { if (it.message?.contains("403") == true) spotifyNeedsRelogin = true }
                .getOrDefault(emptyList())
        }
        val spRecentJob = async { if (!sp) emptyList() else runCatching { spotify.recentlyPlayed() }.getOrDefault(emptyList()) }
        val spTop = spTopJob.await()
        if (spTop.isNotEmpty()) spotifyNeedsRelogin = false

        val artists = (log.topArtists(5) + spTop.map { it.name })
            .distinctBy { it.lowercase() }.take(4)
        val artistKeys = artists.map { it.lowercase() }.toSet()

        fun fresh(list: List<Track>) = list.filter { Merge.key(it) !in played }

        val moreJobs = artists.map { a ->
            async {
                val list = runCatching {
                    when {
                        sp -> spotify.search("artist:\"$a\"")
                        yt -> youtube.search(a)
                        else -> emptyList()
                    }
                }.getOrDefault(emptyList())
                RecSection("more-$a", "Más de $a", "Porque lo escuchas seguido", fresh(list).take(12))
            }
        }

        val genreJob = async {
            if (!sp || artists.isEmpty()) return@async emptyList<RecSection>()
            val genres = (spTop.flatMap { it.genres } +
                runCatching { spotify.findArtist(artists.first())?.genres.orEmpty() }.getOrDefault(emptyList()))
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(2)
            genres.map { g ->
                val list = runCatching { spotify.search("genre:\"$g\"") }.getOrDefault(emptyList())
                    .filter { PlayLog.primaryArtist(it).lowercase() !in artistKeys }
                RecSection("genre-$g", "Descubre: ${g.replaceFirstChar { it.titlecase() }}", "Artistas nuevos de un género que te gusta", fresh(list))
            }
        }

        val scJob = async {
            val last = log.lastOf(Source.SOUNDCLOUD)
            if (!soundcloud.isConfigured || last?.apiId == null) return@async null
            val list = runCatching { soundcloud.related(last.apiId) }.getOrDefault(emptyList())
            RecSection("sc-related", "Parecido a ${last.title}", "En SoundCloud", fresh(list))
        }

        val trendJob = async {
            if (!yt) return@async null
            val region = Locale.getDefault().country.ifBlank { "MX" }
            val list = runCatching { youtube.trending(region) }.getOrElse {
                runCatching { youtube.trending("US") }.getOrDefault(emptyList())
            }
            RecSection("trending", "Tendencias en YouTube", "Lo más escuchado ahora en tu país", list)
        }

        // Orden de las filas
        val out = mutableListOf<RecSection>()
        val recentMine = log.recent(15)
        if (recentMine.isNotEmpty()) out += RecSection("recent", "Escuchado recientemente", "En Mi Música", recentMine)
        val spRecent = spRecentJob.await().filter { r -> recentMine.none { it.ref == r.ref } }
        if (spRecent.isNotEmpty()) out += RecSection("sp-recent", "Reciente en Spotify", "Lo último que pusiste en Spotify", spRecent)

        val more = moreJobs.map { it.await() }
        val genres = genreJob.await()
        more.getOrNull(0)?.let { out += it }
        genres.getOrNull(0)?.let { out += it }
        scJob.await()?.let { out += it }
        more.getOrNull(1)?.let { out += it }
        trendJob.await()?.let { out += it }
        genres.getOrNull(1)?.let { out += it }
        more.drop(2).forEach { out += it }

        // Sin repetir la misma canción en varias filas de descubrimiento, y sin filas casi vacías
        val seen = mutableSetOf<String>()
        out.map { s ->
            if (s.id == "recent" || s.id == "sp-recent") s
            else s.copy(tracks = s.tracks.filter { seen.add(Merge.key(it)) }.take(15))
        }.filter { it.tracks.size >= 3 }
    }
}
