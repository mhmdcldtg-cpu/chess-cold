package com.local.chessbridge

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebViewAssetLoader

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.mediaPlaybackRequiresUserGesture = false

            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    val url = request.url
                    if (url.host == "appassets.androidplatform.net") {
                        val response = assetLoader.shouldInterceptRequest(url) ?: return null
                        val status = response.statusCode
                        if (status !in 100..599) return response

                        val headers = (response.responseHeaders ?: emptyMap()).toMutableMap()
                        headers["Access-Control-Allow-Origin"] = "*"
                        headers["Access-Control-Allow-Methods"] = "GET, OPTIONS"
                        headers["Access-Control-Allow-Headers"] = "*"
                        headers["Cross-Origin-Resource-Policy"] = "cross-origin"

                        val path = url.path.orEmpty()
                        val mimeType = when {
                            path.endsWith(".wasm", ignoreCase = true) -> "application/wasm"
                            path.endsWith(".js", ignoreCase = true) -> "application/javascript"
                            else -> response.mimeType ?: "application/octet-stream"
                        }

                        return WebResourceResponse(
                            mimeType,
                            response.encoding ?: "utf-8",
                            status,
                            response.reasonPhrase?.ifBlank { "OK" } ?: "OK",
                            headers,
                            response.data
                        )
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    if (url.contains("chess.com")) {
                        try {
                            val script = assets.open("chess-bridge.user.js")
                                .bufferedReader()
                                .use { it.readText() }
                            view.evaluateJavascript(script, null)
                        } catch (_: Exception) {
                        }
                    }
                }
            }

            loadUrl("https://www.chess.com")
        }

        setContentView(webView)
    }
}
