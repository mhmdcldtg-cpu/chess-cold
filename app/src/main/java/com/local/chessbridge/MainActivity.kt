package com.local.chessbridge

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val prefs by lazy { getSharedPreferences("cb_userscripts", Context.MODE_PRIVATE) }

    inner class NativeBridge {
        @JavascriptInterface
        fun getScriptsJson(): String {
            return prefs.getString("scripts", "[]") ?: "[]"
        }

        @JavascriptInterface
        fun saveScriptsJson(json: String) {
            prefs.edit().putString("scripts", json).apply()
        }

        @JavascriptInterface
        fun gmGetValue(key: String, defaultVal: String): String {
            return prefs.getString("gm_$key", defaultVal) ?: defaultVal
        }

        @JavascriptInterface
        fun gmSetValue(key: String, value: String) {
            prefs.edit().putString("gm_$key", value).apply()
        }

        @JavascriptInterface
        fun gmFetch(urlStr: String, method: String, body: String): String {
            return try {
                val conn = URL(urlStr).openConnection() as HttpURLConnection
                conn.requestMethod = if (method.isBlank()) "GET" else method.uppercase()
                conn.connectTimeout = 7000
                conn.readTimeout = 7000
                if (body.isNotEmpty() && conn.requestMethod != "GET") {
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                JSONObject().put("status", code).put("responseText", text).toString()
            } catch (e: Exception) {
                JSONObject().put("status", 0).put("error", e.message ?: "err").put("responseText", "").toString()
            }
        }

        @JavascriptInterface
        fun getStockfishJs(): String {
            return try {
                assets.open("stockfish.js").bufferedReader().use { it.readText() }
            } catch (_: Exception) {
                ""
            }
        }
    }

    private fun buildGmPolyfill(): String {
        return """
          (function(){
            if (window.__cb_gm_ready) return;
            window.__cb_gm_ready = true;
            window.unsafeWindow = window;
            window.GM_addStyle = function(css){
              var s = document.createElement('style');
              s.textContent = css || '';
              (document.head || document.documentElement).appendChild(s);
              return s;
            };
            window.GM_getValue = function(k, def){
              try {
                var v = window.ChessBridgeNative.gmGetValue(String(k), '');
                return v === '' ? def : JSON.parse(v);
              } catch(_) { return def; }
            };
            window.GM_setValue = function(k, val){
              try { window.ChessBridgeNative.gmSetValue(String(k), JSON.stringify(val)); } catch(_){}
            };
            window.GM_xmlhttpRequest = function(opts){
              opts = opts || {};
              setTimeout(function(){
                try {
                  var raw = window.ChessBridgeNative.gmFetch(opts.url || '', opts.method || 'GET', opts.data || '');
                  var res = JSON.parse(raw || '{}');
                  if (res.status >= 200 && res.status < 300 && typeof opts.onload === 'function') {
                    opts.onload({ status: res.status, responseText: res.responseText || '' });
                  } else if (typeof opts.onerror === 'function') {
                    opts.onerror(res);
                  }
                } catch (e) {
                  if (typeof opts.onerror === 'function') opts.onerror(e);
                }
              }, 0);
            };
          })();
        """.trimIndent()
    }

    private fun buildManagerUiScript(): String {
        return """
          (function(){
            if (window.__cb_tm_ui) return;
            window.__cb_tm_ui = true;

            function loadScripts(){
              try { return JSON.parse(window.ChessBridgeNative.getScriptsJson() || '[]'); } catch(_) { return []; }
            }
            function saveScripts(arr){
              try { window.ChessBridgeNative.saveScriptsJson(JSON.stringify(arr)); } catch(_){}
            }

            function ensureBtn(){
              if (!document.body || document.getElementById('cb-tm-btn')) return;
              var btn = document.createElement('button');
              btn.id = 'cb-tm-btn';
              btn.textContent = '📜 Скрипты';
              btn.style.cssText = 'position:fixed;bottom:14px;right:14px;z-index:2147483647;background:#111827;color:#fff;border:1px solid #374151;border-radius:999px;padding:8px 12px;font-size:12px;font-weight:600;box-shadow:0 4px 14px rgba(0,0,0,.45);';
              btn.onclick = toggleModal;
              document.body.appendChild(btn);
            }

            function toggleModal(){
              var old = document.getElementById('cb-tm-modal');
              if (old) { old.remove(); return; }
              var modal = document.createElement('div');
              modal.id = 'cb-tm-modal';
              modal.style.cssText = 'position:fixed;inset:16px;z-index:2147483647;background:#0f172a;color:#e2e8f0;border:1px solid #334155;border-radius:12px;padding:12px;display:flex;flex-direction:column;gap:8px;overflow:auto;font-family:sans-serif;font-size:12px;';

              var list = loadScripts();
              modal.innerHTML =
                '<div style="display:flex;justify-content:space-between;align-items:center;font-weight:700;font-size:14px;">' +
                '<span>Мини-Tampermonkey</span>' +
                '<button id="cb-tm-close" style="background:#334155;color:#fff;border:none;border-radius:6px;padding:4px 8px;">✕</button>' +
                '</div>' +
                '<input id="cb-tm-name" placeholder="Название скрипта" style="background:#1e293b;color:#fff;border:1px solid #334155;border-radius:6px;padding:6px;"/>' +
                '<textarea id="cb-tm-code" placeholder="Вставь сюда код .user.js" style="min-height:110px;background:#1e293b;color:#fff;border:1px solid #334155;border-radius:6px;padding:6px;font-family:monospace;"></textarea>' +
                '<button id="cb-tm-add" style="background:#2563eb;color:#fff;border:none;border-radius:6px;padding:8px;font-weight:600;">Добавить и сохранить</button>' +
                '<div id="cb-tm-list" style="display:flex;flex-direction:column;gap:6px;"></div>' +
                '<button id="cb-tm-reload" style="background:#059669;color:#fff;border:none;border-radius:6px;padding:8px;font-weight:600;">Перезагрузить страницу</button>';

              document.body.appendChild(modal);
              modal.querySelector('#cb-tm-close').onclick = function(){ modal.remove(); };
              modal.querySelector('#cb-tm-reload').onclick = function(){ location.reload(); };
              modal.querySelector('#cb-tm-add').onclick = function(){
                var name = (modal.querySelector('#cb-tm-name').value || '').trim() || ('Script ' + (list.length + 1));
                var code = modal.querySelector('#cb-tm-code').value || '';
                if (!code.trim()) return;
                list.push({ name: name, code: code, enabled: true });
                saveScripts(list);
                modal.remove();
                toggleModal();
              };

              var box = modal.querySelector('#cb-tm-list');
              list.forEach(function(item, idx){
                var row = document.createElement('div');
                row.style.cssText = 'display:flex;align-items:center;justify-content:space-between;background:#1e293b;padding:6px 8px;border-radius:6px;gap:6px;';
                var label = document.createElement('span');
                label.textContent = (item.enabled ? '✅ ' : '⏸ ') + item.name;
                label.style.cssText = 'flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;';
                var tog = document.createElement('button');
                tog.textContent = item.enabled ? 'ВЫКЛ' : 'ВКЛ';
                tog.style.cssText = 'background:#475569;color:#fff;border:none;border-radius:4px;padding:4px 6px;';
                tog.onclick = function(){ list[idx].enabled = !list[idx].enabled; saveScripts(list); modal.remove(); toggleModal(); };
                var del = document.createElement('button');
                del.textContent = '🗑';
                del.style.cssText = 'background:#991b1b;color:#fff;border:none;border-radius:4px;padding:4px 6px;';
                del.onclick = function(){ list.splice(idx, 1); saveScripts(list); modal.remove(); toggleModal(); };
                row.appendChild(label); row.appendChild(tog); row.appendChild(del);
                box.appendChild(row);
              });
            }

            ensureBtn();
            setInterval(ensureBtn, 1200);
          })();
        """.trimIndent()
    }

    private fun injectEnabledScripts(view: WebView) {
        view.evaluateJavascript(buildGmPolyfill(), null)
        view.evaluateJavascript(buildManagerUiScript(), null)

        try {
            val builtIn = assets.open("chess-bridge.user.js").bufferedReader().use { it.readText() }
            view.evaluateJavascript(builtIn, null)
        } catch (_: Exception) {}

        try {
            val arr = JSONArray(prefs.getString("scripts", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("enabled", true)) {
                    val code = obj.optString("code", "")
                    if (code.isNotBlank()) {
                        view.evaluateJavascript("try{\n$code\n}catch(e){console.error(e);}", null)
                    }
                }
            }
        } catch (_: Exception) {}
    }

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

            addJavascriptInterface(NativeBridge(), "ChessBridgeNative")
            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    val url = request.url
                    if (url.host == "appassets.androidplatform.net") {
                        return assetLoader.shouldInterceptRequest(url)
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    if (url.contains("chess.com")) {
                        injectEnabledScripts(view)
                    }
                }
            }

            loadUrl("https://www.chess.com")
        }

        setContentView(webView)
    }
}
