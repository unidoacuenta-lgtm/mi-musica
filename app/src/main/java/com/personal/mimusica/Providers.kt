package com.personal.mimusica

/**
 * Interfaz común de cada plataforma (Spotify, YouTube, SoundCloud, Descargas).
 * El reproductor solo habla con esta interfaz; cada plataforma es un módulo independiente:
 * - Spotify: Web API + reproductor oficial (Web Playback SDK dentro de la app / App Remote / Spotify Connect)
 * - YouTube: YouTube IFrame Player API en un WebView controlado
 * - SoundCloud: Widget API oficial (iframe) por URL pública, sin claves
 * - Descargas: archivos del teléfono con MediaPlayer
 */
interface MusicProvider {
    val source: Source

    /** null si puede buscar; si no, el motivo (p. ej. "falta la clave"). */
    val searchUnavailableReason: String?

    suspend fun search(query: String): List<Track>

    /** ¿Este enlace es de esta plataforma? (host ya sin www./m.) */
    fun handlesLink(host: String): Boolean

    /** Canción a partir de un enlace compartido/pegado. */
    suspend fun getMetadata(url: String): Track?

    fun play(track: Track)
    fun pause()
    fun resume()
    fun seek(ms: Long)
    /** Deja de sonar (al cambiar a otra plataforma). */
    fun stop()
}
