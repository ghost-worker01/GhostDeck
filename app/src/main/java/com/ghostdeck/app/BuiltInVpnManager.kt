package com.ghostdeck.app

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object BuiltInVpnManager {
    private var backend: GoBackend? = null
    private var activeTunnel: GhostTunnel? = null
    var connectedCountry: String? = null
        private set

    private class GhostTunnel(private val tunnelName: String) : Tunnel {
        override fun getName(): String = tunnelName
        override fun onStateChange(newState: Tunnel.State) {}
    }

    private fun getBackend(context: Context): GoBackend {
        return backend ?: GoBackend(context.applicationContext).also { backend = it }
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

    suspend fun generateAndSaveAutoConfig(context: Context, country: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val keyPair = KeyPair()
            val privKey = keyPair.privateKey.toBase64()
            val pubKey = keyPair.publicKey.toBase64()

            val url = URL("https://api.cloudflareclient.com/v0a2158/reg")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", "okhttp/3.12.1")
            }

            val payload = JSONObject().apply {
                put("key", pubKey)
                put("install_id", "")
                put("fcm_token", "")
                put("tos", "2024-01-01T00:00:00.000+00:00")
                put("model", "Android")
                put("type", "Android")
                put("locale", "en_US")
            }.toString()

            conn.outputStream.use { os ->
                os.write(payload.toByteArray(StandardCharsets.UTF_8))
            }

            val responseCode = conn.responseCode
            val responseBody = (if (responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""

            if (responseCode !in 200..299) {
                throw IllegalStateException("Gagal membuat profil otomatis (HTTP $responseCode)")
            }

            val json = JSONObject(responseBody)
            val configObj = json.getJSONObject("config")
            val ifaceObj = configObj.getJSONObject("interface")
            val addresses = ifaceObj.getJSONObject("addresses")
            val v4Addr = addresses.getString("v4")

            val peerObj = configObj.getJSONArray("peers").getJSONObject(0)
            val peerPubKey = peerObj.getString("public_key")
            val endpointHost = when (country) {
                "Singapore", "Indonesia", "Hong Kong" -> "162.159.192.1:2408"
                "Japan", "South Korea", "Australia" -> "162.159.193.1:2408"
                "United States", "Canada" -> "162.159.195.1:2408"
                else -> "162.159.192.5:2408"
            }

            val generatedConf = """
                [Interface]
                PrivateKey = $privKey
                Address = $v4Addr/32
                DNS = 1.1.1.1, 1.0.0.1
                MTU = 1280

                [Peer]
                PublicKey = $peerPubKey
                AllowedIPs = 0.0.0.0/0
                Endpoint = $endpointHost
                PersistentKeepalive = 25
            """.trimIndent()

            saveCountryConfig(context, country, generatedConf)
            Result.success(generatedConf)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun connectCountry(context: Context, country: String, autoProvisionIfEmpty: Boolean = true): Result<String> = withContext(Dispatchers.IO) {
        try {
            var rawConf = getCountryConfig(context, country)
            if (rawConf.isBlank()) {
                if (autoProvisionIfEmpty) {
                    val autoRes = generateAndSaveAutoConfig(context, country)
                    rawConf = autoRes.getOrThrow()
                } else {
                    return@withContext Result.failure(IllegalStateException("Profil .conf untuk $country belum diisi."))
                }
            }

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
            Result.success("Terhubung ke $country")
        } catch (e: Exception) {
            connectedCountry = null
            Result.failure(e)
        }
    }

    suspend fun disconnect(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val gb = backend
            val tunnel = activeTunnel
            if (gb != null && tunnel != null) {
                gb.setState(tunnel, Tunnel.State.DOWN, null)
            }
            activeTunnel = null
            connectedCountry = null
            Result.success("VPN diputuskan")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
