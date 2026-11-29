package com.personal.mimusica

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    // El "cerebro" de la app vive mientras la app esté abierta en el teléfono (aunque cierres la ventana),
    // para que la música y la cola sigan como en Spotify.
    private val vm: MusicViewModel by lazy { AppScope.vm(application) }
    private lateinit var ytPlayer: YouTubeWebPlayer
    private lateinit var scPlayer: SoundCloudPlayer
    private lateinit var spWeb: SpotifyWebPlayer

    // Ventana de Google para conectar YouTube (me gusta y playlists)
    private val ytAuthLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { res -> vm.onYouTubeAuthResult(res.resultCode, res.data) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        // Reproductores oficiales incrustados (se crean una sola vez y se muestran donde toque)
        // Se crean una sola vez y sobreviven a cerrar la ventana (si ya existen, se reutilizan y la música no se corta)
        val ctx = applicationContext
        ytPlayer = vm.ytPlayer ?: YouTubeWebPlayer(ctx, vm).also { vm.ytPlayer = it }
        scPlayer = vm.scPlayer ?: SoundCloudPlayer(ctx, vm).also { vm.scPlayer = it }
        spWeb = vm.spWeb ?: SpotifyWebPlayer(ctx, vm) { vm.spotifyToken() }.also { vm.spWeb = it }
        vm.initSpotifyWeb()
        // Si Android cierra un reproductor, se rearman todos y la canción sigue donde iba
        listOf(ytPlayer.webView, scPlayer.webView, spWeb.webView).forEach { w ->
            (w as? BackgroundWebView)?.onGone = {
                vm.prepareRecovery(); vm.dropPlayers()
                if (!isFinishing && !isDestroyed) recreate()
            }
        }
        vm.recoverIfNeeded()

        // Permiso para mostrar los controles en la notificación (Android 13+)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
                .launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        handleIntent(intent)
        setContent { MiMusicaApp(vm, scPlayer.webView, spWeb.webView) }

        // El reproductor de YouTube es una vista normal de Android (no va dentro de Compose):
        // - escondido DETRÁS de la interfaz mientras no se ve el video (sigue sonando)
        // - ENCIMA, exactamente sobre el hueco del video, en la pantalla de reproducción
        val root = findViewById<FrameLayout>(android.R.id.content)
        val yt = ytPlayer.webView
        yt.outlineProvider = null                    // sin sombra
        // Los toques no llegan al video (YouTube los usaría para retroceder o abrir su menú); los controles son los de Mi Música
        (yt.parent as? android.view.ViewGroup)?.removeView(yt)
        root.addView(yt, 0, FrameLayout.LayoutParams(dp(200), dp(113)))
        lifecycleScope.launch {
            snapshotFlow { vm.videoSlot.bounds }.collect { placeVideo(it) }
        }
        // Mientras algo suena, los reproductores siguen activos; en pausa y con la app cerrada se duermen (ahorra batería)
        lifecycleScope.launch {
            snapshotFlow { vm.isPlaying }.collect { if (it) runCatching { ytPlayer.webView.resumeTimers() } }
        }
        // Mientras el avatar escucha la música: la pantalla a su máxima frecuencia (90/120 Hz) para que las ondas vayan fluidas
        lifecycleScope.launch {
            snapshotFlow { AudioReactive.active }.collect { setHighRefresh(it) }
        }
        lifecycleScope.launch {
            snapshotFlow { vm.ytAuthIntent }.collect { pi ->
                if (pi != null) runCatching {
                    ytAuthLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build())
                }.onFailure { vm.onYouTubeAuthResult(-99, null) }
            }
        }
    }

    private fun setHighRefresh(on: Boolean) {
        runCatching {
            @Suppress("DEPRECATION")
            val d = (if (android.os.Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
            val cur = d.mode
            val best = d.supportedModes
                .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply { preferredDisplayModeId = if (on) best.modeId else 0 }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun placeVideo(b: Rect?) {
        val v: View = ytPlayer.webView
        val lp = v.layoutParams as FrameLayout.LayoutParams
        val show = b != null && b.width > 4f && b.height > 4f
        val w = if (show) b!!.width.roundToInt() else dp(200)
        val h = if (show) b!!.height.roundToInt() else dp(113)
        if (lp.width != w || lp.height != h) { lp.width = w; lp.height = h; v.layoutParams = lp }
        v.translationX = if (show) b!!.left else 0f
        v.translationY = if (show) b!!.top else 0f
        v.translationZ = if (show) 100f else -100f   // encima o detrás de la interfaz
    }

    override fun onStart() {
        super.onStart()
        vm.appVisible = true
        runCatching { ytPlayer.webView.resumeTimers() }
    }

    override fun onStop() {
        super.onStop()
        vm.appVisible = false
        // Solo se duermen si TÚ pausaste (nunca mientras carga o cambia de canción)
        if (vm.canSleepPlayers() && !isChangingConfigurations) runCatching { ytPlayer.webView.pauseTimers() }
    }

    override fun onResume() {
        super.onResume()
        checkBattery()
    }

    /** ¿Android limita a Mi Música en segundo plano? (corta la música con la pantalla apagada) */
    private fun checkBattery() {
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        val optimized = !pm.isIgnoringBatteryOptimizations(packageName)
        val restricted = android.os.Build.VERSION.SDK_INT >= 28 && am.isBackgroundRestricted
        vm.batteryLimited = optimized || restricted
        vm.batteryRestricted = restricted
    }

    /** Abre el permiso de Android para que la música no se corte en segundo plano. */
    fun askBattery() {
        val pm = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val uri = android.net.Uri.parse("package:$packageName")
        val intent = if (!vm.batteryRestricted && !pm.isIgnoringBatteryOptimizations(packageName))
            Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri)
        else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
        runCatching { startActivity(intent) }
            .onFailure { runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) } }
        if (vm.batteryRestricted) vm.message = "En «Batería» elige «Sin restricciones»"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val data = intent.data
        if (data != null && data.scheme == "mimusica" && data.host == "spotify-callback") {
            vm.onSpotifyRedirect(data)
        } else if (intent.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.handleLink(it) }
        }
        setIntent(Intent(this, MainActivity::class.java))
    }

    override fun onDestroy() {
        // Los reproductores NO se destruyen: siguen sonando con la app cerrada
        (ytPlayer.webView.parent as? android.view.ViewGroup)?.removeView(ytPlayer.webView)
        super.onDestroy()
    }
}

/** Guarda el MusicViewModel a nivel de la app (no de la ventana). */
object AppScope : androidx.lifecycle.ViewModelStoreOwner {
    override val viewModelStore = androidx.lifecycle.ViewModelStore()
    fun vm(app: android.app.Application): MusicViewModel =
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app))[MusicViewModel::class.java]
}
