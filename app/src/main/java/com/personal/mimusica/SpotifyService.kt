package com.personal.mimusica

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.coroutines.delay
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Spotify: login con PKCE (sin secreto), búsqueda con la Web API y reproducción
 * controlando la app oficial de Spotify del teléfono (Spotify Connect, requiere Premium).
 */
class SpotifyService(private val context: Context, private val prefs: Prefs) {

    companion object {
        const val REDIRECT_URI = "mimusica://spotify-callback"
        private const val SCOPES =
            "user-read-playback-state user-modify-playback-state user-read-currently-playing " +
                "user-top-read user-read-recently-played " +
                "user-library-read playlist-read-private playlist-read-collaborative " +
                "streaming user-read-email user-read-private"
        private const val API = "https://api.spotify.com/v1"
        const val SPOTIFY_PACKAGE = "com.spotify.music"
    }

    val isConfigured get() = prefs.spotifyClientId.isNotBlank()
    val isLoggedIn get() = prefs.spotifyRefresh.isNotBlank()

    // ---------- Login ----------

    fun startLogin() {
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = b64(bytes)
        prefs.spotifyVerifier = verifier
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val url = "https://accounts.spotify.com/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", prefs.spotifyClientId)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", REDIRECT_URI)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("scope", SCOPES)
            .build().toString()
        val intent = CustomTabsIntent.Builder().build()
        intent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.launchUrl(context, Uri.parse(url))
    }

    /** Se llama cuando Spotify regresa a mimusica://spotify-callback?code=… */
    suspend fun handleRedirect(uri: Uri) {
        uri.getQueryParameter("error")?.let { throw ApiException("Spotify rechazó el acceso: $it") }
        val code = uri.getQueryParameter("code") ?: throw ApiException("Spotify no devolvió código")
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("client_id", prefs.spotifyClientId)
            .add("code_verifier", prefs.spotifyVerifier)
            .build()
        saveTokens(Http.json(Request.Builder().url("https://accounts.spotify.com/api/token").post(form).build()))
    }

    fun logout() {
        prefs.spotifyAccess = ""; prefs.spotifyRefresh = ""; prefs.spotifyExpiresAt = 0
    }

    private fun saveTokens(j: JSONObject) {
        prefs.spotifyAccess = j.getString("access_token")
        j.optString("refresh_token").takeIf { it.isNotBlank() }?.let { prefs.spotifyRefresh = it }
        prefs.spotifyExpiresAt = System.currentTimeMillis() + j.optLong("expires_in", 3600) * 1000 - 60_000
    }

    private suspend fun token(): String {
        if (!isLoggedIn) throw ApiException("Inicia sesión en Spotify en Ajustes")
        if (System.currentTimeMillis() >= prefs.spotifyExpiresAt) {
            val form = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", prefs.spotifyRefresh)
                .add("client_id", prefs.spotifyClientId)
                .build()
            saveTokens(Http.json(Request.Builder().url("https://accounts.spotify.com/api/token").post(form).build()))
        }
        return prefs.spotifyAccess
    }

    private suspend fun req(path: String) = Request.Builder().url(API + path).header("Authorization", "Bearer ${token()}")

    // ---------- Búsqueda ----------

    suspend fun search(q: String): List<Track> {
        // Las apps en modo desarrollo de Spotify tienen un límite bajo de resultados por búsqueda:
        // se piden 10 y, si Spotify rechaza el límite, se reintenta con su valor por defecto.
        suspend fun run(limit: String?): List<Track> {
            val url = "$API/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", q).addQueryParameter("type", "track")
                .apply { limit?.let { addQueryParameter("limit", it) } }
                .build()
            val j = Http.json(Request.Builder().url(url).header("Authorization", "Bearer ${token()}").build())
            return j.getJSONObject("tracks").getJSONArray("items").mapObjects(::toTrack)
        }
        return try {
            run("10")
        } catch (e: ApiException) {
            if (e.message?.contains("limit", ignoreCase = true) == true) run(null) else throw e
        }
    }

    data class ArtistInfo(val name: String, val genres: List<String>, val image: String? = null, val id: String? = null, val followers: Int = 0)

    /** Para el autocompletado: hasta 2 artistas y 3 canciones que empiezan como lo que escribes. */
    suspend fun quick(q: String): Pair<List<ArtistInfo>, List<Track>> {
        val enc = java.net.URLEncoder.encode(q, "UTF-8")
        val j = getLimited("/search?type=artist,track&q=$enc", 4)
        val artists = j.optJSONObject("artists")?.optJSONArray("items")?.mapObjects { a ->
            val imgs = a.optJSONArray("images")
            ArtistInfo(a.optString("name"), emptyList(),
                imgs?.optJSONObject((imgs.length() - 1).coerceAtLeast(0))?.optString("url"))
        }.orEmpty().take(2)
        val tracks = j.optJSONObject("tracks")?.optJSONArray("items")?.mapObjects(::toTrack).orEmpty().take(3)
        return artists to tracks
    }

    /** GET con límite; si Spotify rechaza el límite (modo desarrollo), reintenta sin él. */
    private suspend fun getLimited(path: String, limit: Int): JSONObject {
        val sep = if (path.contains('?')) "&" else "?"
        return try {
            Http.json(req("$path${sep}limit=$limit").build())
        } catch (e: ApiException) {
            if (e.message?.contains("limit", true) == true) Http.json(req(path).build()) else throw e
        }
    }

    private fun artistOf(j: JSONObject) = ArtistInfo(
        j.optString("name"),
        j.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty(),
        j.optJSONArray("images")?.optJSONObject(0)?.optString("url")?.ifBlank { null },
        j.optString("id").ifBlank { null },
        j.optJSONObject("followers")?.optInt("total") ?: 0,
    )

    /** Las canciones más populares de un artista (si Spotify no da ese dato, se buscan por su nombre). */
    suspend fun artistTopTracks(a: ArtistInfo): List<Track> {
        val top = a.id?.let { id ->
            runCatching {
                Http.json(req("/artists/$id/top-tracks?market=from_token").build()).optJSONArray("tracks")
                    ?.mapObjects { playable(toTrack(it)) }.orEmpty()
            }.getOrDefault(emptyList())
        }.orEmpty()
        return top.ifEmpty { runCatching { search("artist:\"${a.name}\"") }.getOrDefault(emptyList()) }
    }

    /** Recorre todas las páginas de una lista de Spotify (hasta [max] elementos). */
    private suspend fun pagedItems(path: String, max: Int): Pair<List<JSONObject>, Int> {
        val first = getLimited(path, 50)
        val total = first.optInt("total", 0)
        val out = first.optJSONArray("items")?.mapObjects { it }.orEmpty().toMutableList()
        var next = first.optString("next").takeIf { it.startsWith("http") }
        while (next != null && out.size < max) {
            val j = Http.json(Request.Builder().url(next).header("Authorization", "Bearer ${token()}").build())
            out += j.optJSONArray("items")?.mapObjects { it }.orEmpty()
            next = j.optString("next").takeIf { it.startsWith("http") }
        }
        return out.take(max) to total
    }

    private fun playable(t: Track?) = t?.takeIf { it.ref.startsWith("spotify:track:") }

    /** Tus canciones con "Me gusta" en Spotify. */
    suspend fun likedTracks(max: Int = 600): List<Track> =
        pagedItems("/me/tracks", max).first.mapNotNull { playable(it.optJSONObject("track")?.let(::toTrack)) }

    suspend fun likedCount(): Int = getLimited("/me/tracks", 1).optInt("total", 0)

    /** Tus playlists de Spotify (propias y seguidas). */
    suspend fun myPlaylists(): List<RemotePlaylist> = pagedItems("/me/playlists", 200).first.mapNotNull { p ->
        val id = p.optString("id").ifBlank { return@mapNotNull null }
        val count = p.optJSONObject("tracks")?.optInt("total") ?: p.optJSONObject("items")?.optInt("total") ?: 0
        RemotePlaylist(Source.SPOTIFY, id, p.optString("name"),
            p.optJSONArray("images")?.optJSONObject(0)?.optString("url"), count)
    }

    /** Canciones de una playlist de Spotify. */
    suspend fun playlistTracks(id: String, max: Int = 600): List<Track> {
        val items = try { pagedItems("/playlists/$id/items", max).first }
        catch (e: ApiException) { pagedItems("/playlists/$id/tracks", max).first }
        return items.mapNotNull { playable((it.optJSONObject("item") ?: it.optJSONObject("track"))?.let(::toTrack)) }
    }

    /** Tus artistas más escuchados en Spotify (requiere el permiso user-top-read). */
    suspend fun topArtists(): List<ArtistInfo> =
        getLimited("/me/top/artists?time_range=medium_term", 10).getJSONArray("items").mapObjects(::artistOf)

    /** Tus canciones más escuchadas en Spotify: short_term (≈4 semanas), medium_term (≈6 meses), long_term (años). */
    suspend fun topTracks(range: String): List<Track> =
        getLimited("/me/top/tracks?time_range=$range", 30).getJSONArray("items").mapObjects { playable(toTrack(it)) }

    /** Lo último que escuchaste en Spotify (en cualquier dispositivo). */
    suspend fun recentlyPlayed(): List<Track> =
        getLimited("/me/player/recently-played", 20).getJSONArray("items")
            .mapObjects { it.optJSONObject("track")?.let(::toTrack) }
            .distinctBy { it.ref }

    suspend fun findArtist(name: String): ArtistInfo? {
        val q = java.net.URLEncoder.encode(name, "UTF-8")
        return getLimited("/search?type=artist&q=$q", 1).optJSONObject("artists")
            ?.optJSONArray("items")?.optJSONObject(0)?.let(::artistOf)
    }

    suspend fun track(id: String): Track? = toTrack(Http.json(req("/tracks/$id").build()))

    private fun toTrack(t: JSONObject): Track? {
        val uri = t.optString("uri").ifBlank { return null }
        val artists = t.optJSONArray("artists")?.mapObjects { it.optString("name") }?.joinToString(", ").orEmpty()
        val images = t.optJSONObject("album")?.optJSONArray("images")
        return Track(
            Source.SPOTIFY, uri, t.optString("name"), artists,
            images?.optJSONObject(images.length().coerceAtMost(2) - 1)?.optString("url")
                ?: images?.optJSONObject(0)?.optString("url"),
            t.optLong("duration_ms"),
        )
    }

    // ---------- Reproducción (Spotify Connect) ----------

    data class State(val uri: String?, val playing: Boolean, val progressMs: Long, val durationMs: Long)

    private suspend fun devices(): List<JSONObject> =
        Http.json(req("/me/player/devices").build()).getJSONArray("devices").mapObjects { it }

    /** Busca un dispositivo; si no hay ninguno, abre la app de Spotify y espera a que aparezca. */
    private suspend fun deviceId(): String {
        fun pick(list: List<JSONObject>) =
            list.firstOrNull { it.optBoolean("is_active") && !it.optBoolean("is_restricted") }
                ?: list.firstOrNull { it.optString("type").equals("Smartphone", true) }
                ?: list.firstOrNull()

        pick(devices())?.let { return it.getString("id") }

        val launch = context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)
            ?: throw ApiException("Instala la app de Spotify para reproducir sus canciones")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        repeat(12) {
            delay(1000)
            pick(devices())?.let { return it.getString("id") }
        }
        throw ApiException("Spotify no aparece como dispositivo. Abre Spotify, reproduce algo un segundo y vuelve a intentarlo")
    }

    /** Reproduce en un dispositivo concreto (el reproductor de Spotify dentro de Mi Música). */
    suspend fun playOn(deviceId: String, uri: String) {
        val body = { JSONObject().put("uris", JSONArray().put(uri)).toString().toRequestBody() }
        try { Http.call(req("/me/player/play?device_id=$deviceId").put(body()).build()) }
        catch (e: ApiException) {
            if (e.message?.contains("404") != true) throw e
            Http.call(req("/me/player").put(JSONObject().put("device_ids", JSONArray().put(deviceId)).put("play", false).toString().toRequestBody()).build())
            delay(800)
            Http.call(req("/me/player/play?device_id=$deviceId").put(body()).build())
        }
    }

    /** Token para el reproductor de Spotify dentro de la app. */
    suspend fun accessToken(): String = token()

    suspend fun play(uri: String) {
        val id = deviceId()
        val body = JSONObject().put("uris", JSONArray().put(uri)).toString().toRequestBody()
        Http.call(req("/me/player/play?device_id=$id").put(body).build())
    }

    suspend fun pause() = Http.call(req("/me/player/pause").put(ByteArray(0).toRequestBody()).build())
    suspend fun resume() = Http.call(req("/me/player/play").put(ByteArray(0).toRequestBody()).build())
    suspend fun seek(ms: Long) = Http.call(req("/me/player/seek?position_ms=$ms").put(ByteArray(0).toRequestBody()).build())

    suspend fun state(): State? {
        val body = Http.call(req("/me/player").build())
        if (body.isBlank()) return null
        val j = JSONObject(body)
        val item = j.optJSONObject("item")
        return State(item?.optString("uri"), j.optBoolean("is_playing"), j.optLong("progress_ms"), item?.optLong("duration_ms") ?: 0)
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
