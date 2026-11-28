package com.personal.mimusica

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Géneros y momentos que rotan cada día en "Para ti" (título → búsqueda en Spotify). */
private val MOODS = listOf(
    "Corridos tumbados" to "genre:\"corrido\"",
    "Reggaetón" to "genre:\"reggaeton\"",
    "Trap latino" to "genre:\"trap latino\"",
    "Regional mexicano" to "genre:\"musica mexicana\"",
    "Pop en español" to "genre:\"latin pop\"",
    "Rock en español" to "genre:\"rock en espanol\"",
    "R&B" to "genre:\"r&b\"",
    "Rap en español" to "genre:\"rap latina\"",
    "Banda" to "genre:\"banda\"",
    "Cumbia" to "genre:\"cumbia\"",
    "Para relajarte" to "genre:\"lo-fi\"",
    "Para entrenar" to "workout",
    "Fiesta" to "genre:\"dance pop\"",
    "Pop" to "genre:\"pop\"",
    "Hip hop" to "genre:\"hip hop\"",
    "Sad" to "sad",
    "Indie" to "genre:\"indie\"",
    "Electrónica" to "genre:\"edm\"",
)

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

    /** Tus canciones más repetidas en Mi Música. */
    @Synchronized
    fun mostPlayed(n: Int): List<Track> {
        val count = mutableMapOf<String, Int>(); val first = mutableMapOf<String, Track>()
        entries.forEach { (_, t) -> val k = Merge.key(t); count[k] = (count[k] ?: 0) + 1; first.putIfAbsent(k, t) }
        return count.entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(n).mapNotNull { first[it.key] }
    }

    /** Canciones que te gustaban hace tiempo y ya no pones (más de 2 semanas). */
    @Synchronized
    fun forgotten(n: Int): List<Track> {
        val cut = System.currentTimeMillis() - 14L * 86_400_000
        val recentKeys = entries.filter { it.first >= cut }.map { Merge.key(it.second) }.toSet()
        val count = mutableMapOf<String, Int>(); val first = mutableMapOf<String, Track>()
        entries.filter { it.first < cut }.forEach { (_, t) -> val k = Merge.key(t); if (k !in recentKeys) { count[k] = (count[k] ?: 0) + 1; first.putIfAbsent(k, t) } }
        return count.entries.sortedByDescending { it.value }.take(n).mapNotNull { first[it.key] }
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
            .distinctBy { it.lowercase() }.take(3)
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

        // Tus favoritas según Spotify
        val topShortJob = async { if (!sp) emptyList() else runCatching { spotify.topTracks("short_term") }.getOrDefault(emptyList()) }
        val topLongJob = async { if (!sp) emptyList() else runCatching { spotify.topTracks("long_term") }.getOrDefault(emptyList()) }
        val likesJob = async { if (!sp) emptyList() else runCatching { spotify.likedTracks(100) }.getOrDefault(emptyList()).shuffled().take(20) }

        // Géneros y estados de ánimo: primero los tuyos, luego otros que cambian cada día
        val day = (System.currentTimeMillis() / 86_400_000).toInt()
        val moodJob = async {
            if (!sp) return@async emptyList<RecSection>()
            val yours = runCatching { spTop.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
                .getOrDefault(emptyList()).drop(2).take(2)
            val rotating = MOODS.shuffled(java.util.Random(day.toLong())).take(3)
            (yours.take(1).map { it.replaceFirstChar { c -> c.titlecase() } to "genre:\"$it\"" } + rotating).take(4).map { (title, q) ->
                async {
                    val list = runCatching { spotify.search(q) }.getOrDefault(emptyList()).shuffled(java.util.Random(day.toLong()))
                    RecSection("mood-$title", title, "Para hoy", list)
                }
            }.map { it.await() }
        }
        val newJob = async {
            if (!sp) return@async null
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            val g = spTop.flatMap { it.genres }.firstOrNull()
            val list = runCatching { spotify.search(if (g != null) "year:$year genre:\"$g\"" else "year:$year") }.getOrDefault(emptyList())
            RecSection("new", "Lo nuevo de $year", "Estrenos de este año" + (g?.let { " · $it" } ?: ""), fresh(list))
        }
        val trendWorldJob = async {
            if (!yt) return@async null
            val region = Locale.getDefault().country.ifBlank { "MX" }
            if (region == "US") return@async null
            RecSection("trending-us", "Tendencias en EE. UU.", "Lo más escuchado en Estados Unidos",
                runCatching { youtube.trending("US") }.getOrDefault(emptyList()))
        }

        // Orden de las filas
        val out = mutableListOf<RecSection>()
        val recentMine = log.recent(15)
        if (recentMine.isNotEmpty()) out += RecSection("recent", "Escuchado recientemente", "En Mi Música", recentMine)
        val spRecent = spRecentJob.await().filter { r -> recentMine.none { it.ref == r.ref } }
        if (spRecent.isNotEmpty()) out += RecSection("sp-recent", "Reciente en Spotify", "Lo último que pusiste en Spotify", spRecent)

        val topShort = topShortJob.await()
        if (topShort.isNotEmpty()) out += RecSection("fav-month", "Tus favoritas del mes", "Lo que más has escuchado últimamente", topShort)
        val mine = log.mostPlayed(20)
        if (mine.size >= 3) out += RecSection("most-played", "Tus repetidas", "Las que más pones en Mi Música", mine)

        val more = moreJobs.map { it.await() }
        val genres = genreJob.await()
        val moods = moodJob.await()
        // Mezcla de tus artistas: un poco de cada uno
        val mix = more.flatMap { it.tracks.take(5) }.shuffled()
        if (mix.size >= 6) out += RecSection("mix", "Mezcla para ti", "Tus artistas, revueltos", mix)
        more.getOrNull(0)?.let { out += it }
        newJob.await()?.let { out += it }
        genres.getOrNull(0)?.let { out += it }
        moods.getOrNull(0)?.let { out += it }
        likesJob.await().let { if (it.size >= 3) out += RecSection("likes", "De tus me gusta", "Para volver a escucharlas", it) }
        scJob.await()?.let { out += it }
        more.getOrNull(1)?.let { out += it }
        moods.getOrNull(1)?.let { out += it }
        trendJob.await()?.let { out += it }
        topLongJob.await().let { if (it.isNotEmpty()) out += RecSection("classics", "Tus clásicas", "Las que llevas años escuchando", it) }
        genres.getOrNull(1)?.let { out += it }
        moods.getOrNull(2)?.let { out += it }
        log.forgotten(15).let { if (it.size >= 3) out += RecSection("forgotten", "Hace mucho no las pones", "Tus favoritas de antes", it) }
        more.drop(2).forEach { out += it }
        moods.drop(3).forEach { out += it }
        trendWorldJob.await()?.let { out += it }

        // Sin repetir la misma canción en varias filas de descubrimiento, y sin filas casi vacías
        val seen = mutableSetOf<String>()
        out.map { s ->
            if (s.id in setOf("recent", "sp-recent", "fav-month", "most-played", "likes", "classics", "forgotten")) s
            else s.copy(tracks = s.tracks.filter { seen.add(Merge.key(it)) }.take(15))
        }.filter { it.tracks.size >= 3 }
    }
}

/** Guarda "Para ti" en el teléfono para mostrarlo al instante al abrir la app. */
object RecCache {
    fun write(file: File, list: List<RecSection>) {
        val arr = JSONArray()
        list.forEach { s ->
            val tracks = JSONArray()
            s.tracks.forEach { x ->
                tracks.put(JSONObject().put("s", x.source.name).put("r", x.ref).put("t", x.title).put("a", x.artist)
                    .put("img", x.artwork ?: "").put("d", x.durationMs).put("id", x.apiId ?: "").put("dl", x.downloadable))
            }
            arr.put(JSONObject().put("id", s.id).put("title", s.title).put("sub", s.subtitle ?: "").put("tracks", tracks))
        }
        file.writeText(JSONObject().put("at", System.currentTimeMillis()).put("list", arr).toString())
    }

    fun read(file: File): Pair<Long, List<RecSection>>? {
        if (!file.exists()) return null
        val j = JSONObject(file.readText())
        val list = j.getJSONArray("list").mapObjects { s ->
            RecSection(s.getString("id"), s.getString("title"), s.optString("sub").ifBlank { null },
                s.getJSONArray("tracks").mapObjects { t ->
                    Track(Source.valueOf(t.getString("s")), t.getString("r"), t.optString("t"), t.optString("a"),
                        t.optString("img").ifBlank { null }, t.optLong("d"), t.optString("id").ifBlank { null }, t.optBoolean("dl"))
                })
        }
        return j.getLong("at") to list
    }
}
