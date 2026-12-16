package com.ghostdeck.app

import android.content.Context
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

object BuiltInVpnManager {
    private var backend: GoBackend? = null
    private var activeTunnel: GhostTunnel? = null
    var connectedCountry: String? = null
        private set
    var connectedServerInfo: String? = null
        private set
    var activeProxyHost: String? = null
        private set
    var activeProxyPort: Int = 0
        private set
    var verifiedExitIp: String? = null
        private set

    private class GhostTunnel(private val tunnelName: String) : Tunnel {
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) {}
    }

    private fun getBackend(context: Context): GoBackend {
        return backend ?: GoBackend(context.applicationContext).also { backend = it }
    }

    fun countryToIso(country: String): String = when (country) {
        "Singapore" -> "SG"
        "Japan" -> "JP"
        "United States" -> "US"
        "Germany" -> "DE"
        "United Kingdom" -> "GB"
        "Netherlands" -> "NL"
        "South Korea" -> "KR"
        "Australia" -> "AU"
        "Canada" -> "CA"
        "France" -> "FR"
        "Hong Kong" -> "HK"
        "Indonesia" -> "ID"
        else -> "US"
    }

    fun saveCountryConfig(context: Context, country: String, confText: String) {
        context.getSharedPreferences("ghostdeck_wg_configs", Context.MODE_PRIVATE)
            .edit()
            .putString("conf_$country", confText.trim())
            .apply()
    }

    fun getCountryConfig(context: Context, country: String): String {
        return context.getSharedPreferences("ghostdeck_wg_configs", Context.MODE_PRIVATE)
            .getString("conf_$country", "") ?: ""
    }

    fun hasCountryConfig(context: Context, country: String): Boolean {
        return getCountryConfig(context, country).isNotBlank()
    }

    data class CountryRelayServer(
        val countryName: String,
        val countryCode: String,
        val ip: String,
        val port: Int
    )

    private fun applyWebViewProxy(host: String?, port: Int) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                if (!host.isNullOrBlank() && port > 0) {
                    val proxyConfig = ProxyConfig.Builder()
                        .addProxyRule("http://$host:$port")
                        .build()
                    ProxyController.getInstance().setProxyOverride(
                        proxyConfig,
                        Executors.newSingleThreadExecutor()
                    ) {}
                } else {
                    ProxyController.getInstance().clearProxyOverride(
                        Executors.newSingleThreadExecutor()
                    ) {}
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun getDirectIp(): String {
        return try {
            val conn = (URL("https://api.ipify.org?format=text").openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
            }
            conn.inputStream.bufferedReader().use { it.readText() }.trim()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Menguji apakah proxy mendukung HTTPS penuh dan menghasilkan IP keluar yang BUKAN IP asli SIM.
     */
    private fun testHttpsProxyReachable(ip: String, port: Int, directIp: String): String? {
        return try {
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(ip, port))
            val url = URL("https://api.ipify.org?format=text")
            val conn = (url.openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "GhostDeck/2.5")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            if (body.matches(Regex("""\d+\.\d+\.\d+\.\d+""")) && (directIp.isBlank() || body != directIp)) {
                body
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchWorkingCountryServer(country: String): Result<Pair<CountryRelayServer, String>> = withContext(Dispatchers.IO) {
        val targetIso = countryToIso(country)
        val directIp = getDirectIp()
        val candidates = mutableListOf<CountryRelayServer>()

        // Sumber 1: Proxy HTTPS/SSL khusus kode negara targetIso
        try {
            val url1 = URL("https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=$targetIso&ssl=yes&anonymity=all")
            val conn1 = (url1.openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            conn1.inputStream.bufferedReader().use { it.readText() }.lines().forEach { line ->
                val parts = line.trim().split(":")
                if (parts.size == 2) {
                    val p = parts[1].toIntOrNull()
                    if (p != null) {
                        candidates.add(CountryRelayServer(country, targetIso, parts[0], p))
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Sumber 2: Semua proxy HTTP negara targetIso jika ssl=yes sedikit
        if (candidates.size < 10) {
            try {
                val url2 = URL("https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=$targetIso&ssl=all&anonymity=all")
                val conn2 = (url2.openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                conn2.inputStream.bufferedReader().use { it.readText() }.lines().forEach { line ->
                    val parts = line.trim().split(":")
                    if (parts.size == 2) {
                        val p = parts[1].toIntOrNull()
                        if (p != null && candidates.none { it.ip == parts[0] && it.port == p }) {
                            candidates.add(CountryRelayServer(country, targetIso, parts[0], p))
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        for (srv in candidates.take(30)) {
            val verifiedIp = testHttpsProxyReachable(srv.ip, srv.port, directIp)
            if (verifiedIp != null) {
                return@withContext Result.success(srv to verifiedIp)
            }
        }

        Result.failure(IllegalStateException("Node HTTPS aktif untuk $country ($targetIso) sedang sibuk. Ketuk Connect lagi atau gunakan .conf WireGuard."))
    }

    suspend fun verifyCurrentExitIp(context: Context): String = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
        val savedAutoProxy = prefs.getString("auto_country_proxy", "") ?: ""
        val savedIso = prefs.getString("auto_country_iso", "") ?: ""
        val globalProxy = prefs.getString("global_proxy", "") ?: ""

        val host: String?
        val port: Int
        val isoTag: String

        if (!activeProxyHost.isNullOrBlank() && activeProxyPort > 0) {
            host = activeProxyHost
            port = activeProxyPort
            isoTag = connectedCountry?.let { countryToIso(it) } ?: savedIso
        } else if (savedAutoProxy.isNotBlank()) {
            val clean = savedAutoProxy.removePrefix("http://").removePrefix("https://")
            host = clean.substringBefore(":")
            port = clean.substringAfter(":", "8080").toIntOrNull() ?: 8080
            isoTag = savedIso
        } else if (globalProxy.isNotBlank()) {
            val clean = globalProxy.removePrefix("http://").removePrefix("https://").substringAfter("@")
            host = clean.substringBefore(":")
            port = clean.substringAfter(":", "8080").toIntOrNull() ?: 8080
            isoTag = ""
        } else {
            host = null
            port = 0
            isoTag = ""
        }

        val proxyObj = if (!host.isNullOrBlank() && port > 0) {
            Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
        } else {
            Proxy.NO_PROXY
        }

        val endpoints = listOf(
            "https://api.ipify.org?format=text",
            "http://api.ipify.org?format=text",
            "http://icanhazip.com"
        )
        for (ep in endpoints) {
            try {
                val conn = (URL(ep).openConnection(proxyObj) as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "GhostDeck/2.5")
                }
                val ip = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                if (ip.matches(Regex("""\d+\.\d+\.\d+\.\d+"""))) {
                    verifiedExitIp = ip
                    return@withContext if (isoTag.isNotBlank()) "$ip ($isoTag)" else ip
                }
            } catch (_: Exception) {
            }
        }

        if (!verifiedExitIp.isNullOrBlank()) {
            return@withContext if (isoTag.isNotBlank()) "${verifiedExitIp} ($isoTag)" else verifiedExitIp!!
        }
        "Gagal cek IP (Timeout)"
    }

    suspend fun generateAndSaveAutoConfig(context: Context, country: String): Result<String> = withContext(Dispatchers.IO) {
        fetchWorkingCountryServer(country).map { (srv, verifiedIp) ->
            """
            # Server Terverifikasi HTTPS: ${srv.countryName} (${srv.countryCode})
            # Node: ${srv.ip}:${srv.port} -> IP Keluar: $verifiedIp
            """.trimIndent()
        }
    }

    suspend fun connectCountry(context: Context, country: String, autoProvisionIfEmpty: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawConf = getCountryConfig(context, country)

            // Mode 1: WireGuard penuh jika file .conf valid diisi
            if (rawConf.contains("[Interface]") && rawConf.contains("[Peer]")) {
                val parsedConfig = Config.parse(ByteArrayInputStream(rawConf.toByteArray(StandardCharsets.UTF_8)))
                val gb = getBackend(context)

                activeTunnel?.let { prev ->
                    try {
                        gb.setState(prev, Tunnel.State.DOWN, null)
                    } catch (_: Exception) {
                    }
                }

                val safeName = "gd_${country.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
                val tunnel = GhostTunnel(safeName)
                gb.setState(tunnel, Tunnel.State.UP, parsedConfig)
                activeTunnel = tunnel
                activeProxyHost = null
                activeProxyPort = 0
                context.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .remove("auto_country_proxy")
                    .remove("auto_country_iso")
                    .apply()
                withContext(Dispatchers.Main) {
                    applyWebViewProxy(null, 0)
                }
                connectedCountry = country
                val outIp = verifyCurrentExitIp(context)
                connectedServerInfo = outIp
                return@withContext Result.success("Terhubung ke $country ($outIp)")
            }

            // Mode 2: Otomatis per negara (hanya memilih node yang lolos HTTPS & bukan IP SIM)
            val (srv, verifiedOutIp) = fetchWorkingCountryServer(country).getOrThrow()
            activeProxyHost = srv.ip
            activeProxyPort = srv.port
            verifiedExitIp = verifiedOutIp
            connectedCountry = country
            connectedServerInfo = "$verifiedOutIp (${srv.countryCode})"

            context.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("auto_country_proxy", "http://${srv.ip}:${srv.port}")
                .putString("auto_country_iso", srv.countryCode)
                .apply()

            withContext(Dispatchers.Main) {
                applyWebViewProxy(srv.ip, srv.port)
            }

            Result.success("Terhubung ke ${srv.countryName} (${srv.countryCode}) • IP: $verifiedOutIp")
        } catch (e: Exception) {
            connectedCountry = null
            connectedServerInfo = null
            activeProxyHost = null
            activeProxyPort = 0
            verifiedExitIp = null
            Result.failure(e)
        }
    }

    suspend fun disconnect(context: Context? = null): Result<String> = withContext(Dispatchers.IO) {
        try {
            val gb = backend
            val tunnel = activeTunnel
            if (gb != null && tunnel != null) {
                gb.setState(tunnel, Tunnel.State.DOWN, null)
            }
            activeTunnel = null
            connectedCountry = null
            connectedServerInfo = null
            activeProxyHost = null
            activeProxyPort = 0
            verifiedExitIp = null

            withContext(Dispatchers.Main) {
                applyWebViewProxy(null, 0)
            }

            context?.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
                ?.edit()
                ?.remove("auto_country_proxy")
                ?.remove("auto_country_iso")
                ?.apply()
            Result.success("Koneksi negara diputuskan")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
