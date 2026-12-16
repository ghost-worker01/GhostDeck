package com.ghostdeck.app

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
    val url: String
)

object WebViewPoolManager {
    private val warmTabs = mutableMapOf<String, WebView>()

    fun applyGlobalProxy(proxyUrl: String) {
        if (proxyUrl.isBlank()) return
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                val proxyConfig = ProxyConfig.Builder()
                    .addProxyRule(proxyUrl.trim())
                    .addDirect()
                    .build()
                ProxyController.getInstance().setProxyOverride(proxyConfig, { it.run() }, {})
            }
        } catch (_: Exception) {
        }
    }

    fun getOrCreateWebView(context: Context, slot: AccountSlot): WebView {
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
