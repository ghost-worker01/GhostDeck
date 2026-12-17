package com.ghostdeck.app
import android.provider.Settings
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image

import androidx.compose.runtime.mutableIntStateOf
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.VpnService
import android.net.Uri
import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GhostDeckFullWorkspace()
        }
    }
}

@Composable
fun GhostDeckFullWorkspace() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("ghostdeck_aurora_prefs", android.content.Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Accounts, 1=Meeting, 2=Monitor, 3=Sessions, 4=Setting
    var showNetworkScreen by remember { mutableStateOf(false) }

    var accounts by remember { mutableStateOf(loadSlots(context)) }
    var aliveProcesses by remember { mutableStateOf(getAliveSlotProcesses(context)) }
    var isGridView by remember { mutableStateOf(false) }

    var globalProxy by remember { mutableStateOf(prefs.getString("global_proxy", "") ?: "") }
    var selectedCountry by remember { mutableStateOf(prefs.getString("vpn_country", "Singapore") ?: "Singapore") }
    var currentIp by remember { mutableStateOf("Ketuk Check IP") }
    var isIndonesian by remember { mutableStateOf(prefs.getBoolean("lang_id", true)) }
    var keepAlive by remember { mutableStateOf(prefs.getBoolean("keep_alive", true)) }
    var notifEnabled by remember { mutableStateOf(prefs.getBoolean("notif_on", true)) }
    var themeIndex by remember { mutableIntStateOf(prefs.getInt("theme_idx", 0)) }

    var messages by remember { mutableStateOf(loadMessages(context)) }
    var categories by remember { mutableStateOf(listOf("All", "General", "Bounty", "Coding")) }
    var selectedCategory by remember { mutableStateOf("All") }

    var editingSlot by remember { mutableStateOf<AccountSlot?>(null) }
    var isAddingNew by remember { mutableStateOf(false) }
    var inputName by remember { mutableStateOf("") }
    var inputUrl by remember { mutableStateOf("") }
    var inputProxy by remember { mutableStateOf("") }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Sinkronisasi status proses RAM setiap 2 detik
    LaunchedEffect(Unit) {
        while (true) {
            aliveProcesses = getAliveSlotProcesses(context)
            delay(2000L)
        }
    }

    // 4 Tema Warna Aurora Glass Workspace
    val themes = listOf(
        Pair("Aurora Navy Gold", Brush.verticalGradient(listOf(Color(0xFF071426), Color(0xFF0B1D36), Color(0xFF09132B)))),
        Pair("Midnight Sapphire", Brush.verticalGradient(listOf(Color(0xFF061529), Color(0xFF0D2847), Color(0xFF081020)))),
        Pair("Emerald Obsidian", Brush.verticalGradient(listOf(Color(0xFF061F24), Color(0xFF0A2E36), Color(0xFF07131A)))),
        Pair("Royal Slate Gold", Brush.verticalGradient(listOf(Color(0xFF0E172A), Color(0xFF1E293B), Color(0xFF090F1D))))
    )
    val activeTheme = themes[themeIndex % themes.size]

    fun launchIsolatedSlot(slot: AccountSlot, injectPrompt: String = "") {
        val updated = accounts.map {
            if (it.id == slot.id) {
                it.copy(
                    lastOpened = nowDateTime(),
                    openCount = it.openCount + 1,
                    signedIn = true
                )
            } else it
        }
        accounts = updated
        saveSlots(context, updated)

        val slotNum = slot.id.toIntOrNull()?.coerceIn(1, 10) ?: 1
        val targetCls = when (slotNum) {
            1 -> SlotActivity1::class.java
            2 -> SlotActivity2::class.java
            3 -> SlotActivity3::class.java
            4 -> SlotActivity4::class.java
            5 -> SlotActivity5::class.java
            6 -> SlotActivity6::class.java
            7 -> SlotActivity7::class.java
            8 -> SlotActivity8::class.java
            9 -> SlotActivity9::class.java
            else -> SlotActivity10::class.java
        }
        val intent = Intent(context, targetCls).apply {
            putExtra("SLOT_NAME", slot.name)
            putExtra("SLOT_URL", slot.url)
            putExtra("SLOT_PROXY", slot.proxyOverride.ifBlank { globalProxy })
            putExtra("INJECT_PROMPT", injectPrompt)
        }
        context.startActivity(intent)
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            if (selectedTab == 0 && !showNetworkScreen && accounts.size < 10) {
                FloatingActionButton(
                    onClick = {
                        val usedIds = accounts.mapNotNull { it.id.toIntOrNull() }.toSet()
                        val nextId = ((1..10).firstOrNull { it !in usedIds } ?: (accounts.size + 1)).toString()
                        editingSlot = AccountSlot(nextId, "Akun $nextId", "https://muse.ai")
                        isAddingNew = true
                        inputName = "Akun $nextId"
                        inputUrl = "https://muse.ai"
                        inputProxy = ""
                    },
                    containerColor = Color(0xFF162844),
                    contentColor = Color(0xFFD4AF37),
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Tambah Akun")
                }
            }
        },
        bottomBar = {
            Surface(
                color = Color(0xFF0A1628).copy(alpha = 0.96f),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val navItems = listOf(
                        Triple("Accounts", Icons.Default.AccountCircle, 0),
                        Triple("Meeting", Icons.Default.Email, 1),
                        Triple("Monitor", Icons.Default.Info, 2),
                        Triple("Sessions", Icons.Default.Refresh, 3),
                        Triple("Setting", Icons.Default.Settings, 4)
                    )
                    navItems.forEach { (label, icon, idx) ->
                        val active = selectedTab == idx
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (active) Color(0xFFD4AF37).copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    selectedTab = idx
                                    showNetworkScreen = false
                                    aliveProcesses = getAliveSlotProcesses(context)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Box {
                                Icon(
                                    icon,
                                    contentDescription = label,
                                    tint = if (active) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(20.dp)
                                )
                                if (idx == 3 && aliveProcesses.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .align(Alignment.TopEnd)
                                            .offset(x = 6.dp, y = (-4).dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFE91E63)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${aliveProcesses.size}", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Text(
                                label,
                                color = if (active) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.75f),
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(activeTheme.second)
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (showNetworkScreen) {
                NetworkSubScreen(
                    selectedCountry = selectedCountry,
                    onSelectCountry = {
                        selectedCountry = it
                        prefs.edit().putString("vpn_country", it).apply()
                    },
                    currentIp = currentIp,
                    onCheckIp = {
                        scope.launch {
                            currentIp = "Mengecek IP..."
                            currentIp = BuiltInVpnManager.verifyCurrentExitIp(context)
                        }
                    },
                    onOpenAndroidVpn = {},
                    globalProxy = globalProxy,
                    onSaveGlobalProxy = {
                        globalProxy = it
                        prefs.edit().putString("global_proxy", it).apply()
                        scope.launch {
                            currentIp = "Mengecek IP..."
                            currentIp = BuiltInVpnManager.verifyCurrentExitIp(context)
                        }
                    },
                    onBack = { showNetworkScreen = false }
                )
            } else {
                when (selectedTab) {
                    0 -> AccountsTabScreen(
                        accounts = accounts,
                        aliveProcesses = aliveProcesses,
                        globalProxy = globalProxy,
                        isGridView = isGridView,
                        onToggleGrid = { isGridView = !isGridView },
                        onOpenNetwork = { showNetworkScreen = true },
                        onOpenSlot = { launchIsolatedSlot(it) },
                        onEditSlot = { slot ->
                            editingSlot = slot
                            isAddingNew = false
                            inputName = slot.name
                            inputUrl = slot.url
                            inputProxy = slot.proxyOverride
                        },
                        onDeleteSlot = { slot ->
                            slot.id.toIntOrNull()?.let { killSlotProcess(context, it) }
                            aliveProcesses = getAliveSlotProcesses(context)
                            val updated = accounts.filter { it.id != slot.id }
                            accounts = updated
                            saveSlots(context, updated)
                        }
                    )

                    1 -> MeetingTabScreen(
                        accounts = accounts,
                        messages = messages,
                        categories = categories,
                        selectedCategory = selectedCategory,
                        onSelectCategory = { selectedCategory = it },
                        onAddCategory = { newCat ->
                            if (newCat.isNotBlank() && newCat !in categories) {
                                categories = categories + newCat.trim()
                            }
                        },
                        onSendMessage = { sender, targets, text ->
                            val msg = MeetingMessage(
                                id = System.currentTimeMillis().toString(),
                                sender = sender,
                                targets = targets,
                                text = text,
                                time = nowTime(),
                                category = if (selectedCategory == "All") "General" else selectedCategory
                            )
                            val updated = messages + msg
                            messages = updated
                            saveMessages(context, updated)
                        },
                        onOpenTargetAccount = { targetName, promptText ->
                            val found = accounts.firstOrNull {
                                it.name.replace(" ", "").equals(targetName.replace(" ", ""), ignoreCase = true)
                            } ?: accounts.firstOrNull()
                            if (found != null) launchIsolatedSlot(found, promptText)
                        }
                    )

                    2 -> MonitorTabScreen(
                        accounts = accounts,
                        warmCount = aliveProcesses.size,
                        notifEnabled = notifEnabled,
                        onToggleNotif = {
                            notifEnabled = it
                            prefs.edit().putBoolean("notif_on", it).apply()
                        },
                        onDownloadLog = {
                            statusBanner = exportSessionLogFile(context, accounts, currentIp)
                        },
                        onOpenSlot = { launchIsolatedSlot(it) }
                    )

                    3 -> SessionsTabScreen(
                        accounts = accounts,
                        aliveProcesses = aliveProcesses,
                        onFreeAllRam = {
                            killAllSlotProcesses(context)
                            aliveProcesses = emptyMap()
                            statusBanner = "Semua proses RAM dibebaskan. Cookie login tetap tersimpan."
                        },
                        onOpenSlot = { launchIsolatedSlot(it) },
                        onCloseWarm = { slotNum ->
                            killSlotProcess(context, slotNum)
                            aliveProcesses = getAliveSlotProcesses(context)
                        }
                    )

                    4 -> SettingsTabScreen(
                        isIndonesian = isIndonesian,
                        onSetIndonesian = {
                            isIndonesian = it
                            prefs.edit().putBoolean("lang_id", it).apply()
                        },
                        keepAlive = keepAlive,
                        onToggleKeepAlive = {
                            keepAlive = it
                            prefs.edit().putBoolean("keep_alive", it).apply()
                        },
                        globalProxy = globalProxy,
                        themeName = activeTheme.first,
                        onCycleTheme = {
                            themeIndex = (themeIndex + 1) % themes.size
                            prefs.edit().putInt("theme_idx", themeIndex).apply()
                        },
                        onOpenNetwork = { showNetworkScreen = true },
                        onGoAccounts = { selectedTab = 0 },
                        onCheckUpdate = {
                            statusBanner = "GhostDeck v2.0.0 Aurora • 10-Slot Multi-Process Active"
                        }
                    )
                }
            }

            if (statusBanner != null) {
                Surface(
                    color = Color(0xFF0A1628),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .clickable { statusBanner = null }
                ) {
                    Text(
                        statusBanner!!,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    if (editingSlot != null) {
        AlertDialog(
            onDismissRequest = { editingSlot = null },
            title = { Text(if (isAddingNew) "Tambah Slot Akun (${accounts.size + 1}/10)" else "Edit ${editingSlot!!.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inputName,
                        onValueChange = { inputName = it },
                        label = { Text("Nama Akun") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = inputUrl,
                        onValueChange = { inputUrl = it },
                        label = { Text("URL Target") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = inputProxy,
                        onValueChange = { inputProxy = it },
                        label = { Text("Proxy Khusus Akun (Opsional)") },
                        placeholder = { Text("http://127.0.0.1:8080") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = editingSlot!!
                    val cleanUrl = if (inputUrl.startsWith("http")) inputUrl.trim() else "https://${inputUrl.trim()}"
                    target.id.toIntOrNull()?.let { killSlotProcess(context, it) }
                    aliveProcesses = getAliveSlotProcesses(context)
                    val newSlot = target.copy(
                        name = inputName.ifBlank { target.name },
                        url = cleanUrl,
                        proxyOverride = inputProxy.trim()
                    )
                    val updated = if (isAddingNew) accounts + newSlot else accounts.map { if (it.id == target.id) newSlot else it }
                    accounts = updated
                    saveSlots(context, updated)
                    editingSlot = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { editingSlot = null }) { Text("Batal") }
            }
        )
    }
}

@Composable
fun CountryFlagIcon(country: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.45f)),
        modifier = modifier.size(width = 22.dp, height = 15.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (country) {
                "Indonesia" -> {
                    drawRect(Color(0xFFDC2626), Offset.Zero, Size(w, h / 2f))
                    drawRect(Color.White, Offset(0f, h / 2f), Size(w, h / 2f))
                }
                "Singapore" -> {
                    drawRect(Color(0xFFEF4444), Offset.Zero, Size(w, h / 2f))
                    drawRect(Color.White, Offset(0f, h / 2f), Size(w, h / 2f))
                    drawCircle(Color.White, radius = h * 0.16f, center = Offset(w * 0.24f, h * 0.25f))
                    drawCircle(Color(0xFFEF4444), radius = h * 0.13f, center = Offset(w * 0.28f, h * 0.25f))
                }
                "Japan" -> {
                    drawRect(Color.White, Offset.Zero, Size(w, h))
                    drawCircle(Color(0xFFDC2626), radius = h * 0.28f, center = Offset(w / 2f, h / 2f))
                }
                "United States" -> {
                    val stripeH = h / 7f
                    for (i in 0 until 7) {
                        drawRect(if (i % 2 == 0) Color(0xFFDC2626) else Color.White, Offset(0f, i * stripeH), Size(w, stripeH))
                    }
                    drawRect(Color(0xFF1E3A8A), Offset.Zero, Size(w * 0.45f, h * 0.55f))
                }
                "Germany" -> {
                    drawRect(Color(0xFF1E293B), Offset.Zero, Size(w, h / 3f))
                    drawRect(Color(0xFFDC2626), Offset(0f, h / 3f), Size(w, h / 3f))
                    drawRect(Color(0xFFFACC15), Offset(0f, 2f * h / 3f), Size(w, h / 3f))
                }
                "United Kingdom" -> {
                    drawRect(Color(0xFF1E3A8A), Offset.Zero, Size(w, h))
                    drawRect(Color.White, Offset(w * 0.40f, 0f), Size(w * 0.20f, h))
                    drawRect(Color.White, Offset(0f, h * 0.36f), Size(w, h * 0.28f))
                    drawRect(Color(0xFFDC2626), Offset(w * 0.44f, 0f), Size(w * 0.12f, h))
                    drawRect(Color(0xFFDC2626), Offset(0f, h * 0.42f), Size(w, h * 0.16f))
                }
                "Netherlands" -> {
                    drawRect(Color(0xFFDC2626), Offset.Zero, Size(w, h / 3f))
                    drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                    drawRect(Color(0xFF1D4ED8), Offset(0f, 2f * h / 3f), Size(w, h / 3f))
                }
                "South Korea" -> {
                    drawRect(Color.White, Offset.Zero, Size(w, h))
                    drawCircle(Color(0xFFDC2626), radius = h * 0.26f, center = Offset(w / 2f, h * 0.46f))
                    drawCircle(Color(0xFF1D4ED8), radius = h * 0.26f, center = Offset(w / 2f, h * 0.54f))
                }
                "Australia" -> {
                    drawRect(Color(0xFF1E3A8A), Offset.Zero, Size(w, h))
                    drawRect(Color.White, Offset(w * 0.18f, 0f), Size(w * 0.08f, h * 0.5f))
                    drawRect(Color.White, Offset(0f, h * 0.20f), Size(w * 0.45f, h * 0.10f))
                    drawRect(Color(0xFFDC2626), Offset(w * 0.20f, 0f), Size(w * 0.04f, h * 0.5f))
                    drawRect(Color(0xFFDC2626), Offset(0f, h * 0.22f), Size(w * 0.45f, h * 0.06f))
                    drawCircle(Color.White, radius = h * 0.07f, center = Offset(w * 0.75f, h * 0.32f))
                    drawCircle(Color.White, radius = h * 0.09f, center = Offset(w * 0.72f, h * 0.70f))
                }
                "Canada" -> {
                    drawRect(Color(0xFFDC2626), Offset.Zero, Size(w * 0.26f, h))
                    drawRect(Color.White, Offset(w * 0.26f, 0f), Size(w * 0.48f, h))
                    drawRect(Color(0xFFDC2626), Offset(w * 0.74f, 0f), Size(w * 0.26f, h))
                    drawCircle(Color(0xFFDC2626), radius = h * 0.20f, center = Offset(w / 2f, h / 2f))
                }
                "France" -> {
                    drawRect(Color(0xFF1D4ED8), Offset.Zero, Size(w / 3f, h))
                    drawRect(Color.White, Offset(w / 3f, 0f), Size(w / 3f, h))
                    drawRect(Color(0xFFDC2626), Offset(2f * w / 3f, 0f), Size(w / 3f, h))
                }
                "Hong Kong" -> {
                    drawRect(Color(0xFFDC2626), Offset.Zero, Size(w, h))
                    drawCircle(Color.White, radius = h * 0.22f, center = Offset(w / 2f, h / 2f))
                    drawCircle(Color(0xFFDC2626), radius = h * 0.08f, center = Offset(w / 2f, h / 2f))
                }
                else -> drawRect(Color(0xFF0284C7), Offset.Zero, Size(w, h))
            }
        }
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = Color.White.copy(alpha = 0.09f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun AccountsTabScreen(
    accounts: List<AccountSlot>,
    aliveProcesses: Map<Int, Long>,
    globalProxy: String,
    isGridView: Boolean,
    onToggleGrid: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenSlot: (AccountSlot) -> Unit,
    onEditSlot: (AccountSlot) -> Unit,
    onDeleteSlot: (AccountSlot) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo_ghostdeck),
                        contentDescription = "GhostDeck Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("GHOSTDECK v2", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("ALL YOUR ACCOUNTS, ONE PLACE", color = Color(0xFFE2E8F0), fontSize = 10.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    color = Color.White.copy(alpha = 0.1f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier.size(38.dp).clickable { onToggleGrid() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Menu, contentDescription = "Grid", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Surface(
                    color = Color.White.copy(alpha = 0.1f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier.size(38.dp).clickable { onOpenNetwork() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Place, contentDescription = "Network", tint = Color(0xFF60A5FA), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassCard(modifier = Modifier.weight(1f)) {
                Text("${accounts.size}/10", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Accounts", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
            }
            GlassCard(modifier = Modifier.weight(1f)) {
                Text("${aliveProcesses.size} RAM", color = Color(0xFF60A5FA), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Warm Tabs", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
            }
            GlassCard(modifier = Modifier.weight(1f).clickable { onOpenNetwork() }) {
                Text(if (globalProxy.isBlank()) "DIRECT" else "PROXY", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Jaringan", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text("ACCOUNT LIST (KETUK UNTUK MASUK)", color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isGridView) {
                items(accounts.chunked(2)) { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { slot ->
                            val isWarm = aliveProcesses.containsKey(slot.id.toIntOrNull())
                            GlassCard(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenSlot(slot) }
                            ) {
                                Text(slot.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    if (isWarm) "● Working" else "● Ready",
                                    color = if (isWarm) Color(0xFF4ADE80) else Color(0xFFD8B4FE),
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            } else {
                items(accounts, key = { it.id }) { slot ->
                    val isWarm = aliveProcesses.containsKey(slot.id.toIntOrNull())
                    Surface(
                        color = Color.White.copy(alpha = 0.09f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, if (isWarm) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSlot(slot) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(slot.id, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(slot.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text(
                                        text = if (isWarm) "● Working" else if (slot.signedIn) "● Active, last ${slot.lastOpened}" else "○ Tap to sign in",
                                        color = if (isWarm) Color(0xFF4ADE80) else Color(0xFFD8B4FE),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.08f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier.size(36.dp).clickable { onEditSlot(slot) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color(0xFFD8B4FE), modifier = Modifier.size(16.dp))
                                    }
                                }
                                Surface(
                                    color = Color.White.copy(alpha = 0.08f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                    modifier = Modifier.size(36.dp).clickable { onDeleteSlot(slot) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Close, contentDescription = "Delete", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text("GHOSTDECK v2 • AURORA GLASS WORKSPACE", color = Color(0xFFCBD5E1), fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun MeetingTabScreen(
    accounts: List<AccountSlot>,
    messages: List<MeetingMessage>,
    categories: List<String>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    onAddCategory: (String) -> Unit,
    onSendMessage: (String, List<String>, String) -> Unit,
    onOpenTargetAccount: (String, String) -> Unit
) {
    var messageInput by remember { mutableStateOf("") }
    var showAddCatDialog by remember { mutableStateOf(false) }
    var newCatText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Text("MEETING", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("REGISTERED AGENT CHAT • DYNAMIC CATEGORIES", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showAddCatDialog = true },
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
            ) {
                Text("+ Add Category", color = Color.White, fontSize = 12.sp)
            }
            categories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(cat, color = Color.White, fontSize = 12.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val filtered = if (selectedCategory == "All") messages else messages.filter { it.category == selectedCategory }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { msg ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = if (msg.targets.isEmpty()) msg.sender else "${msg.sender} → ${msg.targets.joinToString(", ")}",
                            color = Color(0xFFD8B4FE),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(msg.time, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(msg.text, color = Color.White, fontSize = 14.sp)
                    if (msg.targets.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = {
                                    val cleanPrompt = msg.text.replace(Regex("@\\S+"), "").trim()
                                    onOpenTargetAccount(msg.targets.first(), cleanPrompt)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                            ) {
                                Text("Open Chat ↗", color = Color.White, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("@Owner").plus(accounts.map { "@${it.name.replace(" ", "")}" }).forEach { tag ->
                    Surface(
                        color = Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable {
                            messageInput = if (messageInput.isBlank()) "$tag " else "$messageInput $tag "
                        }
                    ) {
                        Text(tag, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = messageInput,
                    onValueChange = { messageInput = it },
                    placeholder = { Text("Message or @mention Agent...", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                IconButton(
                    onClick = {
                        if (messageInput.isNotBlank()) {
                            val mentions = accounts.filter {
                                messageInput.contains("@${it.name.replace(" ", "")}", ignoreCase = true)
                            }.map { it.name }
                            onSendMessage("Owner", mentions, messageInput.trim())
                            messageInput = ""
                        }
                    },
                    modifier = Modifier.clip(CircleShape).background(Color.White)
                ) {
                    Icon(Icons.Default.ArrowForward, contentDescription = "Send", tint = Color(0xFFD4AF37))
                }
            }
        }
    }

    if (showAddCatDialog) {
        AlertDialog(
            onDismissRequest = { showAddCatDialog = false },
            title = { Text("Kategori Baru") },
            text = { OutlinedTextField(value = newCatText, onValueChange = { newCatText = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    onAddCategory(newCatText)
                    newCatText = ""
                    showAddCatDialog = false
                }) { Text("Tambah") }
            }
        )
    }
}

@Composable
fun MonitorTabScreen(
    accounts: List<AccountSlot>,
    warmCount: Int,
    notifEnabled: Boolean,
    onToggleNotif: (Boolean) -> Unit,
    onDownloadLog: () -> Unit,
    onOpenSlot: (AccountSlot) -> Unit
) {
    val signedInCount = accounts.count { it.signedIn }
    val totalOpens = accounts.sumOf { it.openCount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("MONITOR", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("ACCOUNTS LINKED ON THIS DEVICE", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Session Summary", color = Color.White, fontWeight = FontWeight.Bold)
                Text("$totalOpens sessions", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassCard(modifier = Modifier.weight(1f)) {
                    Text("${accounts.size} Accounts", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Profiles", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                }
                GlassCard(modifier = Modifier.weight(1f)) {
                    Text("$signedInCount/10", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Signed in", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassCard(modifier = Modifier.weight(1f)) {
                    Text("$warmCount Warm", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Warm Tabs", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                }
                GlassCard(modifier = Modifier.weight(1f)) {
                    Text("${totalOpens}x", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Total Opens", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Account message notifications", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Alert when a new message arrives in a warm tab", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
                Switch(checked = notifEnabled, onCheckedChange = onToggleNotif)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth().clickable { onDownloadLog() }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Download Log", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Export session history from all accounts", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
                Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color.White)
            }
        }

        accounts.forEach { slot ->
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(slot.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Last opened: ${slot.lastOpened}", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                    Text(
                        if (slot.signedIn) "Signed in" else "Idle",
                        color = if (slot.signedIn) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onOpenSlot(slot) }, modifier = Modifier.weight(1f)) {
                        Text("Refresh", color = Color.White, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { onOpenSlot(slot) }, modifier = Modifier.weight(1f)) {
                        Text("Diagnostics", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SessionsTabScreen(
    accounts: List<AccountSlot>,
    aliveProcesses: Map<Int, Long>,
    onFreeAllRam: () -> Unit,
    onOpenSlot: (AccountSlot) -> Unit,
    onCloseWarm: (Int) -> Unit
) {
    val warmAccounts = accounts.filter { aliveProcesses.containsKey(it.id.toIntOrNull()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("SESSIONS", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("WARM TABS & LOGIN COOKIES", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Active Tabs in RAM • LIVE", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("${warmAccounts.size} WebView processes open", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                }
                OutlinedButton(onClick = onFreeAllRam) {
                    Text("Free", color = Color.White)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Closing a RAM tab releases WebView memory without deleting the account's isolated login cookies.",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            warmAccounts.forEach { slot ->
                val slotNum = slot.id.toIntOrNull() ?: 1
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(slot.name, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Warm in RAM • PID ${aliveProcesses[slotNum]}", color = Color(0xFF4ADE80), fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { onOpenSlot(slot) }) { Text("Open", color = Color.White, fontSize = 12.sp) }
                        IconButton(onClick = { onCloseWarm(slotNum) }) {
                            Icon(Icons.Default.Close, contentDescription = "Release", tint = Color.White)
                        }
                    }
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Saved Login Cookies (${accounts.size} isolated profiles)", color = Color.White, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            accounts.forEach { slot ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { onOpenSlot(slot) },
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(slot.name, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("${slot.openCount}x opened • ${slot.lastOpened}", color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                    }
                    Text("Process :slot${slot.id}", color = Color(0xFFD8B4FE), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun SettingsTabScreen(
    isIndonesian: Boolean,
    onSetIndonesian: (Boolean) -> Unit,
    keepAlive: Boolean,
    onToggleKeepAlive: (Boolean) -> Unit,
    globalProxy: String,
    themeName: String,
    onCycleTheme: () -> Unit,
    onOpenNetwork: () -> Unit,
    onGoAccounts: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("SETTINGS", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("APPEARANCE, WALLPAPER, AND THEME", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {}, modifier = Modifier.weight(1f), border = BorderStroke(1.2.dp, Color(0xFFD4AF37)),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF162844),
                            contentColor = Color(0xFFD4AF37)
                        )) {
                Text("Language", color = Color(0xFFD4AF37), fontSize = 11.sp)
            }
            OutlinedButton(onClick = onGoAccounts, modifier = Modifier.weight(1f)) {
                Text("Accounts", color = Color.White, fontSize = 11.sp)
            }
            OutlinedButton(onClick = onCycleTheme, modifier = Modifier.weight(1f)) {
                Text("Theme", color = Color.White, fontSize = 11.sp)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth().clickable { onCycleTheme() }) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Active Theme", color = Color.White, fontWeight = FontWeight.Bold)
                Text(themeName, color = Color(0xFFD8B4FE), fontSize = 12.sp)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("LANGUAGE", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSetIndonesian(true) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (isIndonesian) Color.White else Color.White.copy(alpha = 0.1f))
                ) {
                    Text("Bahasa Indonesia", color = if (isIndonesian) Color(0xFF0A1628) else Color.White, fontSize = 12.sp)
                }
                Button(
                    onClick = { onSetIndonesian(false) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (!isIndonesian) Color.White else Color.White.copy(alpha = 0.1f))
                ) {
                    Text("English", color = if (!isIndonesian) Color(0xFF0A1628) else Color.White, fontSize = 12.sp)
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keep Agents Alive", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Helps Android keep warm tabs open in the background.", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
                Switch(checked = keepAlive, onCheckedChange = onToggleKeepAlive)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("NETWORK", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth().clickable { onOpenNetwork() }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Country VPN & IP Check", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Pick a country & connect WireGuard VPN", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                    }
                    Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color.White)
                }
                Row(modifier = Modifier.fillMaxWidth().clickable { onOpenNetwork() }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Proxy for All Accounts", color = Color.White, fontWeight = FontWeight.Bold)
                        Text(if (globalProxy.isBlank()) "Not configured" else globalProxy, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                    }
                    Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color.White)
                }
                Row(modifier = Modifier.fillMaxWidth().clickable { onGoAccounts() }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Proxy per Account", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Configure manual proxy per Agent via Edit icon", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                    }
                    Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color.White)
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth().clickable { onCheckUpdate() }) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("In-App Update", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("GhostDeck v2.0.0 Aurora Build", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
                Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color.White)
            }
        }
    }
}

@Composable
fun NetworkSubScreen(
    selectedCountry: String,
    onSelectCountry: (String) -> Unit,
    currentIp: String,
    onCheckIp: () -> Unit,
    onOpenAndroidVpn: () -> Unit,
    globalProxy: String,
    onSaveGlobalProxy: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var proxyInput by remember { mutableStateOf(globalProxy) }
    var vpnConnectedTo by remember { mutableStateOf(BuiltInVpnManager.connectedCountry) }
    var vpnStatusMsg by remember { mutableStateOf<String?>(null) }
    var isConnecting by remember { mutableStateOf(false) }
    var isGeneratingAuto by remember { mutableStateOf(false) }
    var showConfDialog by remember { mutableStateOf(false) }
    var confTextInput by remember { mutableStateOf("") }
    var configVersion by remember { mutableIntStateOf(0) }

    val countries = listOf(
        "Singapore", "Japan", "United States", "Germany",
        "United Kingdom", "Netherlands", "South Korea", "Australia",
        "Canada", "France", "Hong Kong", "Indonesia"
    )

    fun startBuiltInConnect() {
        isConnecting = true
        vpnStatusMsg = "Menghubungkan ke $selectedCountry..."
        scope.launch {
            val res = BuiltInVpnManager.connectCountry(context, selectedCountry, autoProvisionIfEmpty = true)
            isConnecting = false
            res.onSuccess {
                configVersion++
                vpnConnectedTo = selectedCountry
                vpnStatusMsg = "VPN Internal Aktif: $selectedCountry"
                onCheckIp()
            }.onFailure { err ->
                vpnConnectedTo = null
                vpnStatusMsg = "Gagal: ${err.localizedMessage ?: "Periksa koneksi / profil .conf"}"
            }
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startBuiltInConnect()
        } else {
            vpnStatusMsg = "Izin VPN ditolak oleh sistem Android"
        }
    }

    val confFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                if (text.contains("[Interface]") && text.contains("[Peer]")) {
                    BuiltInVpnManager.saveCountryConfig(context, selectedCountry, text)
                    configVersion++
                    vpnStatusMsg = "File .conf disimpan untuk $selectedCountry! Ketuk Connect VPN."
                } else {
                    vpnStatusMsg = "File bukan konfigurasi WireGuard (.conf) yang valid"
                }
            } catch (e: Exception) {
                vpnStatusMsg = "Gagal membaca file: ${e.message}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(onClick = onBack) {
            Text("< Back", color = Color.White)
        }
        Text("NETWORK", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("BUILT-IN WIREGUARD VPN, IP CHECK & PROXY", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            val isThisConnected = vpnConnectedTo == selectedCountry
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Built-in Country VPN", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        text = if (vpnConnectedTo != null) "● Connected: $vpnConnectedTo (${BuiltInVpnManager.connectedServerInfo ?: ""})" else "○ VPN Disconnected",
                        color = if (vpnConnectedTo != null) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text("IP: $currentIp", color = Color(0xFF60A5FA), fontSize = 13.sp)
                }
                OutlinedButton(onClick = { confFilePickerLauncher.launch("*/*") }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Import .conf", color = Color.White, fontSize = 11.sp, maxLines = 1, softWrap = false)
                }
            }

            if (vpnStatusMsg != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(vpnStatusMsg!!, color = Color(0xFFD8B4FE), fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.height(10.dp))

            val hasSelectedConf = remember(selectedCountry, configVersion) {
                BuiltInVpnManager.hasCountryConfig(context, selectedCountry)
            }

            countries.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { country ->
                        val active = selectedCountry == country
                        val hasConf = remember(country, configVersion) {
                            BuiltInVpnManager.hasCountryConfig(context, country)
                        }
                        Button(
                            onClick = { onSelectCountry(country) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) Color(0xFF162844) else Color.White.copy(alpha = 0.08f)
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CountryFlagIcon(country = country)
                                Text(
                                    text = if (hasConf) "✓ $country" else country,
                                    color = if (active) Color(0xFFD4AF37) else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isThisConnected) {
                Button(
                    onClick = {
                        scope.launch {
                            BuiltInVpnManager.disconnect(context)
                            vpnConnectedTo = null
                            vpnStatusMsg = "VPN Diputuskan"
                            onCheckIp()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CountryFlagIcon(country = selectedCountry)
                        Text("Putuskan • $selectedCountry", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            } else {
                Button(
                    onClick = {
                        val prepIntent = VpnService.prepare(context)
                        if (prepIntent != null) {
                            vpnPermissionLauncher.launch(prepIntent)
                        } else {
                            startBuiltInConnect()
                        }
                    },
                    enabled = !isConnecting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF162844))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CountryFlagIcon(country = selectedCountry)
                        Text(
                            text = if (isConnecting) "Connecting..." else if (hasSelectedConf) "Connect VPN • $selectedCountry" else "Auto-Connect VPN • $selectedCountry",
                            color = Color(0xFFD4AF37),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    try {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {}
                },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, Color(0xFFD4AF37)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0xFF162844),
                    contentColor = Color(0xFFD4AF37)
                )
            ) {
                Text(
                    "VPN Android (Setelan HP)",
                    color = Color(0xFFD4AF37),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCheckIp, modifier = Modifier.weight(1f)) {
                    Text("Check Current IP", color = Color.White, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        confTextInput = BuiltInVpnManager.getCountryConfig(context, selectedCountry)
                        showConfDialog = true
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Setup / Edit .conf", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Proxy for All Accounts", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                "Format: host:port, http://host:port, socks5://host:port, or http://user:pass@host:port.",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = proxyInput,
                onValueChange = { proxyInput = it },
                placeholder = { Text("http://127.0.0.1:8080") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onCheckIp() }, modifier = Modifier.weight(1f)) {
                    Text("Test Proxy IP", color = Color.White, fontSize = 12.sp)
                }
                Button(
                    onClick = { onSaveGlobalProxy(proxyInput.trim()) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF162844))
                ) {
                    Text("Save", color = Color(0xFF0A1628), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showConfDialog) {
        AlertDialog(
            onDismissRequest = { showConfDialog = false },
            title = { Text("Konfigurasi WireGuard ($selectedCountry)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pilih 1 dari 3 cara konfigurasi untuk $selectedCountry:", fontSize = 12.sp)

                    // Opsi 1: Otomatis
                    Button(
                        onClick = {
                            isGeneratingAuto = true
                            scope.launch {
                                val res = BuiltInVpnManager.generateAndSaveAutoConfig(context, selectedCountry)
                                isGeneratingAuto = false
                                res.onSuccess { generated ->
                                    confTextInput = generated
                                    configVersion++
                                    vpnStatusMsg = "Profil otomatis $selectedCountry berhasil dibuat!"
                                }.onFailure { err ->
                                    vpnStatusMsg = "Auto-generate gagal: ${err.localizedMessage}"
                                }
                            }
                        },
                        enabled = !isGeneratingAuto,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isGeneratingAuto) "Membuat Profil Otomatis..." else "1. Auto-Generate .conf (Otomatis)")
                    }

                    // Opsi 2: Pilih File dari HP
                    OutlinedButton(
                        onClick = {
                            showConfDialog = false
                            confFilePickerLauncher.launch("*/*")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("2. Pilih File .conf dari HP")
                    }

                    // Opsi 3: Tempel Manual
                    Text("3. Atau tempel isi .conf manual:", fontSize = 11.sp)
                    OutlinedTextField(
                        value = confTextInput,
                        onValueChange = { confTextInput = it },
                        placeholder = { Text("[Interface]\nPrivateKey = ...\n[Peer]\nPublicKey = ...") },
                        modifier = Modifier.fillMaxWidth().height(145.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (confTextInput.isNotBlank()) {
                        BuiltInVpnManager.saveCountryConfig(context, selectedCountry, confTextInput)
                        configVersion++
                        vpnStatusMsg = "Profil $selectedCountry disimpan. Ketuk Connect VPN sekarang."
                    }
                    showConfDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { showConfDialog = false }) { Text("Batal") }
            }
        )
    }
}
