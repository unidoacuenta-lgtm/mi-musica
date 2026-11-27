package com.personal.mimusica

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/** Una versión nueva publicada en GitHub Releases. */
data class UpdateInfo(val versionCode: Int, val name: String, val notes: String, val apkUrl: String)

/**
 * Actualizaciones automáticas: cada cambio de código se compila en GitHub y se publica como
 * "Release". La app revisa la última, la descarga y abre el instalador de Android.
 * El repositorio lo pone GitHub Actions al compilar (BuildConfig.UPDATE_REPO).
 */
class Updater(private val context: Context, private val prefs: Prefs) {

    val repo: String get() = BuildConfig.UPDATE_REPO
    val enabled get() = repo.isNotBlank()
    val currentVersion get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    private fun Request.Builder.auth() = apply {
        prefs.githubToken.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
    }

    suspend fun check(): UpdateInfo? {
        if (!enabled) return null
        val j = Http.json(
            Request.Builder().url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json").auth().build()
        )
        val code = j.optString("tag_name").removePrefix("v").substringBefore('.').toIntOrNull() ?: return null
        if (code <= BuildConfig.VERSION_CODE) return null
        val asset = j.optJSONArray("assets")?.mapObjects { it }?.firstOrNull { it.optString("name").endsWith(".apk") }
            ?: return null
        // Repo privado → se descarga por la API con token; público → enlace directo
        val url = if (prefs.githubToken.isNotBlank()) asset.optString("url") else asset.optString("browser_download_url")
        return UpdateInfo(code, j.optString("name").ifBlank { "Versión $code" }, j.optString("body"), url)
    }

    suspend fun download(info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "MiMusica-${info.versionCode}.apk")
        val req = Request.Builder().url(info.apkUrl).header("Accept", "application/octet-stream").auth().build()
        val resp = try { Http.client.newCall(req).execute() } catch (e: java.io.IOException) {
            throw ApiException("Sin conexión a internet")
        }
        resp.use { r ->
            if (!r.isSuccessful) throw ApiException("No se pudo descargar la actualización (HTTP ${r.code})")
            val body = r.body ?: throw ApiException("Descarga vacía")
            val total = body.contentLength()
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
        }
        file
    }

    /** Android pide una vez permiso para que Mi Música pueda instalar sus propias actualizaciones. */
    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
