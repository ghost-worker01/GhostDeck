package com.ghostdeck.app

import android.content.Context
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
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

    suspend fun connectCountry(context: Context, country: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawConf = getCountryConfig(context, country)
            if (rawConf.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Profil .conf untuk $country belum diisi."))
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
