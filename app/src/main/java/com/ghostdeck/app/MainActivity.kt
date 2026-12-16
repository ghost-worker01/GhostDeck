package com.ghostdeck.app

import android.os.Bundle
import android.view.ViewGroup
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
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0D1128))) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("GHOSTDECK • ${activeSlot!!.name}", color = Color.White, fontWeight = FontWeight.Bold)
                TextButton(onClick = { activeSlot = null }) {
                    Text("Minimize to RAM", color = Color(0xFFCE93D8))
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebViewPoolManager.getOrCreateWebView(ctx, activeSlot!!).apply {
                        (parent as? ViewGroup)?.removeView(this)
                    }
                }
            )
        }
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    val nextId = (accounts.size + 1).toString()
                    accounts = accounts + AccountSlot(nextId, "Account $nextId", "https://httpbin.org/ip")
                },
                containerColor = Color.White,
                contentColor = Color.Black,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Account")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(auroraBrush)
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("GHOSTDECK", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("ALL YOUR ACCOUNTS, ONE PLACE", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassStatCard("${accounts.size}/10", "Accounts", Modifier.weight(1f))
                GlassStatCard("$warmCount RAM", "Warm Tabs", Modifier.weight(1f))
                GlassStatCard(
                    if (proxyText.isBlank()) "DIRECT" else "PROXY",
                    "Jaringan",
                    Modifier.weight(1f).clickable { showProxyDialog = true }
                )
            }

            Spacer(Modifier.height(20.dp))
            Text("GHOST ACCOUNT LIST", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(accounts) { slot ->
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.fillMaxWidth().clickable {
                            WebViewPoolManager.getOrCreateWebView(context, slot)
                            warmCount = WebViewPoolManager.getWarmCount()
                            activeSlot = slot
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("G", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(slot.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text("• Tap to launch isolated session", color = Color(0xFF80CBC4), fontSize = 12.sp)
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
