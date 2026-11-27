package com.personal.mimusica

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.client.CallResult
import com.spotify.protocol.types.PlayerState
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Control directo de la app de Spotify del teléfono (SDK oficial "App Remote").
 * - Abre Spotify en segundo plano aunque esté cerrado y suena en ESTE teléfono.
 * - La primera vez, la app de Spotify pide aceptar que "Mi Música" la controle.
 * Requiere registrar en Spotify for Developers el paquete y la huella SHA1 de la app.
 */
class SpotifyRemote(private val context: Context, private val prefs: Prefs) {

    private var remote: SpotifyAppRemote? = null
    var onState: ((PlayerState) -> Unit)? = null

    val isConnected get() = remote?.isConnected == true

    private suspend fun connect(): SpotifyAppRemote = suspendCancellableCoroutine { cont ->
        val params = ConnectionParams.Builder(prefs.spotifyClientId)
            .setRedirectUri(SpotifyService.REDIRECT_URI)
            .showAuthView(true) // la primera vez Spotify muestra "Aceptar"
            .build()
        SpotifyAppRemote.connect(context.applicationContext, params, object : Connector.ConnectionListener {
            override fun onConnected(r: SpotifyAppRemote) {
                remote = r
                r.playerApi.subscribeToPlayerState().setEventCallback { st -> onState?.invoke(st) }
                if (cont.isActive) cont.resume(r)
            }

            override fun onFailure(error: Throwable) {
                remote = null
                if (cont.isActive) cont.resumeWithException(error)
            }
        })
    }

    private suspend fun ensure(): SpotifyAppRemote = remote?.takeIf { it.isConnected } ?: connect()

    private suspend fun <T> CallResult<T>.await(): T = suspendCancellableCoroutine { c ->
        setResultCallback { if (c.isActive) c.resume(it) }
        setErrorCallback { if (c.isActive) c.resumeWithException(it) }
    }

    suspend fun authorize() { ensure() }
    suspend fun play(uri: String) { ensure().playerApi.play(uri).await() }
    suspend fun pause() { ensure().playerApi.pause().await() }
    suspend fun resume() { ensure().playerApi.resume().await() }
    suspend fun seek(ms: Long) { ensure().playerApi.seekTo(ms).await() }

    fun disconnect() {
        remote?.let { SpotifyAppRemote.disconnect(it) }
        remote = null
    }

    /** Mensaje entendible para los errores del SDK. */
    fun explain(e: Throwable): String {
        val name = e.javaClass.simpleName
        return when {
            name.contains("CouldNotFindSpotifyApp") -> "Instala la app de Spotify"
            name.contains("NotLoggedIn") -> "Inicia sesión en la app de Spotify"
            name.contains("UserNotAuthorized") -> "Acepta en Spotify que Mi Música la controle (Ajustes → Spotify → Autorizar)"
            name.contains("Offline") -> "Spotify está en modo sin conexión"
            name.contains("UnsupportedFeatureVersion") -> "Actualiza la app de Spotify"
            name.contains("AuthenticationFailed") ->
                "Spotify no reconoce la app: registra el paquete y la huella SHA1 (Ajustes → Spotify, paso 3)"
            else -> e.message ?: name
        }
    }

    companion object {
        /** Huella SHA1 de la firma de esta app (la que pide Spotify for Developers). */
        fun signingSha1(context: Context): String = runCatching {
            val pm = context.packageManager
            val sig = if (Build.VERSION.SDK_INT >= 28) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo!!.apkContentsSigners.first()
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures!!.first()
            }
            MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
        }.getOrDefault("")
    }
}
