package com.ghostdeck.app

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature

data class AccountSlot(
    val id: String,
    val name: String,
    val url: String = "https://httpbin.org/ip"
)

object WebViewPoolManager {
    private val warmTabs = mutableMapOf<String, WebView>()
    private var activeSuffix: String? = null

    fun applyGlobalProxy(proxyUrl: String, onDone: () -> Unit = {}) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        if (proxyUrl.isBlank()) {
            ProxyController.getInstance().clearProxyOverride({ it.run() }, onDone)
            return
        }
        val config = ProxyConfig.Builder()
            .addProxyRule(proxyUrl)
            .addDirect()
            .build()
        ProxyController.getInstance().setProxyOverride(config, { it.run() }, onDone)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(context: Context, slot: AccountSlot): WebView {
        if (activeSuffix == null) {
            try {
                WebView.setDataDirectorySuffix("ghost_session_${slot.id}")
                activeSuffix = slot.id
            } catch (_: Exception) { }
        }

        return warmTabs.getOrPut(slot.id) {
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                loadUrl(slot.url)
            }
        }
    }

    fun getWarmCount(): Int = warmTabs.size

    fun closeWarmTab(slotId: String) {
        warmTabs.remove(slotId)?.destroy()
    }
}
