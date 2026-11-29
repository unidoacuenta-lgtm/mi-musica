package com.personal.mimusica

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val vm: MusicViewModel by viewModels()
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
        ytPlayer = YouTubeWebPlayer(this, vm)
        vm.ytPlayer = ytPlayer
        scPlayer = SoundCloudPlayer(this, vm)
        vm.scPlayer = scPlayer
        spWeb = SpotifyWebPlayer(this, vm) { vm.spotifyToken() }
        vm.spWeb = spWeb
        vm.initSpotifyWeb()
        // Si Android cierra un reproductor, se rearman todos y la canción sigue donde iba
        listOf(ytPlayer.webView, scPlayer.webView, spWeb.webView).forEach { w ->
            (w as? BackgroundWebView)?.onGone = {
                if (!isFinishing && !isDestroyed) { vm.prepareRecovery(); recreate() }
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
        root.addView(yt, 0, FrameLayout.LayoutParams(dp(200), dp(113)))
        lifecycleScope.launch {
            snapshotFlow { vm.videoSlot.bounds }.collect { placeVideo(it) }
        }
        // Mientras algo suena, los reproductores siguen activos; en pausa y con la app cerrada se duermen (ahorra batería)
        lifecycleScope.launch {
            snapshotFlow { vm.isPlaying }.collect { if (it) runCatching { ytPlayer.webView.resumeTimers() } }
        }
        lifecycleScope.launch {
            snapshotFlow { vm.ytAuthIntent }.collect { pi ->
                if (pi != null) runCatching {
                    ytAuthLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build())
                }.onFailure { vm.onYouTubeAuthResult(-99, null) }
            }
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
        if (!vm.isPlaying && !isChangingConfigurations) runCatching { ytPlayer.webView.pauseTimers() }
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
        vm.onPlayersReleased()
        (ytPlayer.webView.parent as? android.view.ViewGroup)?.removeView(ytPlayer.webView)
        ytPlayer.webView.destroy()
        scPlayer.webView.destroy()
        spWeb.webView.destroy()
        super.onDestroy()
    }
}
