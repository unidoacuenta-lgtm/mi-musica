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
    /** Resultado de la ventana de Google: null si se conectó; si no, el motivo para mostrarlo. */
    fun finish(resultCode: Int, data: Intent?): String? {
        if (data == null) {
            return if (resultCode == android.app.Activity.RESULT_CANCELED) "Se canceló la conexión con Google (código $resultCode). " +
                "Si elegiste tu cuenta y aun así se cerró, revisa en Google Cloud el ID de cliente de Android (paquete y SHA-1) y que tu correo esté como usuario de prueba"
            else "Google no devolvió respuesta (código $resultCode)"
        }
        return try {
            if (save(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)) != null) null
            else "Google no dio el permiso de YouTube. Vuelve a intentarlo y acepta el permiso"
        } catch (e: Exception) { explain(e) }
    }

    fun forget() { token = null; expiresAt = 0; prefs.ytLinked = false }

    fun explain(e: Throwable): String {
        val code = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
        val msg = e.message.orEmpty()
        return when {
            code == 10 || msg.contains("10:") || msg.contains("DEVELOPER_ERROR") ->
                "Google no reconoce la app (error 10). Falta el «ID de cliente de Android» en Google Cloud o el paquete/SHA-1 no coinciden " +
                    "(Ajustes → YouTube, paso 6). Debe estar en el MISMO proyecto que tu clave de API"
            code == 16 || msg.contains("16:") || msg.contains("CANCELED", true) ->
                "Google canceló la conexión (error 16). Revisa que tu correo esté en «Usuarios de prueba» (Ajustes → YouTube, paso 5)"
            code == 7 || msg.contains("7:") || msg.contains("NETWORK") -> "Sin conexión a internet (error 7)"
            msg.contains("access_denied", true) -> "Google negó el acceso: agrega tu correo en «Usuarios de prueba» (paso 5)"
            else -> "No se pudo conectar con Google${code?.let { " (error $it)" } ?: ""}: $msg"
        }
    }
}
