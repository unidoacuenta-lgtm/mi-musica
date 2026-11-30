package com.personal.mimusica

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class Source(val label: String, val color: Color) {
    LOCAL("Descargas", Color(0xFFB9A8FF)),
    SPOTIFY("Spotify", Color(0xFF1DB954)),
    SOUNDCLOUD("SoundCloud", Color(0xFFFF5500)),
    YOUTUBE("YouTube", Color(0xFFFF0033)),
}

/**
 * Una canción de cualquier servicio.
 * [ref] = URI de Spotify (spotify:track:…), ID de video de YouTube, URL de SoundCloud
 * o ruta del archivo (descargas).
 * [apiId] = ID numérico de SoundCloud; [downloadable] = el artista permite descargarla.
 */
data class Track(
    val source: Source,
    val ref: String,
    val title: String,
    val artist: String,
    val artwork: String?,
    val durationMs: Long = 0,
    val apiId: String? = null,
    val downloadable: Boolean = false,
)

class ApiException(message: String) : IOException(message)

/** Playlist (o "Me gusta") que vive en Spotify o YouTube. */
data class RemotePlaylist(
    val source: Source, val id: String, val name: String, val image: String?, val count: Int,
    val isLikes: Boolean = false,
)

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Spotify limita cuántas consultas por segundo acepta: las de lectura van de 2 en 2 (play/pausa no esperan). */
    private val spotifyReads = kotlinx.coroutines.sync.Semaphore(2)

    /** Ejecuta la petición y devuelve el cuerpo (vacío si no hay). Lanza ApiException si falla. */
    suspend fun call(req: Request): String {
        val throttled = req.url.host == "api.spotify.com" && req.method == "GET"
        var attempt = 0
        while (true) {
            try {
                return if (throttled) { spotifyReads.acquire(); try { callOnce(req) } finally { spotifyReads.release() } }
                else callOnce(req)
            } catch (e: TooManyRequests) {
                // "Demasiadas consultas": esperamos lo que pide el servicio y reintentamos
                // Para reproducir no esperamos mucho: mejor avisar que dejarte 10 s sin música
                val maxWait = if (req.method == "GET") 10 else 4
                if (attempt >= 2 || e.waitSec > maxWait) throw ApiException("Spotify pidió esperar un momento (muchas consultas seguidas). Intenta en ${e.waitSec} s")
                attempt++
                kotlinx.coroutines.delay(e.waitSec * 1000L + 300)
            }
        }
    }

    private class TooManyRequests(val waitSec: Int) : IOException("429")

    private suspend fun callOnce(req: Request): String = withContext(Dispatchers.IO) {
        val resp = try {
            client.newCall(req).execute()
        } catch (e: java.net.UnknownHostException) {
            throw ApiException("Sin conexión a internet")
        } catch (e: java.net.ConnectException) {
            throw ApiException("Sin conexión a internet")
        } catch (e: java.net.SocketTimeoutException) {
            throw ApiException("La conexión tardó demasiado")
        }
        resp.use { r ->
            val body = r.body?.string().orEmpty()
            if (r.code == 429) throw TooManyRequests((r.header("Retry-After")?.toIntOrNull() ?: 2).coerceAtLeast(1))
            if (!r.isSuccessful) {
                val msg = runCatching {
                    val j = JSONObject(body)
                    val e = j.opt("error")
                    when (e) {
                        is JSONObject -> e.optString("message")
                        is String -> j.optString("error_description", e)
                        else -> j.optString("message")
                    }
                }.getOrNull().orEmpty().ifBlank { body.take(200) }
                throw ApiException("HTTP ${r.code}: $msg")
            }
            body
        }
    }

    suspend fun json(req: Request): JSONObject = call(req).let { if (it.isBlank()) JSONObject() else JSONObject(it) }
}

inline fun <T> JSONArray.mapObjects(f: (JSONObject) -> T?): List<T> =
    (0 until length()).mapNotNull { i -> optJSONObject(i)?.let(f) }

/** Claves y tokens guardados solo en este teléfono. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("mimusica", Context.MODE_PRIVATE)

    var spotifyClientId: String
        get() = p.getString("sp_client", "")!!
        set(v) = p.edit().putString("sp_client", v.trim()).apply()
    var spotifyAccess: String
        get() = p.getString("sp_access", "")!!
        set(v) = p.edit().putString("sp_access", v).apply()
    var spotifyRefresh: String
        get() = p.getString("sp_refresh", "")!!
        set(v) = p.edit().putString("sp_refresh", v).apply()
    var spotifyExpiresAt: Long
        get() = p.getLong("sp_exp", 0)
        set(v) = p.edit().putLong("sp_exp", v).apply()
    var spotifyVerifier: String
        get() = p.getString("sp_verifier", "")!!
        set(v) = p.edit().putString("sp_verifier", v).apply()

    var youtubeKey: String
        get() = p.getString("yt_key", "")!!
        set(v) = p.edit().putString("yt_key", v.trim()).apply()
    /** Qué videos con "Me gusta" ya se revisaron si son shorts ("id:1,id:0,..."). */
    var ytShortsCache: String
        get() = p.getString("yt_shorts", "")!!
        set(v) = p.edit().putString("yt_shorts", v).apply()

    var soundcloudClientId: String
        get() = p.getString("sc_client", "")!!
        set(v) = p.edit().putString("sc_client", v.trim()).apply()
    var soundcloudSecret: String
        get() = p.getString("sc_secret", "")!!
        set(v) = p.edit().putString("sc_secret", v.trim()).apply()
    var soundcloudToken: String
        get() = p.getString("sc_token", "")!!
        set(v) = p.edit().putString("sc_token", v).apply()
    var soundcloudExpiresAt: Long
        get() = p.getLong("sc_exp", 0)
        set(v) = p.edit().putLong("sc_exp", v).apply()

    /** Solo si el repositorio de GitHub es privado (token de solo lectura). */
    var githubToken: String
        get() = p.getString("gh_token", "")!!
        set(v) = p.edit().putString("gh_token", v.trim()).apply()

    // Ecualizador
    var eqEnabled: Boolean
        get() = p.getBoolean("eq_on", false)
        set(v) = p.edit().putBoolean("eq_on", v).apply()
    var eqLevels: List<Int>
        get() = p.getString("eq_levels", "")!!.split(',').mapNotNull { it.toIntOrNull() }
        set(v) = p.edit().putString("eq_levels", v.joinToString(",")).apply()
    var eqBass: Int
        get() = p.getInt("eq_bass", 0)
        set(v) = p.edit().putInt("eq_bass", v).apply()
    var eqPreset: Int
        get() = p.getInt("eq_preset", -1)
        set(v) = p.edit().putInt("eq_preset", v).apply()
    var eqGlobal: Boolean
        get() = p.getBoolean("eq_global", false)
        set(v) = p.edit().putBoolean("eq_global", v).apply()

    // Reproducción
    var shuffle: Boolean
        get() = p.getBoolean("shuffle", false)
        set(v) = p.edit().putBoolean("shuffle", v).apply()
    var repeat: String
        get() = p.getString("repeat", "OFF")!!
        set(v) = p.edit().putString("repeat", v).apply()
    var autoplay: Boolean
        get() = p.getBoolean("autoplay", true)
        set(v) = p.edit().putBoolean("autoplay", v).apply()
    /** YouTube: true = ver el video, false = modo canción (portada). */
    var ytVideo: Boolean
        get() = p.getBoolean("yt_video", false)
        set(v) = p.edit().putBoolean("yt_video", v).apply()
    var showLyrics: Boolean
        get() = p.getBoolean("lyrics", false)
        set(v) = p.edit().putBoolean("lyrics", v).apply()

    /** Ya se conectó la cuenta de YouTube (me gusta y playlists). */
    var ytLinked: Boolean
        get() = p.getBoolean("yt_linked", false)
        set(v) = p.edit().putBoolean("yt_linked", v).apply()

    /** Apariencia personalizada (JSON, ver Look). */
    var look: String
        get() = p.getString("look", "")!!
        set(v) = p.edit().putString("look", v).apply()

    /** Avatar cuando no hay letra: "auto" (según el género) o el id de un avatar. */
    var avatarChoice: String
        get() = p.getString("avatar", "auto")!!
        set(v) = p.edit().putString("avatar", v).apply()
    /** Mostrar el avatar aunque la canción tenga letra (modo avatar). */
    var avatarAlways: Boolean
        get() = p.getBoolean("avatar_always", false)
        set(v) = p.edit().putBoolean("avatar_always", v).apply()

    /** Reproducir Spotify dentro de Mi Música (sin abrir la app de Spotify). */
    var spotifyInApp: Boolean
        get() = p.getBoolean("sp_inapp", true)
        set(v) = p.edit().putBoolean("sp_inapp", v).apply()

    var history: List<String>
        get() = p.getString("history", "")!!.split('\n').filter { it.isNotBlank() }
        set(v) = p.edit().putString("history", v.take(12).joinToString("\n")).apply()
}

// ---------- Guardar canciones en JSON (playlists) ----------

fun Track.toJson(): JSONObject = JSONObject()
    .put("s", source.name).put("r", ref).put("t", title).put("a", artist)
    .put("img", artwork ?: "").put("d", durationMs).put("id", apiId ?: "").put("dl", downloadable)

fun trackFromJson(j: JSONObject): Track? = runCatching {
    Track(
        Source.valueOf(j.getString("s")), j.getString("r"), j.optString("t"), j.optString("a"),
        j.optString("img").ifBlank { null }, j.optLong("d"), j.optString("id").ifBlank { null }, j.optBoolean("dl"),
    )
}.getOrNull()

/** "Bardero$, C.R.O & Homer El Mero Mero" → ["Bardero$", "C.R.O", "Homer El Mero Mero"] */
fun splitArtists(artist: String): List<String> =
    // Solo comas, "&" y "feat."; no se corta en "x" ni "y" porque hay nombres como "Jesse y Joy"
    artist.split(Regex("\\s*(,|&|\\bfeat\\.?|\\bft\\.|\\bfeaturing)\\s*", RegexOption.IGNORE_CASE))
        .map { it.trim() }.filter { it.isNotBlank() }.distinct()
