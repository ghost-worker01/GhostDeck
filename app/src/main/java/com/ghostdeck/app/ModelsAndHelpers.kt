package com.ghostdeck.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AccountSlot(
    val id: String,
    val name: String,
    val url: String,
    val proxyOverride: String = "",
    val lastOpened: String = "Belum dibuka",
    val openCount: Int = 0,
    val signedIn: Boolean = false
)

data class MeetingMessage(
    val id: String,
    val sender: String,
    val targets: List<String>,
    val text: String,
    val time: String,
    val category: String = "General"
)

fun nowTime(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
fun nowDateTime(): String = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())

fun getAliveSlotProcesses(context: Context): Map<Int, Long> {
    val result = mutableMapOf<Int, Long>()
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return result
    val prefix = "${context.packageName}:slot"
    am.runningAppProcesses?.forEach { proc ->
        if (proc.processName.startsWith(prefix)) {
            val num = proc.processName.removePrefix(prefix).toIntOrNull()
            if (num != null && num in 1..10) {
                result[num] = proc.pid.toLong()
            }
        }
    }
    return result
}

fun killSlotProcess(context: Context, slotNum: Int) {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
    val targetProc = "${context.packageName}:slot$slotNum"
    am.runningAppProcesses?.forEach { proc ->
        if (proc.processName == targetProc) {
            android.os.Process.killProcess(proc.pid)
        }
    }
}

fun killAllSlotProcesses(context: Context) {
    for (i in 1..10) {
        killSlotProcess(context, i)
    }
}

fun saveSlots(context: Context, list: List<AccountSlot>) {
    val arr = JSONArray()
    list.forEach {
        arr.put(JSONObject().apply {
            put("id", it.id)
            put("name", it.name)
            put("url", it.url)
            put("proxyOverride", it.proxyOverride)
            put("lastOpened", it.lastOpened)
            put("openCount", it.openCount)
            put("signedIn", it.signedIn)
        })
    }
    context.getSharedPreferences("ghostdeck_aurora_prefs", Context.MODE_PRIVATE)
        .edit().putString("slots", arr.toString()).apply()
}

fun loadSlots(context: Context): List<AccountSlot> {
    val raw = context.getSharedPreferences("ghostdeck_aurora_prefs", Context.MODE_PRIVATE)
        .getString("slots", null) ?: return listOf(
        AccountSlot("1", "Akun 1", "https://muse.ai"),
        AccountSlot("2", "Akun 2", "https://muse.ai")
    )
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            AccountSlot(
                id = o.getString("id"),
                name = o.getString("name"),
                url = o.getString("url"),
                proxyOverride = o.optString("proxyOverride", ""),
                lastOpened = o.optString("lastOpened", "Belum dibuka"),
                openCount = o.optInt("openCount", 0),
                signedIn = o.optBoolean("signedIn", false)
            )
        }
    } catch (_: Exception) {
        listOf(AccountSlot("1", "Akun 1", "https://muse.ai"))
    }
}

fun saveMessages(context: Context, list: List<MeetingMessage>) {
    val arr = JSONArray()
    list.forEach { m ->
        arr.put(JSONObject().apply {
            put("id", m.id)
            put("sender", m.sender)
            put("targets", JSONArray(m.targets))
            put("text", m.text)
            put("time", m.time)
            put("category", m.category)
        })
    }
    context.getSharedPreferences("ghostdeck_aurora_prefs", Context.MODE_PRIVATE)
        .edit().putString("messages", arr.toString()).apply()
}

fun loadMessages(context: Context): List<MeetingMessage> {
    val raw = context.getSharedPreferences("ghostdeck_aurora_prefs", Context.MODE_PRIVATE)
        .getString("messages", null) ?: return listOf(
        MeetingMessage("1", "Owner", listOf("Akun 1"), "Workspace multi-akun siap digunakan.", nowTime(), "General")
    )
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val tArr = o.optJSONArray("targets") ?: JSONArray()
            val targets = (0 until tArr.length()).map { tArr.getString(it) }
            MeetingMessage(
                id = o.getString("id"),
                sender = o.getString("sender"),
                targets = targets,
                text = o.getString("text"),
                time = o.getString("time"),
                category = o.optString("category", "General")
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

suspend fun fetchPublicIp(proxyStr: String = ""): String = withContext(Dispatchers.IO) {
    try {
        val url = URL("https://api.ipify.org?format=json")
        val conn = if (proxyStr.isNotBlank()) {
            val clean = proxyStr.trim().removePrefix("http://").removePrefix("https://").substringAfter("@")
            val host = clean.substringBefore(":")
            val port = clean.substringAfter(":", "8080").toIntOrNull() ?: 8080
            url.openConnection(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))) as HttpURLConnection
        } else {
            url.openConnection() as HttpURLConnection
        }
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        val body = conn.inputStream.bufferedReader().readText()
        JSONObject(body).optString("ip", "Unknown")
    } catch (e: Exception) {
        "Gagal cek IP (${e.javaClass.simpleName})"
    }
}

fun openVpnSettings(context: Context) {
    val wg = context.packageManager.getLaunchIntentForPackage("com.wireguard.android")
    if (wg != null) {
        context.startActivity(wg)
    } else {
        try {
            context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        } catch (_: Exception) {
        }
    }
}

fun exportSessionLogFile(context: Context, accounts: List<AccountSlot>, currentIp: String): String {
    return try {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val file = File(dir, "ghostdeck_session_log.txt")
        val sb = StringBuilder()
        sb.appendLine("=== GHOSTDECK v2 SESSION LOG (${nowDateTime()}) ===")
        sb.appendLine("Public IP: $currentIp")
        sb.appendLine("Total Profiles: ${accounts.size}/10")
        sb.appendLine("----------------------------------------")
        accounts.forEach {
            sb.appendLine("[Slot ${it.id}] ${it.name} | URL: ${it.url} | Opens: ${it.openCount} | Last: ${it.lastOpened} | Proxy: ${it.proxyOverride.ifBlank { "Global/Direct" }}")
        }
        file.writeText(sb.toString())
        "Log tersimpan: ${file.name}"
    } catch (e: Exception) {
        "Gagal ekspor log: ${e.message}"
    }
}
