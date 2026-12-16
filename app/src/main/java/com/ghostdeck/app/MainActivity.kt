package com.ghostdeck.app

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

@Composable
fun GhostDeckApp() {
    val context = LocalContext.current
    var accounts by remember {
        mutableStateOf(
            listOf(
                AccountSlot("1", "Account 1", "https://httpbin.org/ip"),
                AccountSlot("2", "Account 2", "https://httpbin.org/ip")
            )
        )
    }
    var activeSlot by remember { mutableStateOf<AccountSlot?>(null) }
    var warmCount by remember { mutableIntStateOf(0) }
    var proxyText by remember { mutableStateOf("") }
    var showProxyDialog by remember { mutableStateOf(false) }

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
                    subtitle = if (proxyText.isBlank()) "WireGuard Ready" else proxyText,
                    modifier = Modifier.weight(1f)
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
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
                                    Text(slot.url, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                                }
                            }
                            IconButton(onClick = {
                                WebViewPoolManager.closeWarmTab(slot.id)
                                warmCount = WebViewPoolManager.getWarmCount()
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Close RAM", tint = Color.White.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val nextId = (accounts.size + 1).toString()
                    accounts = accounts + AccountSlot(nextId, "Account $nextId", "https://httpbin.org/ip")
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

    if (showProxyDialog) {
        AlertDialog(
            onDismissRequest = { showProxyDialog = false },
            title = { Text("Proxy for All Accounts") },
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
