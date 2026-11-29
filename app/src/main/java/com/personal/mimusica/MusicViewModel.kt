package com.personal.mimusica

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.spotify.protocol.types.PlayerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode { OFF, ALL, ONE }

/** Una fila del autocompletado de la barra de búsqueda. */
data class Suggestion(val kind: Kind, val text: String, val subtitle: String? = null, val image: String? = null, val track: Track? = null) {
    enum class Kind { HISTORY, ARTIST, TRACK, QUERY }
}

class MusicViewModel(app: Application) : AndroidViewModel(app), SoundCloudPlayer.Listener, YouTubeWebPlayer.Listener,
    SpotifyWebPlayer.Listener {

    val prefs = Prefs(app)
    val spotify = SpotifyService(app, prefs)
    val spotifyRemote = SpotifyRemote(app, prefs)
    val youtube = YouTubeService(prefs)
    val soundcloud = SoundCloudService(prefs)
    val library = Library(app)
    val playlists = PlaylistStore(app)
    val updater = Updater(app, prefs)
    val fx = AudioFx(app, prefs)
    val playLog = PlayLog(app)
    private val recommender = Recommender(playLog, spotify, youtube, soundcloud)
    private val lyricsService = LyricsService()

    // ---------- Actualizaciones ----------
    var update by mutableStateOf<UpdateInfo?>(null)
    var updateProgress by mutableStateOf<Float?>(null)
    var checkingUpdate by mutableStateOf(false)

    /** ref de SoundCloud → progreso de descarga (0..1) */
    val downloading = mutableStateMapOf<String, Float>()

    // ---------- Recomendados ----------
    val recs = mutableStateListOf<RecSection>()
    var recsLoading by mutableStateOf(false)
    var spotifyNeedsRelogin by mutableStateOf(false)
    private var recsJob: Job? = null

    // ---------- Búsqueda ----------
    var query by mutableStateOf("")
    var filter by mutableStateOf<Source?>(null)
    var searching by mutableStateOf(false)
    var searchedOnce by mutableStateOf(false)
    val results = mutableStateMapOf<Source, List<Track>>()
    val errors = mutableStateMapOf<Source, String>()
    var history by mutableStateOf(prefs.history)
    private var searchJob: Job? = null

    // ---------- Autocompletado ----------
    val suggestions = mutableStateListOf<Suggestion>()
    /** Lo último que se buscó (para no mostrar sugerencias de algo ya buscado). */
    var lastSearched by mutableStateOf("")
    /** Si escribiste algo con una falta, la búsqueda corregida que también se hizo */
    var correctedQuery by mutableStateOf<String?>(null)
        private set
    private var suggestJob: Job? = null

    // ---------- Reproductor ----------
    val queue = mutableStateListOf<Track>()
    var index by mutableIntStateOf(-1)
    val current: Track? get() = queue.getOrNull(index)
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var spotifyLoggedIn by mutableStateOf(spotify.isLoggedIn)
    var spotifyRemoteOk by mutableStateOf(false)
    var settingsVersion by mutableIntStateOf(0)

    var shuffle by mutableStateOf(prefs.shuffle)
        private set
    var repeat by mutableStateOf(runCatching { RepeatMode.valueOf(prefs.repeat) }.getOrDefault(RepeatMode.OFF))
        private set
    private var unshuffled: List<Track>? = null
    private var errorStreak = 0

    // ---------- Autoplay (seguir con canciones parecidas al terminar la cola) ----------
    var autoplay by mutableStateOf(prefs.autoplay)
        private set
    /** Canciones que añadió el autoplay (para marcarlas en la cola). */
    val autoplayRefs = mutableStateListOf<String>()
    private var autoplayJob: Job? = null

    // ---------- YouTube: canción o video ----------
    /** Dónde debe verse el video en pantalla (null = escondido, sigue sonando). */
    val videoSlot = VideoSlot()
    var ytVideoMode by mutableStateOf(prefs.ytVideo)
        private set
    fun setYtVideo(on: Boolean) { ytVideoMode = on; prefs.ytVideo = on }

    // ---------- Letras ----------
    var showLyrics by mutableStateOf(prefs.showLyrics)

        private set
    var lyrics by mutableStateOf<Lyrics?>(null)
        private set
    var lyricsLoading by mutableStateOf(false)
        private set

    // ---------- Perfil de artista ----------
    data class ArtistPage(
        val name: String,
        val info: SpotifyService.ArtistInfo? = null,
        val top: List<Track> = emptyList(),
        val youtube: List<Track> = emptyList(),
        val loading: Boolean = true,
    )
    var artistPage by mutableStateOf<ArtistPage?>(null)
    private val artistInfoCache = HashMap<String, SpotifyService.ArtistInfo?>()
    /** Foto del artista para la ventanita de colaboraciones (se recuerda para no volver a preguntar). */
    suspend fun artistInfo(name: String): SpotifyService.ArtistInfo? {
        val k = name.lowercase()
        if (artistInfoCache.containsKey(k)) return artistInfoCache[k]
        if (!(spotify.isConfigured && spotify.isLoggedIn)) return null
        return runCatching { spotify.findArtist(name) }.getOrNull().also { artistInfoCache[k] = it }
    }

    /** Abre el perfil: foto, géneros y seguidores (Spotify), sus canciones más populares y videos de YouTube. */
    fun openArtist(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        artistPage = ArtistPage(clean)
        viewModelScope.launch {
            val sp = spotify.isConfigured && spotify.isLoggedIn
            val info = if (sp) runCatching { spotify.findArtist(clean) }.getOrNull() else null
            artistPage = artistPage?.takeIf { it.name == clean }?.copy(info = info) ?: return@launch
            val top = async { if (sp && info != null) spotify.artistTopTracks(info) else emptyList() }
            val yt = async { if (youtube.isConfigured) runCatching { youtube.search(info?.name ?: clean) }.getOrDefault(emptyList()) else emptyList() }
            val t = runCatching { top.await() }.getOrDefault(emptyList())
            val y = yt.await()
            artistPage = artistPage?.takeIf { it.name == clean }?.copy(top = t, youtube = y, loading = false)
        }
    }

    // ---------- Avatares animados (cuando no hay letra) ----------
    var avatarChoice by mutableStateOf(prefs.avatarChoice)
    var avatarAlways by mutableStateOf(prefs.avatarAlways)
    var avatarSheetOpen by mutableStateOf(false)
    /** Géneros del artista que suena (de Spotify) o una pista por el título. */
    var currentGenre by mutableStateOf<String?>(null)
    private val genreCache = HashMap<String, String?>()
    fun setAvatar(id: String) { avatarChoice = id; prefs.avatarChoice = id }

    /** Progreso al quitar el fondo de tu GIF (null = nada en proceso). */
    var avatarImport by mutableStateOf<Float?>(null)
    fun importAvatarGif(uri: Uri) = processAvatar { p -> CustomAvatar.import(getApplication(), uri, removeBg = true, onProgress = p) }
    fun reprocessAvatar(removeBg: Boolean) = processAvatar { p -> CustomAvatar.process(getApplication(), removeBg, onProgress = p) }
    private fun processAvatar(work: suspend ((Float) -> Unit) -> String) {
        if (avatarImport != null) return
        avatarImport = 0f
        viewModelScope.launch {
            runCatching { work { p -> viewModelScope.launch { if (avatarImport != null) avatarImport = p } } }
                .onSuccess { method ->
                    setAvatar(Avatars.CUSTOM.id)
                    message = when (method) {
                        "liso" -> "Listo: le quité el fondo a tu GIF ✔"
                        "ia" -> "Listo: le quité el fondo con IA ✔"
                        "sin-ia" -> "No pude quitar el fondo en este teléfono; se usa con su fondo"
                        else -> "Listo: tu GIF con su fondo original"
                    }
                }
                .onFailure { message = it.message ?: "No pude usar ese GIF" }
            avatarImport = null
        }
    }
    fun setAvatarAlwaysOn(on: Boolean) { avatarAlways = on; prefs.avatarAlways = on }
    val avatarAuto: AvatarStyle get() = getAvatarByGenre(currentGenre)
    val activeAvatar: AvatarStyle get() = if (avatarChoice == Avatars.AUTO) avatarAuto else Avatars.byId(avatarChoice) ?: avatarAuto
    val avatarLabel: String get() = if (avatarChoice == Avatars.AUTO) "Auto" else activeAvatar.name
    /** ¿La tarjeta de la letra muestra el avatar? (sin letra sincronizada, o modo avatar) */
    val avatarShown: Boolean get() = !lyricsLoading && (avatarAlways || lyrics?.synced.isNullOrEmpty())

    private var lyricsFor: String? = null

    // ---------- Tu biblioteca de Spotify y YouTube (me gusta y playlists) ----------
    val ytAuth = YouTubeAuth(app, prefs)
    var ytLinked by mutableStateOf(prefs.ytLinked)
        private set
    /** Ventana de Google que la Activity debe abrir para conectar YouTube. */
    var ytAuthIntent by mutableStateOf<PendingIntent?>(null)
        private set
    val remotePlaylists = mutableStateListOf<RemotePlaylist>()
    var libraryLoading by mutableStateOf(false)
        private set
    var libraryNeedsSpotifyRelogin by mutableStateOf(false)
        private set
    var ytNeedsConnect by mutableStateOf(false)
        private set
    private var libraryLoadedAt = 0L
    private val remoteCache = mutableMapOf<String, List<Track>>()
    var openRemote by mutableStateOf<RemotePlaylist?>(null)
        private set
    val remoteTracks = mutableStateListOf<Track>()
    var remoteTracksLoading by mutableStateOf(false)
        private set

    // ---------- Playlists ----------
    /** Canción para la que se abrió "Añadir a playlist" (null = cerrado). */
    var addToPlaylistTrack by mutableStateOf<Track?>(null)

    /** Buscador de SoundCloud dentro de la app (null = cerrado; texto = búsqueda). */
    var scBrowse by mutableStateOf<String?>(null)
    fun openSoundCloud(q: String?) { scBrowse = q?.trim().orEmpty() }

    // Reproductores incrustados (los crea la Activity)
    var scPlayer: SoundCloudPlayer? = null
    /** Reproductor oficial de Spotify dentro de la app (lo crea la Activity). */
    var spWeb: SpotifyWebPlayer? = null
    private var spWebDevice: String? = null
    private var spotifyViaWeb = false
    /** "off" | "loading" | "ready" | "failed" */
    /** Android ahorra batería con Mi Música (puede cortar la música en segundo plano) */
    var batteryLimited by mutableStateOf(false)
    /** La app está en pantalla (si no, se consulta menos seguido para ahorrar batería) */
    @Volatile var appVisible = true
    var batteryRestricted by mutableStateOf(false)
    var spWebState by mutableStateOf("off")
        private set
    var spWebError by mutableStateOf<String?>(null)
        private set
    /** true si Spotify suena por la app de Spotify (para no duplicar controles en la notificación) */
    val spotifyExternal: Boolean get() = current?.source == Source.SPOTIFY && !spotifyViaWeb
    var ytPlayer: YouTubeWebPlayer? = null
    private var ytWatchdog: Job? = null
    private var spotifyPoll: Job? = null
    private var spotifyTicker: Job? = null
    private var spotifyViaRemote = false
    private var spBase = 0L
    private var spStamp = 0L
    /** true cuando Spotify ya confirmó que suena NUESTRA canción (evita confundir el estado anterior). */
    private var spConfirmed = false
    private var localPlayer: MediaPlayer? = null
    private var localPoll: Job? = null

    // ---------- Convivir con TikTok, videos y llamadas ----------
    // Los reproductores web (YouTube, SoundCloud, Spotify dentro de la app) ya piden el audio a Android por su cuenta
    // y se pausan solos cuando otra app suena. Mi Música solo pide el audio para los archivos descargados.
    // Si algo nos pausó sin que tú tocaras pausa, seguimos solos cuando las demás apps dejan de sonar.
    private val audioManager by lazy { getApplication<Application>().getSystemService(android.media.AudioManager::class.java) }
    private var lastTrackStart = 0L
    private var focusResumeJob: Job? = null
    private val localFocusListener = android.media.AudioManager.OnAudioFocusChangeListener { change ->
        viewModelScope.launch {
            if (current?.source != Source.LOCAL) return@launch
            when (change) {
                android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, android.media.AudioManager.AUDIOFOCUS_LOSS ->
                    if (isPlaying) { localPlayer?.pause(); isPlaying = false } // lo detecta la vigilancia de abajo
                android.media.AudioManager.AUDIOFOCUS_GAIN -> {}
                else -> {}
            }
        }
    }
    private val localFocusRequest by lazy {
        android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(localFocusListener)
            .build()
    }
    /** Nos pausaron desde fuera (otra app, llamada): cuando nada más suene, seguimos (hasta 30 min después). */
    private fun waitOthersThenResume(ref: String) {
        focusResumeJob?.cancel()
        focusResumeJob = viewModelScope.launch {
            var quiet = 0
            delay(1500)
            repeat(30 * 60 / 2) {
                if (isPlaying || userPaused || current?.ref != ref) return@launch
                quiet = if (audioManager.isMusicActive) 0 else quiet + 1
                if (quiet >= 2) {
                    val p = providers.getValue(current!!.source)
                    wakePlayers(); p.resume()
                    return@launch
                }
                delay(2000)
            }
        }
    }

    init {
        viewModelScope.launch {
            snapshotFlow { isPlaying }.collect { playing ->
                val t = current
                if (playing) {
                    focusResumeJob?.cancel()
                    if (t?.source == Source.LOCAL) runCatching { audioManager.requestAudioFocus(localFocusRequest) }
                } else if (t != null && !userPaused && !busy &&
                    SystemClock.elapsedRealtime() - lastTrackStart > 5000 &&
                    !(durationMs > 0 && positionMs >= durationMs - 3000) &&
                    !(t.source == Source.SPOTIFY && spotifyExternal)) {
                    // Se pausó sin que tú lo pidieras (TikTok, llamada, video…)
                    waitOthersThenResume(t.ref)
                }
            }
        }
        Look.load(prefs)
        viewModelScope.launch { runCatching { CustomAvatar.load(getApplication()) } }
        checkForUpdates(manual = false)
        loadRecs(force = false)
        spotifyRemote.onState = { st -> viewModelScope.launch { onSpotifyState(st) } }
        // Notificación / pantalla de bloqueo al día
        viewModelScope.launch {
            snapshotFlow { Triple(current, isPlaying, durationMs > 0) }.collect {
                PlaybackService.sync(getApplication(), this@MusicViewModel)
            }
        }
        // Género de la canción (para el avatar automático): solo cuando la tarjeta de la letra está abierta
        viewModelScope.launch {
            snapshotFlow { current?.ref to showLyrics }.collect { (_, show) -> resolveGenre(fetch = show) }
        }
        // Letra de la canción actual
        viewModelScope.launch {
            snapshotFlow { current?.ref to showLyrics }.collect { (_, show) -> if (show) loadLyrics() }
        }
    }

    // ================= Búsqueda =================

    /** Sube cada vez que se busca (la interfaz abre la pestaña Buscar). */
    var searchTick by mutableIntStateOf(0)
    fun recentTracks(n: Int): List<Track> = playLog.recent(n)

    fun search(q: String = query) {
        val text = q.trim()
        if (text.isEmpty()) return
        searchTick++
        query = text
        lastSearched = text
        suggestJob?.cancel(); suggestions.clear()
        if (handleLink(text)) return
        history = (listOf(text) + history.filterNot { it.equals(text, true) }).take(12).also { prefs.history = it }
        searchJob?.cancel()
        results.clear(); errors.clear()
        searching = true; searchedOnce = true; filter = null
        library.search(text).takeIf { it.isNotEmpty() }?.let { results[Source.LOCAL] = it }
        correctedQuery = null
        searchJob = viewModelScope.launch {
            // Corrector: las predicciones de Google/YouTube arreglan faltas de ortografía ("bad bnny" → "bad bunny")
            val fixJob = async { runCatching { spellFix(text) }.getOrNull() }
            // Cada plataforma busca por su cuenta; las que no están listas (sin clave/sesión) no muestran aviso
            val ready = providers.values.filter { it.source != Source.LOCAL && it.searchUnavailableReason == null }
            val jobs = ready.map { p ->
                async {
                    runCatching { p.search(text) }
                        .onSuccess { results[p.source] = it }
                        .onFailure { errors[p.source] = it.message ?: "Error" }
                }
            }
            jobs.forEach { it.await() }
            // Si había una falta, buscamos también lo corregido y lo mezclamos (YouTube ya tolera faltas; así no gastamos su cuota)
            val fixed = fixJob.await()
            if (fixed != null) {
                correctedQuery = fixed
                library.search(fixed).takeIf { it.isNotEmpty() }?.let { l -> results[Source.LOCAL] = (results[Source.LOCAL].orEmpty() + l).distinctBy { it.ref } }
                ready.filter { it.source != Source.YOUTUBE }.map { p ->
                    async {
                        runCatching { p.search(fixed) }.onSuccess { extra ->
                            val orig = results[p.source].orEmpty()
                            // Intercalado: lo corregido primero (lo más probable que buscabas) y luego lo original
                            val mixed = mutableListOf<Track>()
                            for (i in 0 until maxOf(orig.size, extra.size)) { extra.getOrNull(i)?.let(mixed::add); orig.getOrNull(i)?.let(mixed::add) }
                            results[p.source] = mixed.distinctBy { it.ref }
                            errors.remove(p.source)
                        }
                    }
                }.forEach { it.await() }
            }
            searching = false
        }
    }

    private fun resolveGenre(fetch: Boolean) {
        val t = current ?: run { currentGenre = null; return }
        val artist = PlayLog.primaryArtist(t).lowercase()
        val guess = guessGenreFromText("${t.title} ${t.artist}")
        currentGenre = genreCache[artist] ?: guess
        if (!fetch || artist.isBlank() || genreCache.containsKey(artist) || !(spotify.isConfigured && spotify.isLoggedIn)) return
        viewModelScope.launch {
            val g = runCatching { spotify.findArtist(PlayLog.primaryArtist(t))?.genres?.joinToString(", ") }.getOrNull()?.ifBlank { null }
            genreCache[artist] = g
            if (current?.ref == t.ref && g != null) currentGenre = g
        }
    }

    /** Devuelve la búsqueda corregida si la escrita tiene una falta (o null si está bien escrita). */
    private suspend fun spellFix(q: String): String? {
        fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        val nq = norm(q)
        if (nq.length < 3) return null
        val preds = Suggest.fetch(q)
        if (preds.any { norm(it).startsWith(nq) }) return null // ya estaba bien escrito
        if (preds.isEmpty()) {
            // Ni Google la reconoce: probamos quitando una palabra (la mal escrita) para encontrar al menos al artista
            val words = nq.split(" ")
            if (words.size !in 2..5) return null
            return coroutineScope {
                words.indices.map { i ->
                    async {
                        val rest = words.filterIndexed { j, _ -> j != i }.joinToString(" ")
                        rest.takeIf { it.length >= 3 && runCatching { Suggest.fetch(it) }.getOrDefault(emptyList()).any { p -> norm(p).startsWith(it) } }
                    }
                }.firstNotNullOfOrNull { it.await() }
            }
        }
        val top = preds.first().trim()
        val n = nq.split(" ").size
        val cand = top.split(Regex("\\s+")).take(n).joinToString(" ")
        return cand.takeIf { norm(it) != nq && it.isNotBlank() }
    }

    /**
     * Mientras escribes: historial al instante y, tras una pausa corta, artistas/canciones de Spotify
     * y predicciones de texto de YouTube (cada grupo aparece en cuanto llega).
     */
    fun onQueryChange(text: String) {
        query = text
        suggestJob?.cancel()
        val q = text.trim()
        if (q.isEmpty() || q.contains("://")) { suggestions.clear(); return }
        val hist = history.filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }.take(2)
            .map { Suggestion(Suggestion.Kind.HISTORY, it) }
        var spot = emptyList<Suggestion>()
        var preds = emptyList<Suggestion>()
        fun publish() {
            val seen = mutableSetOf<String>()
            val all = (hist + spot + preds).filter { seen.add(it.kind.name.take(1) + it.text.lowercase()) }
            // una predicción igual a un historial/artista sobra
            val names = (hist + spot.filter { it.kind == Suggestion.Kind.ARTIST }).map { it.text.lowercase() }.toSet()
            suggestions.clear()
            suggestions.addAll(all.filter { it.kind != Suggestion.Kind.QUERY || (it.text.lowercase() !in names && !it.text.equals(q, true)) }.take(10))
        }
        publish()
        suggestJob = viewModelScope.launch {
            delay(250)
            val sp = async {
                if (!spotify.isConfigured || !spotify.isLoggedIn) return@async emptyList<Suggestion>()
                runCatching { spotify.quick(q) }.getOrNull()?.let { (artists, tracks) ->
                    artists.map { Suggestion(Suggestion.Kind.ARTIST, it.name, "Artista", it.image) } +
                        tracks.map { Suggestion(Suggestion.Kind.TRACK, it.title, it.artist, it.artwork, it) }
                }.orEmpty()
            }
            val yt = async {
                runCatching { Suggest.fetch(q) }.getOrDefault(emptyList()).take(6).map { Suggestion(Suggestion.Kind.QUERY, it) }
            }
            preds = yt.await(); if (query.trim() == q) publish()
            spot = sp.await(); if (query.trim() == q) publish()
        }
    }

    fun clearHistory() { history = emptyList(); prefs.history = emptyList() }

    /** Si el texto es un enlace de Spotify/YouTube/SoundCloud, lo reproduce directamente. */
    fun handleLink(raw: String): Boolean {
        val link = Regex("https?://\\S+").find(raw)?.value ?: return false
        val uri = Uri.parse(link)
        val host = uri.host.orEmpty().removePrefix("www.").removePrefix("m.")
        viewModelScope.launch {
            runCatching {
                val p = providers.values.firstOrNull { it.handlesLink(host) }
                    ?: throw ApiException("Ese enlace no es de Spotify, YouTube ni SoundCloud")
                p.getMetadata(link)
            }.onSuccess { t -> if (t != null) playNow(t) }
                .onFailure { message = it.message }
        }
        return true
    }

    /** Lista mezclada de las 3 apps para la vista "Todo" (se recalcula solo si cambian los resultados). */
    val merged: List<SongGroup> by derivedStateOf { Merge.interleave(results.toMap()) }

    // ================= Cola, aleatorio y repetir =================

    fun playNow(track: Track) {
        val t = library.localFor(track.ref) ?: track
        val at = if (index < 0) 0 else index + 1
        queue.add(at, t)
        unshuffled = unshuffled?.let { it + t }
        playIndex(at)
    }

    /** Desde "Para ti": suena esa canción y después música con la misma vibra (no el resto de la fila). */
    fun playVibe(track: Track) {
        stopAll()
        val t = library.localFor(track.ref) ?: track
        queue.clear(); autoplayRefs.clear(); autoplayJob?.cancel(); unshuffled = null
        queue.add(t); index = -1
        playIndex(0)
        fetchAutoplay(force = true)
    }

    fun addToQueue(t: Track) {
        queue.add(t)
        unshuffled = unshuffled?.let { it + t }
        message = "Añadida a la cola: ${t.title}"
        if (index < 0) playIndex(queue.lastIndex)
    }

    /** Reproduce una lista completa (playlist, descargas, recomendados). */
    fun playAll(list: List<Track>, start: Int = 0, shuffled: Boolean? = null) {
        if (list.isEmpty()) return
        stopAll()
        if (shuffled != null && shuffled != shuffle) { shuffle = shuffled; prefs.shuffle = shuffled }
        val items = list.map { library.localFor(it.ref) ?: it }
        queue.clear(); autoplayRefs.clear(); autoplayJob?.cancel()
        if (shuffle) {
            unshuffled = items
            val first = if (shuffled == true) items.random() else items[start.coerceIn(items.indices)]
            queue.add(first)
            queue.addAll((items - first).shuffled())
            index = -1
            playIndex(0)
        } else {
            unshuffled = null
            queue.addAll(items); index = -1
            playIndex(start.coerceIn(items.indices))
        }
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        prefs.shuffle = shuffle
        if (shuffle) {
            unshuffled = queue.toList()
            if (index >= 0) {
                val rest = queue.drop(index + 1).shuffled()
                while (queue.size > index + 1) queue.removeAt(queue.lastIndex)
                queue.addAll(rest)
            } else {
                val all = queue.shuffled(); queue.clear(); queue.addAll(all)
            }
            message = "Aleatorio activado"
        } else {
            val orig = unshuffled
            if (orig != null) {
                val cur = current
                val now = queue.toList()
                val ordered = orig.filter { it in now } + now.filter { it !in orig }
                queue.clear(); queue.addAll(ordered)
                index = cur?.let { c -> ordered.indexOf(c) } ?: -1
            }
            unshuffled = null
            message = "Aleatorio desactivado"
        }
    }

    fun cycleRepeat() {
        repeat = when (repeat) { RepeatMode.OFF -> RepeatMode.ALL; RepeatMode.ALL -> RepeatMode.ONE; RepeatMode.ONE -> RepeatMode.OFF }
        prefs.repeat = repeat.name
        message = when (repeat) {
            RepeatMode.OFF -> "Repetir desactivado"
            RepeatMode.ALL -> "Repetir toda la cola"
            RepeatMode.ONE -> "Repetir esta canción"
        }
    }

    fun removeFromQueue(i: Int) {
        if (i !in queue.indices) return
        val t = queue[i]
        unshuffled = unshuffled?.let { it - t }
        if (i == index) {
            stopAll()
            queue.removeAt(i)
            if (queue.isEmpty()) { index = -1; isPlaying = false } else playIndex(i.coerceAtMost(queue.lastIndex))
        } else {
            queue.removeAt(i)
            if (i < index) index--
        }
    }

    fun clearQueue() {
        stopAll()
        queue.clear(); index = -1; isPlaying = false; positionMs = 0; durationMs = 0; unshuffled = null
        autoplayRefs.clear(); autoplayJob?.cancel()
    }

    /** Botón siguiente (o cuando hay que saltar una canción). */
    fun next() {
        when {
            index + 1 < queue.size -> playIndex(index + 1)
            repeat != RepeatMode.OFF && queue.isNotEmpty() -> {
                if (shuffle) { val all = queue.shuffled(); queue.clear(); queue.addAll(all) }
                playIndex(0)
            }
            (autoplay || autoplayJob?.isActive == true) && current != null -> viewModelScope.launch {
                busy = true
                fetchAutoplay()?.join()
                busy = false
                if (index + 1 < queue.size) playIndex(index + 1)
                else { isPlaying = false; message = "No encontré más canciones para seguir" }
            }
            else -> isPlaying = false
        }
    }

    fun toggleAutoplay() {
        autoplay = !autoplay
        prefs.autoplay = autoplay
        message = if (autoplay) "Autoplay activado: al terminar la cola seguirá con canciones parecidas" else "Autoplay desactivado"
        if (autoplay) prefetchAutoplay()
    }

    /** Cuando suena la última canción de la cola, buscamos de antemano con qué seguir. */
    private fun prefetchAutoplay() {
        if (!autoplay || repeat != RepeatMode.OFF) return
        if (index < 0 || index < queue.size - 1) return
        fetchAutoplay()
    }

    private fun fetchAutoplay(force: Boolean = false): Job? {
        autoplayJob?.takeIf { it.isActive }?.let { return it }
        val seed = current ?: return null
        autoplayJob = viewModelScope.launch {
            val exclude = queue.map { Merge.key(it) }.toSet() + playLog.recentKeys(60)
            var list = runCatching { recommender.autoplayFor(seed, exclude) }.getOrDefault(emptyList())
            if (list.isEmpty()) { delay(2500); list = runCatching { recommender.autoplayFor(seed, exclude) }.getOrDefault(emptyList()) }
            // Respaldo: canciones de "Para ti" que no hayan sonado
            if (list.isEmpty()) list = recs.filter { it.id != "recent" }.flatMap { it.tracks }
                .filter { Merge.key(it) !in exclude }.distinctBy { Merge.key(it) }.shuffled().take(10)
            if (list.isNotEmpty() && (autoplay || force)) {
                queue.addAll(list)
                autoplayRefs.addAll(list.map { it.ref })
                unshuffled = unshuffled?.let { it + list }
            }
        }
        return autoplayJob
    }

    /** La canción terminó sola. */
    private fun onTrackEnded() {
        if (repeat == RepeatMode.ONE) playIndex(index) else next()
    }

    /** Una canción falló: se salta, pero sin quedarse en un ciclo infinito si todas fallan. */
    private fun skipAfterError() {
        errorStreak++
        if (errorStreak >= queue.size.coerceAtLeast(1)) { isPlaying = false; errorStreak = 0; return }
        if (index + 1 < queue.size || repeat == RepeatMode.ALL) next() else isPlaying = false
    }

    /** Deslizar a la derecha: la canción anterior de la cola (no regresar al inicio de la actual). */
    fun previousTrack() { if (index > 0) playIndex(index - 1) else seek(0) }

    fun previous() {
        if (positionMs > 3000 || index <= 0) seek(0) else playIndex(index - 1)
    }

    // ================= Reproducción =================

    /** Vigila que la canción avance a la siguiente aunque el reproductor no avise que terminó. */
    private var endWatch: Job? = null
    private var userPaused = false
    private fun watchEnd(ref: String) {
        endWatch?.cancel()
        endWatch = viewModelScope.launch {
            var atEndFor = 0
            while (isActive && current?.ref == ref) {
                delay(2000)
                if (userPaused || busy) { atEndFor = 0; continue }
                val d = durationMs
                if (d > 0 && positionMs >= d - 1500) atEndFor++ else atEndFor = 0
                if (atEndFor >= 3) { onTrackEnded(); break }
            }
        }
    }

    /** Despierta los reproductores web (se duermen en pausa con la app cerrada para ahorrar batería). */
    private fun wakePlayers() { runCatching { ytPlayer?.webView?.resumeTimers() } }

    fun playIndex(i: Int) {
        val t = queue.getOrNull(i) ?: return
        val prev = current
        wakePlayers()
        lastTrackStart = SystemClock.elapsedRealtime()
        userPaused = false
        watchEnd(t.ref)
        index = i
        positionMs = 0; durationMs = t.durationMs; isPlaying = false
        playLog.add(t)
        prefetchAutoplay()
        if (prev != null && prev.source != t.source) stopSource(prev.source)
        spotifyPoll?.cancel(); spotifyTicker?.cancel()
        providers.getValue(t.source).play(t)
    }

    fun togglePlay() {
        val t = current ?: return
        val p = providers.getValue(t.source)
        wakePlayers()
        if (isPlaying) { userPaused = true; p.pause() } else { userPaused = false; p.resume() }
        focusResumeJob?.cancel()
    }

    fun seek(ms: Long) {
        val t = current ?: return
        positionMs = ms
        providers.getValue(t.source).seek(ms)
    }

    private fun stopSource(s: Source) = providers.getValue(s).stop()

    private fun stopAll() { current?.let { stopSource(it.source) } }

    // ======================= PROVEEDORES (uno por plataforma) =======================

    /** Spotify: Web API para buscar; suena con el reproductor oficial (dentro de la app / App Remote / Connect). */
    private inner class SpotifyProvider : MusicProvider {
        override val source = Source.SPOTIFY
        override val searchUnavailableReason get() = when {
            !spotify.isConfigured -> "Agrega tu Client ID de Spotify en Ajustes"
            !spotify.isLoggedIn -> "Inicia sesión en Spotify en Ajustes"
            else -> null
        }
        override suspend fun search(query: String) = spotify.search(query)
        override fun handlesLink(host: String) = host == "open.spotify.com"
        override suspend fun getMetadata(url: String): Track? {
            val id = Regex("track/([A-Za-z0-9]+)").find(Uri.parse(url).path.orEmpty())?.groupValues?.get(1)
                ?: throw ApiException("Solo se pueden abrir canciones de Spotify (no álbumes ni playlists)")
            return spotify.track(id)
        }
        override fun play(track: Track) { playSpotify(track) }
        override fun pause() = control(false)
        override fun resume() = control(true)
        private fun control(play: Boolean) {
            viewModelScope.launch {
                runCatching {
                    if (spotifyViaWeb) { if (play) spWeb?.resume() else spWeb?.pause() }
                    else if (spotifyViaRemote) { if (play) spotifyRemote.resume() else spotifyRemote.pause() }
                    else { if (play) spotify.resume() else spotify.pause() }
                }.onSuccess {
                    isPlaying = play
                    if (!spotifyViaRemote && !spotifyViaWeb && play) startSpotifyPoll()
                }.onFailure { message = if (spotifyViaRemote) spotifyRemote.explain(it) else it.message }
            }
        }
        override fun seek(ms: Long) {
            viewModelScope.launch {
                runCatching { if (spotifyViaWeb) spWeb?.seek(ms) else if (spotifyViaRemote) spotifyRemote.seek(ms) else spotify.seek(ms) }
                spBase = ms; spStamp = SystemClock.elapsedRealtime()
            }
        }
        override fun stop() {
            spotifyPoll?.cancel(); spotifyTicker?.cancel()
            if (spotifyViaWeb) spWeb?.pause()
            else viewModelScope.launch { runCatching { if (spotifyViaRemote) spotifyRemote.pause() else spotify.pause() } }
        }
    }

    /** YouTube: Data API para buscar; suena con el reproductor oficial IFrame (WebView). */
    private inner class YouTubeProvider : MusicProvider {
        override val source = Source.YOUTUBE
        override val searchUnavailableReason get() = if (!youtube.isConfigured) "Agrega tu clave de YouTube en Ajustes" else null
        override suspend fun search(query: String) = youtube.search(query)
        override fun handlesLink(host: String) = host == "youtu.be" || host.endsWith("youtube.com")
        override suspend fun getMetadata(url: String): Track {
            val uri = Uri.parse(url)
            val id = if (uri.host.orEmpty().endsWith("youtu.be")) uri.lastPathSegment
                else uri.getQueryParameter("v") ?: Regex("/(shorts|embed|live)/([\\w-]{6,})").find(uri.path.orEmpty())?.groupValues?.get(2)
            return youtube.fromId(id ?: throw ApiException("No encontré el video en ese enlace"))
        }
        override fun play(track: Track) {
            ytPlayer?.load(track.ref)
            ytWatchdog?.cancel()
            ytWatchdog = viewModelScope.launch {
                delay(15_000)
                if (current?.ref == track.ref && !isPlaying && positionMs == 0L) {
                    val yp = ytPlayer
                    message = when {
                        yp == null -> "El reproductor de YouTube no está disponible"
                        !yp.ready -> "El reproductor de YouTube no cargó" +
                            (yp.lastConsoleError?.let { " ($it)" } ?: ". Revisa tu conexión") + ". Reintentando…"
                        else -> "YouTube no empezó a reproducir. Toca ▶ o prueba otro resultado"
                    }
                    if (yp != null && !yp.ready) { yp.reload(); yp.load(track.ref) }
                }
            }
        }
        override fun pause() { ytPlayer?.pause() }
        override fun resume() { ytPlayer?.play() }
        override fun seek(ms: Long) { ytPlayer?.seek(ms) }
        override fun stop() { ytWatchdog?.cancel(); ytPlayer?.pause() }
    }

    /** SoundCloud: reproductor oficial (Widget API) por URL pública, sin claves. Se busca dentro de SoundCloud. */
    private inner class SoundCloudProvider : MusicProvider {
        override val source = Source.SOUNDCLOUD
        override val searchUnavailableReason get() = if (!soundcloud.isConfigured) "Busca dentro de SoundCloud desde los resultados" else null
        override suspend fun search(query: String) = soundcloud.search(query)
        override fun handlesLink(host: String) = host.endsWith("soundcloud.com") || host == "on.soundcloud.com"
        override suspend fun getMetadata(url: String) = soundcloud.fromUrl(url)
        override fun play(track: Track) { scPlayer?.load(track.ref) }
        override fun pause() { scPlayer?.pause() }
        override fun resume() { scPlayer?.resume() }
        override fun seek(ms: Long) { scPlayer?.seek(ms) }
        override fun stop() { scPlayer?.stop() }
    }

    /** Descargas: archivos del teléfono con MediaPlayer (con ecualizador). */
    private inner class LocalProvider : MusicProvider {
        override val source = Source.LOCAL
        override val searchUnavailableReason: String? get() = null
        override suspend fun search(query: String) = library.search(query)
        override fun handlesLink(host: String) = false
        override suspend fun getMetadata(url: String): Track? = null
        override fun play(track: Track) = playLocal(track)
        override fun pause() { localPlayer?.pause(); isPlaying = false }
        override fun resume() { localPlayer?.start(); isPlaying = true }
        override fun seek(ms: Long) { localPlayer?.seekTo(ms.toInt()) }
        override fun stop() { localPoll?.cancel(); localPlayer?.release(); localPlayer = null }
    }

    val providers: Map<Source, MusicProvider> by lazy {
        listOf(LocalProvider(), SpotifyProvider(), SoundCloudProvider(), YouTubeProvider()).associateBy { it.source }
    }

    // ---------- Spotify ----------

    /**
     * 1º el SDK oficial (abre Spotify en segundo plano aunque esté cerrado, suena en este teléfono).
     * 2º si no se puede, el método anterior por internet (Spotify Connect).
     */
    private fun playSpotify(t: Track) = viewModelScope.launch {
        busy = true
        spConfirmed = false
        // 1º reproductor oficial dentro de Mi Música (no abre la app de Spotify): al abrir la app tarda unos segundos
        if (prefs.spotifyInApp) {
            // Si falló hace poco, no volvemos a esperar en cada canción (eso hacía que tardara mucho)
            if (spWebState == "off" || (spWebState == "failed" && SystemClock.elapsedRealtime() - spWebFailedAt > 60_000)) {
                spWebState = "off"; initSpotifyWeb()
            }
            var waited = 0
            // Arrancando, o listo pero reconectándose (pasa tras un rato sin usarse): esperamos poquito
            while ((spWebState == "loading" || (spWebState == "ready" && spWebDevice == null)) && waited < 8000) {
                kotlinx.coroutines.delay(150); waited += 150
            }
        }
        val dev = spWebDevice
        if (prefs.spotifyInApp && spWebState == "ready" && dev != null) {
            val r = runCatching { spWeb?.activate(); spotify.playOn(dev, t.ref) }
            if (r.isSuccess) {
                spotifyViaWeb = true; spotifyViaRemote = false
                isPlaying = true; errorStreak = 0
                spBase = 0; spStamp = SystemClock.elapsedRealtime()
                startSpotifyTicker()
                busy = false
                return@launch
            }
        }
        spotifyViaWeb = false
        // Con «Reproducir dentro de Mi Música» activado no se usa la app de Spotify: decimos el motivo
        if (prefs.spotifyInApp) {
            message = "Spotify no pudo sonar dentro de Mi Música: " + (spWebError ?: "el reproductor interno no está listo")
            isPlaying = false; busy = false
            return@launch
        }
        val remoteResult = if (prefs.spotifyClientId.isNotBlank()) runCatching { spotifyRemote.play(t.ref) } else null
        if (remoteResult?.isSuccess == true) {
            spotifyViaRemote = true; spotifyRemoteOk = true
            isPlaying = true; errorStreak = 0
            spBase = 0; spStamp = SystemClock.elapsedRealtime()
            startSpotifyTicker()
        } else {
            spotifyViaRemote = false
            val reason = remoteResult?.exceptionOrNull()?.let { spotifyRemote.explain(it) }
            runCatching { spotify.play(t.ref) }
                .onSuccess {
                    isPlaying = true; errorStreak = 0; startSpotifyPoll()
                    if (reason != null && !spotifyRemoteOk) message = "Spotify por internet. Para que suene con Spotify cerrado: $reason"
                }
                .onFailure { message = reason ?: it.message }
        }
        busy = false
    }

    /** Eventos del SDK: cambia de canción, pausa, adelanta… */
    private fun onSpotifyState(st: PlayerState) {
        val t = current ?: return
        if (t.source != Source.SPOTIFY || !spotifyViaRemote) return
        val uri = st.track?.uri
        if (uri != null && uri != t.ref) {
            if (!spConfirmed) return // aún llega el estado de la canción anterior
            spConfirmed = false
            if (durationMs > 0 && positionMs >= durationMs - 4000) onTrackEnded() // terminó sola
            else next() // tocaste "siguiente" en los controles de Spotify → siguiente de TU cola
            return
        }
        if (uri == t.ref) spConfirmed = true
        isPlaying = !st.isPaused
        spBase = st.playbackPosition; spStamp = SystemClock.elapsedRealtime()
        positionMs = spBase
        st.track?.duration?.takeIf { it > 0 }?.let { durationMs = it }
    }

    /** El SDK avisa solo cuando algo cambia; entre avisos avanzamos la barra nosotros. */
    private fun startSpotifyTicker() {
        spotifyTicker?.cancel()
        spotifyTicker = viewModelScope.launch {
            while (isActive && current?.source == Source.SPOTIFY) {
                delay(500)
                if (isPlaying) {
                    val p = spBase + (SystemClock.elapsedRealtime() - spStamp)
                    positionMs = if (durationMs > 0) p.coerceAtMost(durationMs) else p
                }
            }
        }
    }

    /** Método por internet: consultamos el estado cada segundo. */
    private fun startSpotifyPoll() {
        spotifyPoll?.cancel()
        spotifyPoll = viewModelScope.launch {
            var lastProgress = 0L
            var lastDuration = 0L
            delay(1200)
            while (isActive) {
                val t = current
                if (t?.source != Source.SPOTIFY) break
                val st = runCatching { spotify.state() }.getOrNull()
                if (st != null) {
                    val nearEnd = lastDuration > 0 && lastProgress >= lastDuration - 3000
                    val ended = nearEnd && (st.uri != t.ref || (!st.playing && st.progressMs < lastProgress))
                    if (ended) { onTrackEnded(); break }
                    if (st.uri == t.ref) {
                        isPlaying = st.playing
                        positionMs = st.progressMs
                        if (st.durationMs > 0) durationMs = st.durationMs
                        lastProgress = st.progressMs; lastDuration = st.durationMs
                    }
                }
                // En pantalla: cada segundo (barra fluida). Fuera de la app: solo cerca del final de la canción
                val remaining = if (lastDuration > 0) lastDuration - lastProgress else 0L
                delay(when {
                    appVisible -> 1000L
                    st?.playing == false -> 15_000L
                    remaining > 0 -> (remaining - 2500).coerceIn(1000L, 20_000L)
                    else -> 10_000L
                })
            }
        }
    }

    /** Botón "Autorizar en la app de Spotify" de Ajustes. */
    fun authorizeSpotifyRemote() {
        if (prefs.spotifyClientId.isBlank()) { message = "Primero pega tu Client ID"; return }
        viewModelScope.launch {
            runCatching { spotifyRemote.authorize() }
                .onSuccess { spotifyRemoteOk = true; message = "Spotify autorizado ✔ Ya suena aunque Spotify esté cerrado" }
                .onFailure { message = spotifyRemote.explain(it) }
        }
    }

    // ---------- Archivos del teléfono (sin señal) ----------

    private fun playLocal(t: Track) {
        localPoll?.cancel()
        localPlayer?.release()
        localPlayer = MediaPlayer().apply {
            audioSessionId = fx.sessionId // el ecualizador está unido a esta sesión
            setWakeMode(getApplication(), android.os.PowerManager.PARTIAL_WAKE_LOCK) // sigue con la pantalla apagada
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            setOnPreparedListener { mp ->
                mp.start(); this@MusicViewModel.isPlaying = true; errorStreak = 0; durationMs = mp.duration.toLong()
                localPoll = viewModelScope.launch {
                    while (isActive) { runCatching { positionMs = mp.currentPosition.toLong() }; delay(500) }
                }
            }
            setOnCompletionListener { this@MusicViewModel.isPlaying = false; localPoll?.cancel(); onTrackEnded() }
            setOnErrorListener { _, _, _ -> message = "No se pudo reproducir el archivo"; skipAfterError(); true }
            runCatching { setDataSource(t.ref); prepareAsync() }
                .onFailure { message = "El archivo ya no existe"; this@MusicViewModel.isPlaying = false }
        }
    }

    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            uris.forEach { u -> runCatching { library.import(u) }.onSuccess { ok++ }.onFailure { message = it.message } }
            if (ok > 0) message = if (ok == 1) "1 canción guardada para escuchar sin señal" else "$ok canciones guardadas para escuchar sin señal"
        }
    }

    fun download(t: Track) {
        if (t.source != Source.SOUNDCLOUD || downloading.containsKey(t.ref)) return
        if (library.isDownloaded(t.ref)) { message = "Ya está en Descargas"; return }
        downloading[t.ref] = 0f
        viewModelScope.launch {
            runCatching { library.downloadSoundCloud(t, soundcloud.token()) { p -> viewModelScope.launch { downloading[t.ref] = p } } }
                .onSuccess { message = "Descargada: ${it.title} ✔" }
                .onFailure { message = it.message }
            downloading.remove(t.ref)
        }
    }

    fun deleteLocal(t: Track) {
        queue.indexOfFirst { it.ref == t.ref }.takeIf { it >= 0 }?.let { removeFromQueue(it) }
        library.delete(t)
        results[Source.LOCAL]?.let { list -> results[Source.LOCAL] = list.filterNot { it.ref == t.ref } }
    }

    // ---------- Spotify dentro de la app ----------

    fun initSpotifyWeb() {
        val w = spWeb ?: return
        if (!prefs.spotifyInApp || !spotify.isConfigured || !spotify.isLoggedIn) return
        if (spWebState == "loading" || spWebState == "ready") return
        spWebState = "loading"; spWebError = null
        w.start("Mi Música (teléfono)")
    }

    fun setSpotifyInApp(on: Boolean) {
        prefs.spotifyInApp = on
        if (on) { if (spWebState == "failed") spWebState = "off"; initSpotifyWeb() }
    }

    suspend fun spotifyToken(): String? = runCatching { spotify.accessToken() }.getOrNull()

    override fun onSpWebReady(deviceId: String) { spWebDevice = deviceId; spWebState = "ready"; spWebError = null }
    override fun onSpWebNotReady() { spWebDevice = null }
    private var spWebFailedAt = 0L
    override fun onSpWebError(kind: String, message: String) {
        when (kind) {
            "playback" -> if (spotifyViaWeb && current?.source == Source.SPOTIFY) this.message = "Spotify: $message (segundo ${positionMs / 1000})"
            else -> {
                spWebDevice = null; spWebState = "failed"; spWebFailedAt = SystemClock.elapsedRealtime()
                spWebError = when (kind) {
                    "auth" -> { spotifyNeedsRelogin = true; "Vuelve a iniciar sesión en Spotify para dar el permiso de reproducir dentro de Mi Música" }
                    "account" -> "Reproducir dentro de Mi Música requiere Spotify Premium"
                    else -> "El reproductor de Spotify dentro de la app no arrancó ($message)" + (spWidevine?.let { " · Widevine: $it" } ?: "")
                }
            }
        }
    }
    /** null = funciona; texto = por qué no hay DRM (Widevine) en el teléfono */
    var spWidevine by mutableStateOf<String?>("revisando…")
    override fun onSpWebWidevine(error: String?) { spWidevine = error; if (error != null && spWebError == null) spWebError = "Este teléfono no tiene Widevine para Spotify ($error)" }

    override fun onSpWebState(state: org.json.JSONObject?) {
        val t = current ?: return
        if (state == null || t.source != Source.SPOTIFY || !spotifyViaWeb) return
        val uri = state.optString("uri"); val linked = state.optString("linked")
        val id = t.ref.substringAfterLast(':')
        val ours = uri == t.ref || linked == t.ref || uri.endsWith(":$id") || linked.endsWith(":$id") || (!spConfirmed && !state.optBoolean("paused"))
        val nearEnd = durationMs > 0 && positionMs >= durationMs - 4000
        if (!ours) { if (spConfirmed && nearEnd) { spConfirmed = false; onTrackEnded() }; return }
        val paused = state.optBoolean("paused"); val pos = state.optLong("position")
        val prev = state.optJSONArray("prev")
        val inPrev = prev != null && (0 until prev.length()).any { prev.optString(it) == t.ref }
        if (spConfirmed && paused && pos == 0L && (nearEnd || inPrev)) { spConfirmed = false; onTrackEnded(); return }
        spConfirmed = true
        isPlaying = !paused
        spBase = pos; spStamp = SystemClock.elapsedRealtime(); positionMs = pos
        state.optLong("duration").takeIf { it > 0 }?.let { durationMs = it }
    }

    // ---------- YouTube ----------

    override fun onYtReady() {}

    override fun onYtState(state: Int) {
        if (current?.source != Source.YOUTUBE) return
        when (state) {
            1 -> { isPlaying = true; errorStreak = 0; ytWatchdog?.cancel() }
            2 -> isPlaying = false
            0 -> { isPlaying = false; onTrackEnded() }
        }
    }

    override fun onYtProgress(ms: Long) { if (current?.source == Source.YOUTUBE && isPlaying) positionMs = ms }
    override fun onYtDuration(ms: Long) { if (current?.source == Source.YOUTUBE && ms > 0) durationMs = ms }

    override fun onYtError(code: Int) {
        if (current?.source != Source.YOUTUBE) return
        ytWatchdog?.cancel()
        message = when (code) {
            101, 150 -> "Este video no permite reproducirse fuera de YouTube. Saltando…"
            100 -> "El video no existe o es privado. Saltando…"
            152, 153 -> "YouTube rechazó el reproductor (error $code). Saltando…"
            else -> "YouTube no pudo reproducir este video (error $code). Saltando…"
        }
        skipAfterError()
    }

    // ---------- SoundCloud ----------

    override fun onScPlaying(playing: Boolean) {
        if (current?.source == Source.SOUNDCLOUD) { isPlaying = playing; if (playing) errorStreak = 0 }
    }
    override fun onScProgress(ms: Long) { if (current?.source == Source.SOUNDCLOUD) positionMs = ms }
    override fun onScDuration(ms: Long) { if (current?.source == Source.SOUNDCLOUD && ms > 0) durationMs = ms }
    override fun onScFinish() { if (current?.source == Source.SOUNDCLOUD) { isPlaying = false; onTrackEnded() } }
    override fun onScError(msg: String) { if (current?.source == Source.SOUNDCLOUD) { message = msg; skipAfterError() } }

    // ---------- Letras ----------

    fun toggleLyrics() {
        showLyrics = !showLyrics
        prefs.showLyrics = showLyrics
    }

    private fun loadLyrics() {
        val t = current ?: return
        if (lyricsFor == t.ref) return
        lyricsFor = t.ref
        lyrics = null; lyricsLoading = true
        viewModelScope.launch {
            // Esperamos un poco a conocer la duración real (ayuda a encontrar la versión correcta)
            if (durationMs <= 0) repeat(6) { if (durationMs <= 0) delay(500) }
            val l = runCatching { lyricsService.get(t, durationMs) }.getOrNull()
            if (current?.ref == t.ref) { lyrics = l; lyricsLoading = false }
        }
    }

    // ---------- Playlists ----------

    /** (+): guarda en "Mis me gusta" y abre el panel para elegir más playlists. */
    fun openAddSheet(t: Track) {
        if (!playlists.has(PlaylistStore.LIKES, t)) { playlists.toggle(PlaylistStore.LIKES, t); message = "❤ Añadida a Mis me gusta" }
        addToPlaylistTrack = t
    }

    /** Corazón del reproductor: guarda o quita la canción de "Mis me gusta". */
    fun isLiked(t: Track) = playlists.has(PlaylistStore.LIKES, t)
    fun toggleLike(t: Track) {
        message = if (playlists.toggle(PlaylistStore.LIKES, t)) "❤ Guardada en Mis me gusta" else "Quitada de Mis me gusta"
    }

    fun togglePlaylist(id: String, t: Track) {
        val name = playlists.get(id)?.name ?: "Mis me gusta"
        message = if (playlists.toggle(id, t)) "Añadida a «$name»" else "Quitada de «$name»"
    }

    fun addToPlaylist(playlistId: String, t: Track) {
        val name = playlists.get(playlistId)?.name ?: return
        message = if (playlists.add(playlistId, t)) "Añadida a «$name»" else "Ya estaba en «$name»"
    }

    fun createPlaylistWith(name: String, t: Track?) {
        val p = playlists.create(name, listOfNotNull(t))
        message = if (t != null) "Playlist «${p.name}» creada con ${t.title}" else "Playlist «${p.name}» creada"
    }

    // ---------- Me gusta y playlists de Spotify / YouTube ----------

    fun loadLibrary(force: Boolean = false) {
        if (libraryLoading) return
        if (!force && remotePlaylists.isNotEmpty() && System.currentTimeMillis() - libraryLoadedAt < 5 * 60_000) return
        libraryLoading = true
        viewModelScope.launch {
            val sp = async {
                if (!spotify.isConfigured || !spotify.isLoggedIn) return@async emptyList<RemotePlaylist>()
                runCatching {
                    listOf(RemotePlaylist(Source.SPOTIFY, "likes", "Tus me gusta", null, spotify.likedCount(), isLikes = true)) +
                        spotify.myPlaylists()
                }.onSuccess { libraryNeedsSpotifyRelogin = false }
                    .onFailure { e ->
                        val m = e.message.orEmpty()
                        if (m.contains("403") || m.contains("401") || m.contains("scope", true)) libraryNeedsSpotifyRelogin = true
                    }.getOrDefault(emptyList())
            }
            val yt = async {
                if (!prefs.ytLinked) return@async emptyList<RemotePlaylist>()
                val tok = runCatching { ytAuth.silentToken() }.getOrNull()
                if (tok == null) { ytNeedsConnect = true; return@async emptyList() }
                ytNeedsConnect = false
                runCatching {
                    listOf(RemotePlaylist(Source.YOUTUBE, "likes", "Tus me gusta", null, youtube.likesCount(tok), isLikes = true)) +
                        youtube.myPlaylists(tok)
                }.onFailure { message = "YouTube: ${it.message}" }.getOrDefault(emptyList())
            }
            val all = sp.await() + yt.await()
            remotePlaylists.clear(); remotePlaylists.addAll(all)
            libraryLoadedAt = System.currentTimeMillis()
            libraryLoading = false
        }
    }

    fun openRemotePlaylist(p: RemotePlaylist) {
        openRemote = p
        remoteTracks.clear()
        val key = "${p.source}:${p.id}"
        remoteCache[key]?.let { remoteTracks.addAll(it); return }
        remoteTracksLoading = true
        viewModelScope.launch {
            runCatching {
                when (p.source) {
                    Source.SPOTIFY -> if (p.isLikes) spotify.likedTracks() else spotify.playlistTracks(p.id)
                    Source.YOUTUBE -> {
                        val tok = ytAuth.silentToken() ?: throw ApiException("Vuelve a conectar YouTube (Playlists → Conectar)")
                        if (p.isLikes) youtube.likes(tok) else youtube.playlistItems(tok, p.id)
                    }
                    else -> emptyList()
                }
            }.onSuccess { list ->
                remoteCache[key] = list
                if (openRemote == p) { remoteTracks.clear(); remoteTracks.addAll(list) }
            }.onFailure { message = it.message }
            remoteTracksLoading = false
        }
    }

    /** Copia una playlist de Spotify/YouTube a tus playlists de Mi Música (para mezclarla). */
    fun saveRemoteCopy() {
        val p = openRemote ?: return
        if (remoteTracks.isEmpty()) return
        val name = if (p.isLikes) "Me gusta de ${p.source.label}" else p.name
        playlists.create(name, remoteTracks.toList())
        message = "Guardada en tus playlists como «$name»"
    }

    fun connectYouTube() {
        viewModelScope.launch {
            runCatching { ytAuth.begin() }
                .onSuccess { pi ->
                    if (pi != null) ytAuthIntent = pi
                    else { ytLinked = true; ytNeedsConnect = false; message = "YouTube conectado ✔"; loadLibrary(force = true) }
                }
                .onFailure { ytError = ytAuth.explain(it); message = ytError }
        }
    }

    fun onYouTubeAuthResult(resultCode: Int, data: Intent?) {
        ytAuthIntent = null
        val error = ytAuth.finish(resultCode, data)
        if (error == null) {
            ytLinked = true; ytNeedsConnect = false
            message = "YouTube conectado ✔"
            loadLibrary(force = true)
        } else { ytError = error; message = "No se conectó YouTube: $error" }
    }
    /** Último motivo por el que no se conectó YouTube (se muestra en Ajustes). */
    var ytError by mutableStateOf<String?>(null)

    fun disconnectYouTube() {
        ytAuth.forget(); ytLinked = false
        remotePlaylists.removeAll { it.source == Source.YOUTUBE }
    }

    // ---------- Personalizar ----------

    fun saveLook() = Look.save(prefs)
    fun resetLook() { Look.photo?.let { java.io.File(it).delete() }; Look.reset(prefs) }

    /** Copia la foto elegida a la app (para que siga aunque la borres de la galería). */
    fun setBackgroundPhoto(uri: Uri?) {
        uri ?: return
        viewModelScope.launch {
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val ext = when (app.contentResolver.getType(uri)) { "image/gif" -> "gif"; "image/webp" -> "webp"; "image/png" -> "png"; else -> "jpg" }
                    val f = java.io.File(app.filesDir, "fondo_${System.currentTimeMillis()}.$ext")
                    app.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
                        ?: throw ApiException("No se pudo leer la foto")
                    f
                }
            }.onSuccess { f ->
                Look.photo?.let { old -> if (old != f.absolutePath) java.io.File(old).delete() }
                Look.photo = f.absolutePath; Look.bgMode = BgMode.PHOTO; saveLook()
            }.onFailure { message = it.message }
        }
    }

    /** Fondo desde un enlace directo a un GIF / imagen (p. ej. ...gif). */
    fun setBackgroundFromUrl(raw: String) {
        val url = raw.trim()
        if (!url.startsWith("http")) { message = "Pega un enlace que empiece con http"; return }
        viewModelScope.launch {
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    Http.client.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r ->
                        val type = r.body?.contentType()
                        if (!r.isSuccessful || type?.type != "image") throw ApiException("Ese enlace no es una imagen o GIF directo")
                        val f = java.io.File(getApplication<Application>().filesDir, "fondo_${System.currentTimeMillis()}.${type.subtype.take(4)}")
                        r.body!!.byteStream().use { i -> f.outputStream().use { i.copyTo(it) } }
                        f
                    }
                }
            }.onSuccess { f ->
                Look.photo?.let { old -> java.io.File(old).delete() }
                Look.photo = f.absolutePath; Look.bgMode = BgMode.PHOTO; saveLook()
                message = "Fondo actualizado ✔"
            }.onFailure { message = if (it is ApiException) it.message else "No se pudo descargar: ${it.message}" }
        }
    }

    fun saveQueueAsPlaylist() {
        if (queue.isEmpty()) return
        val p = playlists.create("Mi cola ${java.text.SimpleDateFormat("d/M HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}", queue.toList())
        message = "Cola guardada como «${p.name}»"
    }

    // ---------- Recomendados ----------

    private val recsCache by lazy { java.io.File(getApplication<Application>().filesDir, "para_ti.json") }

    /** "Para ti": se muestra lo guardado al instante y solo se rehace cada 3 horas (o al tocar ↻), para no saturar a Spotify. */
    fun loadRecs() = loadRecs(force = true)
    fun loadRecs(force: Boolean) {
        if (recsJob?.isActive == true) return
        if (recs.isEmpty()) runCatching { RecCache.read(recsCache) }.getOrNull()?.let { (at, list) ->
            recs.addAll(list)
            if (!force && System.currentTimeMillis() - at < 3 * 3_600_000L) return
        }
        recsJob = viewModelScope.launch {
            recsLoading = true
            runCatching { recommender.build() }.onSuccess { list ->
                if (list.isNotEmpty() || recs.isEmpty()) { recs.clear(); recs.addAll(list) }
                spotifyNeedsRelogin = recommender.spotifyNeedsRelogin
                val snapshot = list.toList()
                launch(Dispatchers.IO) { runCatching { RecCache.write(recsCache, snapshot) } }
            }
            recsLoading = false
        }
    }

    // ---------- Spotify login ----------

    fun onSpotifyRedirect(uri: Uri) {
        viewModelScope.launch {
            runCatching { spotify.handleRedirect(uri) }
                .onSuccess {
                    spotifyLoggedIn = true; spotifyNeedsRelogin = false; libraryNeedsSpotifyRelogin = false
                    if (spWebState == "failed") spWebState = "off"
                    initSpotifyWeb()
                    message = "Spotify conectado ✔"; loadRecs(force = true); loadLibrary(force = true)
                }
                .onFailure { message = it.message }
        }
    }

    fun spotifyLogout() { spotify.logout(); spotifyLoggedIn = false }

    /** Vuelve a iniciar sesión para dar los permisos nuevos (historial y artistas favoritos). */
    fun spotifyRelogin() { spotify.logout(); spotifyLoggedIn = false; spotify.startLogin() }

    // ---------- Actualizaciones ----------

    fun checkForUpdates(manual: Boolean) {
        if (!updater.enabled) { if (manual) message = "Las actualizaciones se activan cuando la app se publica desde GitHub"; return }
        if (checkingUpdate) return
        checkingUpdate = true
        viewModelScope.launch {
            runCatching { updater.check() }
                .onSuccess { u -> update = u; if (u == null && manual) message = "Ya tienes la última versión ✔" }
                .onFailure { if (manual) message = "No se pudo revisar: ${it.message}" }
            checkingUpdate = false
        }
    }

    fun installUpdate() {
        val u = update ?: return
        if (!updater.canInstall()) {
            message = "Activa «Permitir de esta fuente» y vuelve a tocar Actualizar"
            updater.openInstallPermission(); return
        }
        if (updateProgress != null) return
        updateProgress = 0f
        viewModelScope.launch {
            runCatching { updater.download(u) { p -> viewModelScope.launch { updateProgress = p } } }
                .onSuccess { updater.install(it) }
                .onFailure { message = it.message }
            updateProgress = null
        }
    }

    fun setGlobalEq(on: Boolean) {
        if (!fx.setGlobal(on)) message = "Tu teléfono no permite ecualizar YouTube y SoundCloud"
    }

    /** Android cerró un reproductor: se desechan todos y la ventana los vuelve a crear. */
    fun dropPlayers() {
        listOfNotNull(ytPlayer?.webView, scPlayer?.webView, spWeb?.webView).forEach { w ->
            runCatching { (w.parent as? android.view.ViewGroup)?.removeView(w); w.destroy() }
        }
        ytPlayer = null; scPlayer = null
        spWeb = null; spWebDevice = null; spotifyViaWeb = false
        if (spWebState != "failed") spWebState = "off"
        isPlaying = false
    }

    /** ¿Se pueden dormir los reproductores para ahorrar batería? Solo si no hay nada o si TÚ pausaste. */
    fun canSleepPlayers() = current == null || (userPaused && !isPlaying && !busy)

    // Rearmar los reproductores si Android los cerró, y seguir con la misma canción
    private var recovery: Triple<Int, Long, Boolean>? = null
    fun prepareRecovery() { if (recovery == null && index >= 0) recovery = Triple(index, positionMs, isPlaying) }
    fun recoverIfNeeded() {
        val (i, pos, playing) = recovery ?: return
        recovery = null
        if (!playing) return
        viewModelScope.launch {
            delay(1500)
            playIndex(i)
            if (pos > 5000) { delay(4000); seek(pos) }
        }
    }

    override fun onCleared() {
        localPlayer?.release(); localPlayer = null
        spotifyRemote.disconnect()
        fx.release()
        PlaybackService.stop()
        super.onCleared()
    }
}
