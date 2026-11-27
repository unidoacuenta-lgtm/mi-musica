package com.personal.mimusica

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import org.json.JSONObject

/** Reproductor oficial de SoundCloud (widget) dentro de un WebView, controlado por su API de JavaScript. */
@SuppressLint("SetJavaScriptEnabled")
class SoundCloudPlayer(context: Context, private val listener: Listener) {

    interface Listener {
        fun onScPlaying(playing: Boolean)
        fun onScProgress(ms: Long)
        fun onScDuration(ms: Long)
        fun onScFinish()
        fun onScError(msg: String)
    }

    private val main = Handler(Looper.getMainLooper())

    val webView: WebView = BackgroundWebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        webChromeClient = WebChromeClient()
        addJavascriptInterface(Bridge(), "Android")
    }

    fun load(trackUrl: String) {
        val src = "https://w.soundcloud.com/player/?url=" +
            java.net.URLEncoder.encode(trackUrl, "UTF-8") +
            "&auto_play=true&visual=false&show_comments=false&hide_related=true"
        val html = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
            <body style="margin:0;background:transparent">
            <iframe id="sc" width="100%" height="166" frameborder="no" allow="autoplay" src=${JSONObject.quote(src)}></iframe>
            <script src="https://w.soundcloud.com/player/api.js"></script>
            <script>
              var w = null, lastP = 0;
              try {
                w = SC.Widget('sc');
                var E = SC.Widget.Events;
                w.bind(E.READY, function(){ w.play(); w.getDuration(function(d){ Android.duration(d); }); });
                w.bind(E.PLAY, function(){ Android.playing(true); w.getDuration(function(d){ Android.duration(d); }); });
                w.bind(E.PAUSE, function(){ Android.playing(false); });
                w.bind(E.PLAY_PROGRESS, function(e){
                  var now = Date.now(); if (now - lastP < 500) return; lastP = now;
                  Android.progress(e.currentPosition);
                });
                w.bind(E.FINISH, function(){ Android.finish(); });
                w.bind(E.ERROR, function(){ Android.error('SoundCloud no pudo reproducir esta canción'); });
              } catch (e) { Android.error('No se pudo cargar el reproductor de SoundCloud'); }
            </script></body></html>
        """.trimIndent()
        webView.loadDataWithBaseURL("https://mimusica.local/", html, "text/html", "utf-8", null)
    }

    fun pause() = js("w && w.pause()")
    fun resume() = js("w && w.play()")
    fun seek(ms: Long) = js("w && w.seekTo($ms)")
    fun stop() {
        js("w && w.pause()")
    }

    private fun js(code: String) = webView.evaluateJavascript(code, null)

    private inner class Bridge {
        @JavascriptInterface fun playing(p: Boolean) = main.post { listener.onScPlaying(p) }.let { }
        @JavascriptInterface fun progress(ms: Double) = main.post { listener.onScProgress(ms.toLong()) }.let { }
        @JavascriptInterface fun duration(ms: Double) = main.post { listener.onScDuration(ms.toLong()) }.let { }
        @JavascriptInterface fun finish() = main.post { listener.onScFinish() }.let { }
        @JavascriptInterface fun error(msg: String) = main.post { listener.onScError(msg) }.let { }
    }
}
