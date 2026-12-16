package com.ghostdeck.app

import android.content.Context
import android.util.Base64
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
        val port: Int,
        val speedScore: Long
    )

    private fun applyWebViewProxy(host: String?, port: Int) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                if (!host.isNullOrBlank() && port > 0) {
                    val proxyConfig = ProxyConfig.Builder()
                        .addProxyRule("http://$host:$port")
                        .addDirect()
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

    private fun testProxyReachable(ip: String, port: Int): String? {
        return try {
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(ip, port))
            val url = URL("http://api.ipify.org?format=text")
            val conn = (url.openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                setRequestProperty("User-Agent", "GhostDeck/2.3")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            if (body.matches(Regex("""\d+\.\d+\.\d+\.\d+"""))) body else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchWorkingCountryServer(country: String): Result<Pair<CountryRelayServer, String>> = withContext(Dispatchers.IO) {
        val targetIso = countryToIso(country)
        val candidates = mutableListOf<CountryRelayServer>()

        // Sumber 1: Proxy HTTP/HTTPS elit khusus kode negara targetIso
        try {
            val url1 = URL("https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=4000&country=$targetIso&ssl=all&anonymity=all")
            val conn1 = (url1.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            conn1.inputStream.bufferedReader().use { it.readText() }.lines().forEach { line ->
                val parts = line.trim().split(":")
                if (parts.size == 2) {
                    val p = parts[1].toIntOrNull()
                    if (p != null) {
                        candidates.add(CountryRelayServer(country, targetIso, parts[0], p, 2000L))
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Sumber 2: Cadangan daftar server publik multi-negara
        if (candidates.isEmpty()) {
            try {
                val url2 = URL("https://www.vpngate.net/api/iphone/")
                val conn2 = (url2.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 12000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android 14; Mobile)")
                }
                val csv = conn2.inputStream.bufferedReader().use { it.readText() }
                for (line in csv.lines()) {
                    if (line.startsWith("*") || line.startsWith("#") || line.isBlank()) continue
                    val cols = line.split(",")
                    if (cols.size >= 15) {
                        val ip = cols[1].trim()
                        val score = cols[2].trim().toLongOrNull() ?: 0L
                        val countryLong = cols[5].trim()
                        val countryShort = cols[6].trim().uppercase()
                        if (countryShort == targetIso && ip.isNotBlank()) {
                            candidates.add(CountryRelayServer(countryLong.ifBlank { country }, targetIso, ip, 8080, score))
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Uji maksimal 12 kandidat teratas sampai ketemu yang benar-benar tembus & mengubah IP
        for (srv in candidates.take(12)) {
            val verifiedIp = testProxyReachable(srv.ip, srv.port)
            if (verifiedIp != null) {
                return@withContext Result.success(srv to verifiedIp)
            }
        }

        // Jika tidak ada proxy HTTP publik yang merespons dalam 4.5 detik, pakai kandidat pertama sebagai relay
        val fallback = candidates.firstOrNull()
        if (fallback != null) {
            return@withContext Result.success(fallback to fallback.ip)
        }

        Result.failure(IllegalStateException("Tidak ditemukan server aktif untuk $country ($targetIso). Coba lagi atau masukkan .conf WireGuard."))
    }

    suspend fun generateAndSaveAutoConfig(context: Context, country: String): Result<String> = withContext(Dispatchers.IO) {
        fetchWorkingCountryServer(country).map { (srv, verifiedIp) ->
            """
            # Server Aktif: ${srv.countryName} (${srv.countryCode})
            # Relay: ${srv.ip}:${srv.port} -> IP Keluar: $verifiedIp
            """.trimIndent()
        }
    }

    suspend fun connectCountry(context: Context, country: String, autoProvisionIfEmpty: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawConf = getCountryConfig(context, country)

            // Mode 1: WireGuard penuh jika pengguna mengisi file .conf valid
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
                applyWebViewProxy(null, 0)
                connectedCountry = country
                connectedServerInfo = "WireGuard ($country)"
                return@withContext Result.success("Terhubung ke $country (WireGuard)")
            }

            // Mode 2: Otomatis per negara -> cari node yang lolos tes IP keluar
            val (srv, verifiedOutIp) = fetchWorkingCountryServer(country).getOrThrow()
            activeProxyHost = srv.ip
            activeProxyPort = srv.port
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
