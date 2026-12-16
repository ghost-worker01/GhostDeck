package com.ghostdeck.app

import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            try {
                WebView.setDataDirectorySuffix("ghostdeck_main")
            } catch (_: Exception) {
            }
        }
        setContent {
            GhostDeckApp()
        }
    }
}

fun saveSlots(context: Context, list: List<AccountSlot>) {
    val arr = JSONArray()
    list.forEach {
        val obj = JSONObject()
        obj.put("id", it.id)
        obj.put("name", it.name)
        obj.put("url", it.url)
        arr.put(obj)
    }
    context.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
        .edit().putString("slots", arr.toString()).apply()
}

fun loadSlots(context: Context): List<AccountSlot> {
    val raw = context.getSharedPreferences("ghostdeck_prefs", Context.MODE_PRIVATE)
        .getString("slots", null) ?: return listOf(
        AccountSlot("1", "Account 1", "https://httpbin.org/ip"),
        AccountSlot("2", "Account 2", "https://httpbin.org/ip")
    )
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            AccountSlot(obj.getString("id"), obj.getString("name"), obj.getString("url"))
        }
    } catch (_: Exception) {
        listOf(AccountSlot("1", "Account 1", "https://httpbin.org/ip"))
    }
}

@Composable
fun GhostDeckApp() {
    val context = LocalContext.current
    var accounts by remember { mutableStateOf(loadSlots(context)) }
    var activeSlot by remember { mutableStateOf<AccountSlot?>(null) }
    var warmCount by remember { mutableIntStateOf(WebViewPoolManager.getWarmCount()) }
    var proxyText by remember { mutableStateOf("") }
    var showProxyDialog by remember { mutableStateOf(false) }
    var editingSlot by remember { mutableStateOf<AccountSlot?>(null) }
    var isAddingNew by remember { mutableStateOf(false) }
    var inputName by remember { mutableStateOf("") }
    var inputUrl by remember { mutableStateOf("") }

    val auroraBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF7B1FA2), Color(0xFF311B92), Color(0xFF0D1128))
    )

    if (activeSlot != null) {
        BackHandler { activeSlot = null }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0D1128))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "GHOSTDECK • ${activeSlot!!.name}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { activeSlot = null }) {
                    Text("Minimize to RAM", color = Color(0xFFCE93D8))
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    WebViewPoolManager.getOrCreateWebView(context, activeSlot!!).also { wv ->
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        warmCount = WebViewPoolManager.getWarmCount()
                    }
                }
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(auroraBrush)
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GHOSTDECK",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                IconButton(onClick = { showProxyDialog = true }) {
                    Icon(Icons.Default.Shield, contentDescription = "Proxy", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassStatCard(
                    title = "$warmCount Warm RAM",
                    subtitle = "Active WebView Pool",
                    modifier = Modifier.weight(1f)
                )
                GlassStatCard(
                    title = if (proxyText.isBlank()) "Direct / VPN" else "Proxy Active",
                    subtitle = if (proxyText.isBlank()) "Tap to set proxy" else proxyText,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showProxyDialog = true }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(accounts) { slot ->
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeSlot = slot }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF9C27B0)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(slot.id, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(slot.name, color = Color.White, fontWeight = FontWeight.Bold)
                                    Text(slot.url, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1)
                                }
                            }
                            Row {
                                IconButton(onClick = {
                                    editingSlot = slot
                                    isAddingNew = false
                                    inputName = slot.name
                                    inputUrl = slot.url
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit Slot", tint = Color.White.copy(alpha = 0.8f))
                                }
                                IconButton(onClick = {
                                    WebViewPoolManager.closeWarmTab(slot.id)
                                    warmCount = WebViewPoolManager.getWarmCount()
                                    val updated = accounts.filter { it.id != slot.id }
                                    accounts = updated
                                    saveSlots(context, updated)
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Delete Slot", tint = Color.White.copy(alpha = 0.7f))
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val nextId = ((accounts.maxOfOrNull { it.id.toIntOrNull() ?: 0 } ?: 0) + 1).toString()
                    editingSlot = AccountSlot(nextId, "Account $nextId", "https://muse.ai")
                    isAddingNew = true
                    inputName = "Account $nextId"
                    inputUrl = "https://muse.ai"
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9C27B0))
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Account Slot")
            }
        }
    }

    if (editingSlot != null) {
        AlertDialog(
            onDismissRequest = { editingSlot = null },
            title = { Text(if (isAddingNew) "New Account Slot" else "Edit Account Slot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inputName,
                        onValueChange = { inputName = it },
                        label = { Text("Slot Name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = inputUrl,
                        onValueChange = { inputUrl = it },
                        label = { Text("Target URL") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = editingSlot!!
                    val cleanUrl = if (inputUrl.startsWith("http")) inputUrl.trim() else "https://${inputUrl.trim()}"
                    WebViewPoolManager.closeWarmTab(target.id)
                    warmCount = WebViewPoolManager.getWarmCount()
                    val updated = if (isAddingNew) {
                        accounts + AccountSlot(target.id, inputName.ifBlank { target.name }, cleanUrl)
                    } else {
                        accounts.map {
                            if (it.id == target.id) it.copy(name = inputName.ifBlank { it.name }, url = cleanUrl) else it
                        }
                    }
                    accounts = updated
                    saveSlots(context, updated)
                    editingSlot = null
                }) { Text("Save") }
            }
        )
    }

    if (showProxyDialog) {
        AlertDialog(
            onDismissRequest = { showProxyDialog = false },
            title = { Text("Global Proxy (HTTP/SOCKS)") },
            text = {
                OutlinedTextField(
                    value = proxyText,
                    onValueChange = { proxyText = it },
                    placeholder = { Text("http://127.0.0.1:8080") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    WebViewPoolManager.applyGlobalProxy(proxyText)
                    showProxyDialog = false
                }) { Text("Save") }
            }
        )
    }
}

@Composable
fun GlassStatCard(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Surface(
        color = Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
        }
    }
}
