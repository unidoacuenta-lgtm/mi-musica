package com.personal.mimusica

import android.text.Html
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import kotlinx.coroutines.async

/** Predicciones de lo que vas a escribir (las mismas sugerencias de búsqueda de YouTube, sin clave). */
object Suggest {
    suspend fun fetch(q: String): List<String> {
        val url = "https://suggestqueries.google.com/complete/search".toHttpUrl().newBuilder()
            .addQueryParameter("client", "firefox").addQueryParameter("ds", "yt")
            .addQueryParameter("hl", java.util.Locale.getDefault().language)
            .addQueryParameter("ie", "utf-8").addQueryParameter("oe", "utf-8")
            .addQueryParameter("q", q).build()
        val arr = org.json.JSONArray(Http.call(Request.Builder().url(url).build())).optJSONArray(1) ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }
}

/** YouTube / YouTube Music: búsqueda con la YouTube Data API v3 (clave gratis de Google Cloud). */
class YouTubeService(private val prefs: Prefs) {
    val isConfigured get() = prefs.youtubeKey.isNotBlank()

    suspend fun search(q: String): List<Track> {
        val url = "https://www.googleapis.com/youtube/v3/search".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("type", "video")
            .addQueryParameter("videoCategoryId", "10") // Música
            .addQueryParameter("videoEmbeddable", "true")
            .addQueryParameter("maxResults", "20")
            .addQueryParameter("q", q)
            .addQueryParameter("key", prefs.youtubeKey)
            .build()
        return Http.json(Request.Builder().url(url).build()).getJSONArray("items").mapObjects { item ->
            val id = item.optJSONObject("id")?.optString("videoId").orEmpty().ifBlank { return@mapObjects null }
            val s = item.getJSONObject("snippet")
            Track(
                Source.YOUTUBE, id,
                unescape(s.optString("title")),
                unescape(s.optString("channelTitle")).removeSuffix(" - Topic"),
                s.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"),
            )
        }
    }

    /** Música en tendencia en YouTube para un país (p. ej. "MX"). */
    suspend fun trending(region: String): List<Track> {
        val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("chart", "mostPopular")
            .addQueryParameter("videoCategoryId", "10")
            .addQueryParameter("regionCode", region)
            .addQueryParameter("maxResults", "20")
            .addQueryParameter("key", prefs.youtubeKey)
            .build()
        return Http.json(Request.Builder().url(url).build()).getJSONArray("items").mapObjects { item ->
            val id = item.optString("id").ifBlank { return@mapObjects null }
            val s = item.getJSONObject("snippet")
            Track(
                Source.YOUTUBE, id, unescape(s.optString("title")),
                unescape(s.optString("channelTitle")).removeSuffix(" - Topic"),
                s.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"),
            )
        }
    }

    // ---------- Tu cuenta (requiere haber conectado YouTube) ----------

    private suspend fun authed(url: okhttp3.HttpUrl, token: String) =
        Http.json(Request.Builder().url(url).header("Authorization", "Bearer $token").build())

    private fun base(path: String) = "https://www.googleapis.com/youtube/v3/$path".toHttpUrl().newBuilder()

    /** Canciones con "Me gusta" en YouTube / YouTube Music (solo música: sin videos normales ni shorts). */
    suspend fun likes(token: String, max: Int = 300): List<Track> {
        val out = mutableListOf<Track>()
        var page: String? = null
        var pages = 0
        do {
            pages++
            val j = authed(base("videos").addQueryParameter("myRating", "like").addQueryParameter("part", "snippet,contentDetails,player")
                .addQueryParameter("maxHeight", "360") // así YouTube dice si el video es vertical
                .addQueryParameter("maxResults", "50").apply { page?.let { addQueryParameter("pageToken", it) } }.build(), token)
            val music = j.optJSONArray("items")?.mapObjects { v ->
                val s = v.optJSONObject("snippet") ?: return@mapObjects null
                // Categoría 10 = Música (incluye lo de YouTube Music y los canales "- Topic")
                val isMusic = s.optString("categoryId") == "10" || s.optString("channelTitle").endsWith(" - Topic")
                if (!isMusic) return@mapObjects null
                val pl = v.optJSONObject("player")
                val vertical = pl != null && pl.optInt("embedHeight") > pl.optInt("embedWidth") * 1.1 && pl.optInt("embedWidth") > 0
                Liked(Track(Source.YOUTUBE, v.optString("id"), unescape(s.optString("title")),
                    unescape(s.optString("channelTitle")).removeSuffix(" - Topic"),
                    s.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"),
                    isoDuration(v.optJSONObject("contentDetails")?.optString("duration"))), vertical)
            }.orEmpty()
            out += withoutShorts(music)
            page = j.optString("nextPageToken").ifBlank { null }
        } while (page != null && out.size < max && pages < 30)
        saveShortsCache()
        return out.take(max)
    }

    private class Liked(val track: Track, val vertical: Boolean)

    /**
     * Muchos shorts vienen marcados como "Música" (por la canción de fondo), así que la categoría no basta.
     * Los shorts duran 3 min o menos: a esos le preguntamos a YouTube si son short (youtube.com/shorts/ID
     * responde normal si lo es y te manda a /watch si no). La respuesta se guarda para no preguntar otra vez.
     */
    private suspend fun withoutShorts(list: List<Liked>): List<Track> = kotlinx.coroutines.coroutineScope {
        val checks = list.map { l ->
            val d = l.track.durationMs
            if (d > 181_000) null
            else async { shortsGate.acquire(); try { isShort(l.track.ref) } finally { shortsGate.release() } }
        }
        list.mapIndexedNotNull { i, l ->
            val d = l.track.durationMs
            val short = if (checks[i] == null) false
            else checks[i]!!.await() ?: (l.vertical || (d in 1..60_000)) // si no se pudo preguntar: vertical o de 1 min = short
            if (short) null else l.track
        }
    }

    private val shortsGate = kotlinx.coroutines.sync.Semaphore(6)
    private val noRedirects by lazy { Http.client.newBuilder().followRedirects(false).followSslRedirects(false).build() }
    private val shortsCache: MutableMap<String, Boolean> by lazy {
        java.util.concurrent.ConcurrentHashMap<String, Boolean>().apply {
            prefs.ytShortsCache.split(',').forEach { e ->
                val k = e.substringBefore(':'); val v = e.substringAfter(':', "")
                if (k.isNotBlank() && v.isNotBlank()) put(k, v == "1")
            }
        }
    }

    /** true = es short, false = video normal, null = no se pudo saber. */
    private suspend fun isShort(id: String): Boolean? {
        shortsCache[id]?.let { return it }
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                noRedirects.newCall(Request.Builder().url("https://www.youtube.com/shorts/$id").head()
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                    .build()).execute().use { res ->
                    val to = res.header("Location").orEmpty()
                    when {
                        res.code == 200 -> true
                        res.code in 300..399 && to.contains("/watch") -> false
                        else -> null // p. ej. YouTube pidió verificar que no eres robot
                    }
                }
            }.getOrNull()
        }
        if (r != null) shortsCache[id] = r
        return r
    }

    private fun saveShortsCache() {
        prefs.ytShortsCache = shortsCache.entries.toList().takeLast(3000).joinToString(",") { "${it.key}:${if (it.value) 1 else 0}" }
    }

    suspend fun likesCount(token: String): Int =
        authed(base("videos").addQueryParameter("myRating", "like").addQueryParameter("part", "id")
            .addQueryParameter("maxResults", "1").build(), token).optJSONObject("pageInfo")?.optInt("totalResults") ?: 0

    suspend fun myPlaylists(token: String): List<RemotePlaylist> =
        authed(base("playlists").addQueryParameter("mine", "true").addQueryParameter("part", "snippet,contentDetails")
            .addQueryParameter("maxResults", "50").build(), token).optJSONArray("items")?.mapObjects { p ->
            val s = p.optJSONObject("snippet") ?: return@mapObjects null
            RemotePlaylist(Source.YOUTUBE, p.optString("id"), unescape(s.optString("title")),
                s.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"),
                p.optJSONObject("contentDetails")?.optInt("itemCount") ?: 0)
        }.orEmpty()

    suspend fun playlistItems(token: String, id: String, max: Int = 400): List<Track> {
        val out = mutableListOf<Track>()
        var page: String? = null
        do {
            val j = authed(base("playlistItems").addQueryParameter("playlistId", id).addQueryParameter("part", "snippet")
                .addQueryParameter("maxResults", "50").apply { page?.let { addQueryParameter("pageToken", it) } }.build(), token)
            out += j.optJSONArray("items")?.mapObjects { it2 ->
                val s = it2.optJSONObject("snippet") ?: return@mapObjects null
                val vid = s.optJSONObject("resourceId")?.optString("videoId").orEmpty().ifBlank { return@mapObjects null }
                val title = unescape(s.optString("title"))
                if (title == "Deleted video" || title == "Private video") return@mapObjects null
                Track(Source.YOUTUBE, vid, title,
                    unescape(s.optString("videoOwnerChannelTitle")).removeSuffix(" - Topic"),
                    s.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"))
            }.orEmpty()
            page = j.optString("nextPageToken").ifBlank { null }
        } while (page != null && out.size < max)
        return out.take(max)
    }

    /** "PT3M20S" → 200000 ms */
    private fun isoDuration(d: String?): Long {
        if (d.isNullOrBlank()) return 0
        val m = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").find(d) ?: return 0
        val (h, mi, se) = m.destructured
        return ((h.toLongOrNull() ?: 0) * 3600 + (mi.toLongOrNull() ?: 0) * 60 + (se.toLongOrNull() ?: 0)) * 1000
    }

    /** Info de un video pegado como enlace (no necesita clave). */
    suspend fun fromId(id: String): Track {
        val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("url", "https://www.youtube.com/watch?v=$id").build()
        val j = runCatching { Http.json(Request.Builder().url(url).build()) }.getOrNull()
        return Track(
            Source.YOUTUBE, id,
            j?.optString("title")?.ifBlank { null } ?: "Video de YouTube",
            j?.optString("author_name").orEmpty().removeSuffix(" - Topic"),
            "https://i.ytimg.com/vi/$id/mqdefault.jpg",
        )
    }

    @Suppress("DEPRECATION")
    private fun unescape(s: String) = Html.fromHtml(s).toString()
}

/**
 * SoundCloud: búsqueda con la API oficial (client credentials) y reproducción con el
 * reproductor oficial incrustado (widget). Pegar un enlace de SoundCloud funciona sin claves.
 */
class SoundCloudService(private val prefs: Prefs) {
    val isConfigured get() = prefs.soundcloudClientId.isNotBlank() && prefs.soundcloudSecret.isNotBlank()

    suspend fun token(): String {
        if (prefs.soundcloudToken.isBlank() || System.currentTimeMillis() >= prefs.soundcloudExpiresAt) {
            val req = Request.Builder().url("https://secure.soundcloud.com/oauth/token")
                .header("Authorization", Credentials.basic(prefs.soundcloudClientId, prefs.soundcloudSecret))
                .header("Accept", "application/json; charset=utf-8")
                .post(FormBody.Builder().add("grant_type", "client_credentials").build())
                .build()
            val j = Http.json(req)
            prefs.soundcloudToken = j.getString("access_token")
            prefs.soundcloudExpiresAt = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000
        }
        return prefs.soundcloudToken
    }

    suspend fun search(q: String): List<Track> {
        val url = "https://api.soundcloud.com/tracks".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("limit", "20")
            .addQueryParameter("access", "playable")
            .build()
        return parse(get(url.toString()))
    }

    /** Canciones relacionadas con una de SoundCloud (para Recomendados). */
    suspend fun related(id: String): List<Track> =
        parse(get("https://api.soundcloud.com/tracks/$id/related?limit=12&access=playable"))

    private suspend fun get(url: String) = Http.call(
        Request.Builder().url(url)
            .header("Authorization", "OAuth ${token()}")
            .header("Accept", "application/json; charset=utf-8")
            .build()
    )

    private fun parse(body: String): List<Track> {
        val arr = if (body.trimStart().startsWith("[")) org.json.JSONArray(body)
        else org.json.JSONObject(body).optJSONArray("collection") ?: org.json.JSONArray()
        return arr.mapObjects { t ->
            val link = t.optString("permalink_url").ifBlank { return@mapObjects null }
            Track(
                Source.SOUNDCLOUD, link, t.optString("title"),
                t.optJSONObject("user")?.optString("username").orEmpty(),
                (t.optString("artwork_url").ifBlank { null }
                    ?: t.optJSONObject("user")?.optString("avatar_url"))
                    ?.replace("-large.", "-t300x300."),
                t.optLong("duration"),
                apiId = t.optLong("id").takeIf { it > 0 }?.toString(),
                downloadable = t.optBoolean("downloadable"),
            )
        }
    }

    /** Info de un enlace pegado (oEmbed, sin claves). */
    suspend fun fromUrl(link: String): Track {
        val url = "https://soundcloud.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("format", "json").addQueryParameter("url", link).build()
        val j = Http.json(Request.Builder().url(url).build())
        return Track(
            Source.SOUNDCLOUD, link,
            j.optString("title").substringBefore(" by ${j.optString("author_name")}").ifBlank { "SoundCloud" },
            j.optString("author_name"), j.optString("thumbnail_url").ifBlank { null },
        )
    }
}
