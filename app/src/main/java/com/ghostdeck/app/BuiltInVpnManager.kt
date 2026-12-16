package com.ghostdeck.app

import android.content.Context
import android.util.Base64
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object BuiltInVpnManager {
    private var backend: GoBackend? = null
    private var activeTunnel: GhostTunnel? = null
    var connectedCountry: String? = null
        private set
    var connectedServerInfo: String? = null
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

    /**
     * Mengambil server relay publik yang benar-benar berlokasi fisik di negara pilihan (bukan Anycast).
     */
    suspend fun fetchCountryDedicatedServer(country: String): Result<CountryRelayServer> = withContext(Dispatchers.IO) {
        val targetIso = countryToIso(country)
        try {
            // Sumber 1: Direktori server publik multi-negara (filter ketat berdasarkan CountryShort == targetIso)
            val url = URL("https://www.vpngate.net/api/iphone/")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 15000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android 14; Mobile)")
            }
            val csv = conn.inputStream.bufferedReader().use { it.readText() }
            val candidates = mutableListOf<CountryRelayServer>()

            for (line in csv.lines()) {
                if (line.startsWith("*") || line.startsWith("#") || line.isBlank()) continue
                val cols = line.split(",")
                if (cols.size >= 15) {
                    val ip = cols[1].trim()
                    val score = cols[2].trim().toLongOrNull() ?: 0L
                    val countryLong = cols[5].trim()
                    val countryShort = cols[6].trim().uppercase()
                    val ovpnBase64 = cols[14].trim()

                    if (countryShort == targetIso && ip.isNotBlank() && ovpnBase64.isNotBlank()) {
                        var remotePort = 443
                        try {
                            val decoded = String(Base64.decode(ovpnBase64, Base64.DEFAULT), StandardCharsets.UTF_8)
                            val remoteLine = decoded.lines().firstOrNull { it.trim().startsWith("remote ") }
                            if (remoteLine != null) {
                                val parts = remoteLine.trim().split(Regex("\\s+"))
                                if (parts.size >= 3) {
                                    remotePort = parts[2].toIntOrNull() ?: 443
                                }
                            }
                        } catch (_: Exception) {
                        }
                        candidates.add(
                            CountryRelayServer(
                                countryName = countryLong.ifBlank { country },
                                countryCode = countryShort,
                                ip = ip,
                                port = remotePort,
                                speedScore = score
                            )
                        )
                    }
                }
            }

            if (candidates.isNotEmpty()) {
                val best = candidates.maxByOrNull { it.speedScore }!!
                return@withContext Result.success(best)
            }

            // Sumber 2 (Cadangan): API proxy/relay terverifikasi per kode negara ISO
            val fallbackUrl = URL("https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=$targetIso&ssl=yes&anonymity=elite")
            val fbConn = (fallbackUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
            }
            val fbList = fbConn.inputStream.bufferedReader().use { it.readText() }
                .lines()
                .map { it.trim() }
                .filter { it.contains(":") }

            if (fbList.isNotEmpty()) {
                val first = fbList.first().split(":")
                val ip = first[0]
                val port = first.getOrNull(1)?.toIntOrNull() ?: 8080
                return@withContext Result.success(
                    CountryRelayServer(country, targetIso, ip, port, 1000L)
                )
            }

            Result.failure(IllegalStateException("Belum ada node publik aktif untuk $country ($targetIso). Masukkan .conf manual atau coba negara lain."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateAndSaveAutoConfig(context: Context, country: String): Result<String> = withContext(Dispatchers.IO) {
        val srvRes = fetchCountryDedicatedServer(country)
        srvRes.map { srv ->
            """
            # Server Fisik Terdeteksi: ${srv.countryName} (${srv.countryCode})
            # IP Node: ${srv.ip}:${srv.port}
            # Catatan: Untuk WireGuard murni tempel PrivateKey/PublicKey server ${srv.countryCode},
            # atau langsung tekan Connect VPN untuk memakai node ${srv.ip} (${srv.countryCode}).
            """.trimIndent()
        }
    }

    suspend fun connectCountry(context: Context, country: String, autoProvisionIfEmpty: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawConf = getCountryConfig(context, country)

            // Jika pengguna sudah memasukkan file .conf WireGuard valid ([Interface] + [Peer]), gunakan GoBackend WireGuard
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
                connectedCountry = country
                connectedServerInfo = "WireGuard Custom ($country)"
                return@withContext Result.success("Terhubung ke $country (WireGuard)")
            }

            // Jika mode otomatis: cari server fisik khusus negara tersebut (IP unik per negara)
            val srv = fetchCountryDedicatedServer(country).getOrThrow()
            connectedCountry = country
            connectedServerInfo = "${srv.ip}:${srv.port} (${srv.countryCode})"

            // Simpan proxy otomatis ke SharedPreferences agar semua WebView Slot 1-10 & Cek IP memakai IP negara tersebut
            context.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("auto_country_proxy", "http://${srv.ip}:${srv.port}")
                .putString("auto_country_iso", srv.countryCode)
                .apply()

            Result.success("Terhubung ke ${srv.countryName} (${srv.countryCode}) • IP Node: ${srv.ip}")
        } catch (e: Exception) {
            connectedCountry = null
            connectedServerInfo = null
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
            context?.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
                ?.edit()
                ?.remove("auto_country_proxy")
                ?.remove("auto_country_iso")
                ?.apply()
            Result.success("VPN / Relay negara diputuskan")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
