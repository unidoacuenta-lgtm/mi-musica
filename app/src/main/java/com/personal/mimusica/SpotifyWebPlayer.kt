package com.personal.mimusica

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Reproductor OFICIAL de Spotify (Web Playback SDK) dentro de Mi Música: suena sin abrir la app de Spotify.
 * Mi Música aparece como su propio dispositivo de Spotify. Requiere Premium y la protección Widevine del teléfono.
 * Spotify no lo anuncia para celulares, así que es experimental: si falla, la app usa la de Spotify como respaldo.
 */
@SuppressLint("SetJavaScriptEnabled")
class SpotifyWebPlayer(
    context: Context,
    private val listener: Listener,
    private val tokenProvider: suspend () -> String?,
) {
    interface Listener {
        fun onSpWebReady(deviceId: String)
        fun onSpWebNotReady()
        fun onSpWebError(kind: String, message: String)
        fun onSpWebState(state: JSONObject?)
        fun onSpWebWidevine(error: String?)
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val origin = "https://${context.packageName}"
    var started = false
        private set

    val webView: WebView = BackgroundWebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        // Se presenta como navegador de escritorio (el reproductor de Spotify no se ofrece a navegadores móviles)
        settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        webChromeClient = object : WebChromeClient() {
            // Permiso para la protección de Spotify (Widevine)
            override fun onPermissionRequest(request: PermissionRequest) {
                if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in request.resources)
                    request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                else request.deny()
            }
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.w("MiMusica-SP", m.message())
                return true
            }
        }
        addJavascriptInterface(Bridge(), "Android")
    }

    fun start(name: String) {
        started = true
        val html = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width"></head><body>
            <script>
              var player = null, tokenCb = null;
              window.__token = function (t) { if (tokenCb) { tokenCb(t); tokenCb = null; } };
              window.onSpotifyWebPlaybackSDKReady = function () {
                player = new Spotify.Player({
                  name: ${JSONObject.quote(name)},
                  getOAuthToken: function (cb) { tokenCb = cb; Android.needToken(); },
                  volume: 1.0
                });
                player.addListener('ready', function (e) { window.__ready = true; Android.ready(e.device_id); });
                player.addListener('not_ready', function () { Android.notReady(); });
                player.addListener('initialization_error', function (e) { Android.error('init', e.message || ''); });
                player.addListener('authentication_error', function (e) { Android.error('auth', e.message || ''); });
                player.addListener('account_error', function (e) { Android.error('account', e.message || ''); });
                player.addListener('playback_error', function (e) { Android.error('playback', e.message || ''); });
                player.addListener('player_state_changed', function (s) {
                  if (!s) { Android.state(''); return; }
                  var c = s.track_window && s.track_window.current_track;
                  Android.state(JSON.stringify({
                    uri: c ? c.uri : '', linked: c && c.linked_from ? c.linked_from.uri : '',
                    paused: s.paused, position: s.position, duration: s.duration,
                    prev: (s.track_window.previous_tracks || []).map(function (p) { return p.uri; })
                  }));
                });
                player.connect().then(function (ok) { if (!ok) Android.error('init', 'Spotify no aceptó conectar el reproductor'); });
                setTimeout(function () { if (!window.__ready) Android.error('init', 'el reproductor no terminó de arrancar'); }, 20000);
              };
              // ¿El teléfono puede descifrar el audio protegido de Spotify? (Widevine)
              (function () {
                if (!navigator.requestMediaKeySystemAccess) { Android.widevine('este navegador interno no tiene DRM'); return; }
                navigator.requestMediaKeySystemAccess('com.widevine.alpha', [{ initDataTypes: ['cenc'], audioCapabilities: [{ contentType: 'audio/mp4; codecs="mp4a.40.2"' }] }])
                  .then(function (a) { return a.createMediaKeys(); })
                  .then(function () { Android.widevine(''); })
                  .catch(function (e) { Android.widevine((e && (e.message || e.name)) || 'no disponible'); });
              })();
              function act(fn) { if (player) { try { player.activateElement && player.activateElement(); fn(player); } catch (e) {} } }
            </script>
            <script src="https://sdk.scdn.co/spotify-player.js"></script>
            </body></html>
        """.trimIndent()
        webView.loadDataWithBaseURL("$origin/", html, "text/html", "utf-8", null)
    }

    fun pause() = js("act(function(p){p.pause()})")
    fun resume() = js("act(function(p){p.resume()})")
    fun seek(ms: Long) = js("act(function(p){p.seek($ms)})")
    fun setVolume(v: Float) = js("act(function(p){p.setVolume(${v.coerceIn(0f, 1f)})})")
    fun activate() = js("act(function(p){})")

    private fun js(code: String) = main.post { webView.evaluateJavascript(code, null) }

    private inner class Bridge {
        @JavascriptInterface fun needToken() {
            scope.launch {
                val t = runCatching { tokenProvider() }.getOrNull().orEmpty()
                webView.evaluateJavascript("window.__token(${JSONObject.quote(t)})", null)
            }
        }
        @JavascriptInterface fun widevine(err: String) { main.post { listener.onSpWebWidevine(err.ifBlank { null }) } }
        @JavascriptInterface fun ready(id: String) { main.post { listener.onSpWebReady(id) } }
        @JavascriptInterface fun notReady() { main.post { listener.onSpWebNotReady() } }
        @JavascriptInterface fun error(kind: String, msg: String) { main.post { listener.onSpWebError(kind, msg) } }
        @JavascriptInterface fun state(json: String) {
            main.post { listener.onSpWebState(json.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }) }
        }
    }
}
