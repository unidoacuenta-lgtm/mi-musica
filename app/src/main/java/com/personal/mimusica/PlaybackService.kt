package com.personal.mimusica

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Mantiene la música sonando con la pantalla apagada o en otra app, y muestra
 * los controles en la notificación, la pantalla de bloqueo y audífonos Bluetooth.
 */
class PlaybackService : Service() {

    companion object {
        private const val CHANNEL = "playback"
        private const val CHANNEL_QUIET = "background"
        private const val NOTIF_ID = 1
        private const val ACTION_TOGGLE = "toggle"
        private const val ACTION_NEXT = "next"
        private const val ACTION_PREV = "prev"

        private var instance: PlaybackService? = null
        var controller: WeakReference<MusicViewModel>? = null

        /** Llamado por el ViewModel cada vez que cambia la canción o el estado. */
        fun sync(context: Context, vm: MusicViewModel) {
            controller = WeakReference(vm)
            val t = vm.current
            if (t == null) { instance?.stopSelf(); return }
            instance?.let { it.refresh(); return }
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
            }
        }

        fun stop() { instance?.stopSelf() }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var session: MediaSessionCompat
    private var art: Bitmap? = null
    private var artFor: String? = null

    private val vm get() = controller?.get()

    // YouTube, SoundCloud y Spotify (dentro de la app) suenan en reproductores web: con la pantalla apagada
    // el teléfono puede "dormir" la CPU o el WiFi y cortarlos. Los mantenemos despiertos solo mientras suenan.
    private val wakeLock by lazy {
        (getSystemService(POWER_SERVICE) as android.os.PowerManager)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MiMusica:reproduccion").apply { setReferenceCounted(false) }
    }
    private val wifiLock by lazy {
        val mode = if (Build.VERSION.SDK_INT >= 29) android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            else @Suppress("DEPRECATION") android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF
        (applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager)
            .createWifiLock(mode, "MiMusica:streaming").apply { setReferenceCounted(false) }
    }
    private fun updateLocks(on: Boolean) {
        runCatching {
            if (on) { if (!wakeLock.isHeld) wakeLock.acquire(4 * 60 * 60 * 1000L); if (!wifiLock.isHeld) wifiLock.acquire() }
            else { if (wakeLock.isHeld) wakeLock.release(); if (wifiLock.isHeld) wifiLock.release() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Reproducción", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_QUIET, "Mi Música en segundo plano", NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                    description = "Mantiene tu cola mientras suena la app de Spotify"
                }
            )
        }
        session = MediaSessionCompat(this, "MiMusica").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() { vm?.let { if (!it.isPlaying) it.togglePlay() } }
                override fun onPause() { vm?.let { if (it.isPlaying) it.togglePlay() } }
                override fun onSkipToNext() { vm?.next() }
                override fun onSkipToPrevious() { vm?.previous() }
                override fun onSeekTo(pos: Long) { vm?.seek(pos) }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> vm?.togglePlay()
            ACTION_NEXT -> vm?.next()
            ACTION_PREV -> vm?.previous()
        }
        val n = build()
        ServiceCompat.startForeground(this, NOTIF_ID, n,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        if (vm?.current == null) stopSelf()
        return START_NOT_STICKY
    }

    fun refresh() {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build())
    }

    private fun build(): android.app.Notification {
        val m = vm
        val t = m?.current
        val playing = m?.isPlaying == true
        updateLocks(playing && t != null && (t.source == Source.YOUTUBE || t.source == Source.SOUNDCLOUD ||
            (t.source == Source.SPOTIFY && m?.spotifyExternal == false)))

        // Con Spotify, la app de Spotify ya muestra sus controles (tarjeta de música / pantalla de bloqueo).
        // Para no salir duplicados, Mi Música apaga los suyos y deja solo un aviso mínimo y silencioso
        // (necesario para seguir funcionando en segundo plano y pasar a la siguiente canción de tu cola).
        if (t?.source == Source.SPOTIFY && m.spotifyExternal) {
            session.isActive = false
            val openQuiet = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            return NotificationCompat.Builder(this, CHANNEL_QUIET)
                .setSmallIcon(R.drawable.ic_note)
                .setContentTitle("Mi Música")
                .setContentText("Tu cola sigue activa · Spotify: ${t.title}")
                .setContentIntent(openQuiet)
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
        }
        if (!session.isActive) session.isActive = true

        if (t?.artwork != artFor) {
            artFor = t?.artwork; art = null
            t?.artwork?.let { url ->
                scope.launch {
                    val d = imageLoader.execute(ImageRequest.Builder(this@PlaybackService).data(url).size(300).allowHardware(false).build()).drawable
                    if (artFor == url) { art = d?.toBitmap(); refresh() }
                }
            }
        }

        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, t?.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, t?.artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, t?.source?.label)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, m?.durationMs ?: 0)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
                .build()
        )
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_SEEK_TO)
                .setState(if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED, m?.positionMs ?: 0, if (playing) 1f else 0f)
                .build()
        )

        fun action(icon: Int, title: String, act: String) = NotificationCompat.Action(
            icon, title,
            PendingIntent.getService(this, act.hashCode(), Intent(this, PlaybackService::class.java).setAction(act), PendingIntent.FLAG_IMMUTABLE),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(t?.title ?: "Mi Música")
            .setContentText(listOfNotNull(t?.artist?.ifBlank { null }, t?.source?.label).joinToString(" · "))
            .setLargeIcon(art)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(action(R.drawable.ic_prev, "Anterior", ACTION_PREV))
            .addAction(if (playing) action(R.drawable.ic_pause, "Pausar", ACTION_TOGGLE) else action(R.drawable.ic_play, "Reproducir", ACTION_TOGGLE))
            .addAction(action(R.drawable.ic_next, "Siguiente", ACTION_NEXT))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        updateLocks(false)
        instance = null
        scope.cancel()
        session.release()
        super.onDestroy()
    }
}
