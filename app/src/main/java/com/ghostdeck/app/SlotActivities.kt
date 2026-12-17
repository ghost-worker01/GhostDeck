package com.ghostdeck.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature

abstract class BaseSlotActivity(private val slotNumber: Int) : ComponentActivity() {
    companion object {
        private var cachedWebView: WebView? = null
        private var loadedUrl: String = ""
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                WebView.setDataDirectorySuffix("isolated_slot_$slotNumber")
            } catch (_: Exception) {
            }
        }

        val slotName = intent.getStringExtra("SLOT_NAME") ?: "Akun $slotNumber"
        val slotUrl = intent.getStringExtra("SLOT_URL") ?: "https://muse.ai"
        val rawSlotProxy = intent.getStringExtra("SLOT_PROXY") ?: ""
        val autoCountryProxy = getSharedPreferences("ghostdeck_prefs", android.content.Context.MODE_PRIVATE)
            .getString("auto_country_proxy", "") ?: ""
        val proxyUrl = if (rawSlotProxy.isNotBlank()) rawSlotProxy else autoCountryProxy
        if (proxyUrl.isNotBlank()) {
            val cleanProxy = proxyUrl.trim()
                .removePrefix("http://")
                .removePrefix("https://")
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                val cfg = ProxyConfig.Builder()
                    .addProxyRule("http://$cleanProxy")
                    .build()
                val latch = java.util.concurrent.CountDownLatch(1)
                ProxyController.getInstance().setProxyOverride(
                    cfg,
                    java.util.concurrent.Executors.newSingleThreadExecutor()
                ) {
                    latch.countDown()
                }
                try {
                    latch.await(3, java.util.concurrent.TimeUnit.SECONDS)
                } catch (_: Exception) {}
            }
        }
        val injectPrompt = intent.getStringExtra("INJECT_PROMPT") ?: ""

        applySlotProxy(proxyUrl)

        setContent {
            var wvRef by remember { mutableStateOf<WebView?>(null) }

            BackHandler {
                if (wvRef?.canGoBack() == true) {
                    wvRef?.goBack()
                } else {
                    returnToMainDeck()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF18191A))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val wv = if (cachedWebView != null && loadedUrl == slotUrl) {
                            cachedWebView!!
                        } else {
                            cachedWebView?.destroy()
                            loadedUrl = slotUrl
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = false
                                    setSupportZoom(false)
                                    builtInZoomControls = false
                                    displayZoomControls = false
                                    javaScriptCanOpenWindowsAutomatically = true
                                    setSupportMultipleWindows(false)
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    userAgentString = settings.userAgentString
                                        .replace("; wv", "")
                                        .replace("Version/4.0 ", "")
                                }
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val target = request?.url?.toString() ?: return false
                                        return !(target.startsWith("http://") || target.startsWith("https://"))
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        CookieManager.getInstance().flush()
                                        if (injectPrompt.isNotBlank()) {
                                            val safeText = injectPrompt.replace("'", "\\'")
                                            view?.evaluateJavascript(
                                                "(function(){var el=document.querySelector('textarea,input[type=\"text\"]');if(el){el.focus();el.value='$safeText';el.dispatchEvent(new Event('input',{bubbles:true}));}})();",
                                                null
                                            )
                                        }
                                    }
                                }

                                webChromeClient = WebChromeClient()
                                loadUrl(slotUrl)
                            }.also { cachedWebView = it }
                        }

                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wvRef = wv
                        wv
                    }
                )

                Surface(
                    color = Color(0xFF1C1C1E).copy(alpha = 0.88f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 12.dp, end = 12.dp)
                        .clickable { returnToMainDeck() }
                ) {
                    Text(
                        text = "‹ $slotName",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }

    private fun returnToMainDeck() {
        CookieManager.getInstance().flush()
        val backIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(backIntent)
    }

    private fun applySlotProxy(proxyUrl: String) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                if (proxyUrl.isBlank()) {
                    ProxyController.getInstance().clearProxyOverride({ it.run() }, {})
                } else {
                    val raw = proxyUrl.trim()
                    val rule = if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("socks5://")) {
                        raw
                    } else {
                        "http://$raw"
                    }
                    val config = ProxyConfig.Builder()
                        .addProxyRule(rule)
                                                .build()
                    ProxyController.getInstance().setProxyOverride(config, { it.run() }, {})
                }
            }
        } catch (_: Exception) {
        }
    }
}

class SlotActivity1 : BaseSlotActivity(1)
class SlotActivity2 : BaseSlotActivity(2)
class SlotActivity3 : BaseSlotActivity(3)
class SlotActivity4 : BaseSlotActivity(4)
class SlotActivity5 : BaseSlotActivity(5)
class SlotActivity6 : BaseSlotActivity(6)
class SlotActivity7 : BaseSlotActivity(7)
class SlotActivity8 : BaseSlotActivity(8)
class SlotActivity9 : BaseSlotActivity(9)
class SlotActivity10 : BaseSlotActivity(10)
