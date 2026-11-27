package com.personal.mimusica

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {

    private val vm: MusicViewModel by viewModels()
    private lateinit var ytPlayer: YouTubeWebPlayer
    private lateinit var scPlayer: SoundCloudPlayer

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

        // Permiso para mostrar los controles en la notificación (Android 13+)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
                .launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        handleIntent(intent)
        setContent { MiMusicaApp(vm, ytPlayer.webView, scPlayer.webView) }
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
        ytPlayer.webView.destroy()
        scPlayer.webView.destroy()
        super.onDestroy()
    }
}
