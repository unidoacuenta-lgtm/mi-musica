package com.personal.mimusica

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import org.json.JSONObject

/** WebView que sigue sonando cuando la app pasa a segundo plano o se apaga la pantalla. */
class BackgroundWebView(context: Context) : WebView(context) {
    /** Android cerró el proceso del reproductor (pasa a veces con la pantalla apagada): avisamos para rearmarlo */
    var onGone: (() -> Unit)? = null

    init {
        // Que Android NO baje la prioridad del reproductor cuando no se ve (pantalla apagada / app en segundo plano)
        setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false)
        webViewClient = object : android.webkit.WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                Log.w("MiMusica", "Reproductor web cerrado por Android (crash=${detail.didCrash()})")
                Handler(Looper.getMainLooper()).post { onGone?.invoke() }
                return true // sin esto, la app entera se cerraría
            }
        }
    }

    /** true = la vista no recibe toques (pasan a lo que está detrás); los controles son los de Mi Música */
    var passTouches = false
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean = if (passTouches) false else super.dispatchTouchEvent(event)
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean = if (passTouches) false else super.onTouchEvent(event)

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (visibility == View.GONE || visibility == View.INVISIBLE) return
        super.onWindowVisibilityChanged(visibility)
    }
}

/**
 * Reproductor oficial de YouTube (IFrame API) dentro de un WebView propio.
 * YouTube exige que el reproductor incrustado identifique a la app (Referer/origin);
 * se usa https://<paquete de la app>, que es lo que YouTube pide para apps.
 */
@SuppressLint("SetJavaScriptEnabled")
class YouTubeWebPlayer(context: Context, private val listener: Listener) {

    interface Listener {
        fun onYtReady()
        fun onYtState(state: Int)          // -1 sin iniciar, 0 terminó, 1 sonando, 2 pausa, 3 cargando, 5 en cola
        fun onYtProgress(ms: Long)
        fun onYtDuration(ms: Long)
        fun onYtError(code: Int)
    }

    private val main = Handler(Looper.getMainLooper())
    private val origin = "https://${context.packageName}"
    var ready = false
        private set
    /** Último error de JavaScript (para diagnosticar si el reproductor no carga). */
    var lastConsoleError: String? = null
        private set

    val webView: WebView = BackgroundWebView(context).apply {
        passTouches = true
        isClickable = false; isLongClickable = false; isFocusable = false; isHapticFeedbackEnabled = false
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    lastConsoleError = m.message()
                    Log.w("MiMusica-YT", m.message())
                }
                return true
            }
        }
        addJavascriptInterface(Bridge(), "Android")
    }

    init { reload() }

    /** Carga (o recarga) la página del reproductor. */
    fun reload() {
        ready = false
        val html = """
            <!doctype html><html><head>
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              html,body{margin:0;height:100%;background:transparent;overflow:hidden}
              #wrap{position:absolute;top:0;left:0;right:0;bottom:0;border-radius:18px;overflow:hidden;background:#000}
              #p{width:100%;height:100%}
              #shield{position:absolute;top:0;left:0;right:0;bottom:0;z-index:9;background:transparent}
            </style>
            </head><body><div id="wrap"><div id="p"></div><div id="shield"></div></div>
            <script>
              var player = null, pending = null, lastSent = -1;
              function onYouTubeIframeAPIReady() {
                player = new YT.Player('p', {
                  width: '100%', height: '100%',
                  playerVars: { autoplay: 1, controls: 0, rel: 0, playsinline: 1, iv_load_policy: 3, fs: 0, cc_load_policy: 0,
                                disablekb: 1, enablejsapi: 1, origin: ${JSONObject.quote(origin)} },
                  events: {
                    onReady: function () {
                      try { player.unloadModule('captions'); player.unloadModule('cc'); } catch (e) {}
                      Android.ready();
                      if (pending) { player.loadVideoById(pending); pending = null; }
                    },
                    onStateChange: function (e) {
                      Android.state(e.data);
                      if (e.data === 1) { try { player.unloadModule('captions'); player.unloadModule('cc'); } catch (x) {} }
                      if (e.data === 1) Android.duration(player.getDuration() || 0);
                    },
                    onError: function (e) { Android.error(e.data); }
                  }
                });
                setInterval(function () {
                  if (!player || !player.getCurrentTime) return;
                  var t = Math.floor(player.getCurrentTime() * 1000);
                  if (t !== lastSent) { lastSent = t; Android.progress(t); }
                }, 1000);
              }
              function load(id) { if (player && player.loadVideoById) player.loadVideoById(id); else pending = id; }
              function play() { if (player && player.playVideo) player.playVideo(); }
              function pause() { if (player && player.pauseVideo) player.pauseVideo(); }
              function seek(s) { if (player && player.seekTo) player.seekTo(s, true); }
            </script>
            <script src="https://www.youtube.com/iframe_api"></script>
            </body></html>
        """.trimIndent()
        webView.loadDataWithBaseURL("$origin/", html, "text/html", "utf-8", null)
    }

    fun load(videoId: String) = js("load(${JSONObject.quote(videoId)})")
    fun play() = js("play()")
    fun pause() = js("pause()")
    fun seek(ms: Long) = js("seek(${ms / 1000.0})")

    private fun js(code: String) = webView.evaluateJavascript(code, null)

    private inner class Bridge {
        @JavascriptInterface fun ready() { main.post { this@YouTubeWebPlayer.ready = true; listener.onYtReady() } }
        @JavascriptInterface fun state(s: Int) { main.post { listener.onYtState(s) } }
        @JavascriptInterface fun progress(ms: Double) { main.post { listener.onYtProgress(ms.toLong()) } }
        @JavascriptInterface fun duration(sec: Double) { main.post { listener.onYtDuration((sec * 1000).toLong()) } }
        @JavascriptInterface fun error(code: Int) { main.post { listener.onYtError(code) } }
    }
}
