package com.personal.mimusica

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Inicio de sesión con Google (solo lectura de YouTube) para ver tus "Me gusta" y playlists.
 * Usa el sistema oficial de Android (Google Play Services): no se guarda ninguna contraseña.
 * Requiere un "ID de cliente de Android" en Google Cloud con el paquete y la huella SHA1 de la app.
 */
class YouTubeAuth(private val context: Context, private val prefs: Prefs) {

    private val scope = Scope("https://www.googleapis.com/auth/youtube.readonly")
    private var token: String? = null
    private var expiresAt = 0L

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(scope)).build()

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { if (c.isActive) c.resume(it) }
        addOnFailureListener { if (c.isActive) c.resumeWithException(it) }
    }

    private fun save(r: AuthorizationResult): String? {
        val t = r.accessToken ?: return null
        token = t; expiresAt = System.currentTimeMillis() + 50 * 60_000
        prefs.ytLinked = true
        return t
    }

    /** Sin mostrar nada: token si ya diste permiso antes; null si hace falta aceptar. */
    suspend fun silentToken(): String? {
        if (token != null && System.currentTimeMillis() < expiresAt) return token
        val r = Identity.getAuthorizationClient(context).authorize(request()).await()
        return if (r.hasResolution()) null else save(r)
    }

    /** Para el botón "Conectar": devuelve la ventana de Google que hay que abrir (o null si ya está). */
    suspend fun begin(): PendingIntent? {
        val r = Identity.getAuthorizationClient(context).authorize(request()).await()
        if (r.hasResolution()) return r.pendingIntent
        save(r); return null
    }

    /** Resultado de la ventana de Google. */
    fun finish(data: Intent?): Boolean = runCatching {
        save(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)) != null
    }.getOrDefault(false)

    fun forget() { token = null; expiresAt = 0; prefs.ytLinked = false }

    fun explain(e: Throwable): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("10:") || msg.contains("DEVELOPER_ERROR") ->
                "Google no reconoce la app: revisa el ID de cliente de Android (paquete y SHA1) en Google Cloud"
            msg.contains("16:") || msg.contains("CANCELED", true) -> "Cancelaste la conexión con Google"
            msg.contains("7:") || msg.contains("NETWORK") -> "Sin conexión a internet"
            else -> "No se pudo conectar con Google: $msg"
        }
    }
}
