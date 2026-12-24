package com.local.chessbridge

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            allowFileAccess = true
        }

        webView.webChromeClient = WebChromeClient()

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                if (url.contains("chess.com")) {
                    val engineCode = runCatching {
                        assets.open("stockfish.js").bufferedReader().use { it.readText() }
                    }.getOrNull()

                    val script = assets.open("chess-bridge.user.js")
                        .bufferedReader()
                        .use { it.readText() }

                    if (engineCode != null) {
                        val quoted = JSONObject.quote(engineCode)
                        view.evaluateJavascript("window.__STOCKFISH_CODE__ = $quoted;", null)
                    }
                    view.evaluateJavascript(script, null)
                }
            }
        }

        webView.loadUrl("https://www.chess.com")
        setContentView(webView)
    }
}
