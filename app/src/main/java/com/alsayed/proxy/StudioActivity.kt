package com.alsayed.proxy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Midnight = Color(0xFF091421)
private val Layer = Color(0xFF142537)
private val Layer2 = Color(0xFF1B3348)
private val White = Color(0xFFF2F8FF)
private val Secondary = Color(0xFF9CB4C9)
private val Blue = Color(0xFF61C6FF)
private val Mint = Color(0xFF60E8B7)
private val Coral = Color(0xFFFF8D94)
private val Shape = RoundedCornerShape(24.dp)

class StudioActivity : ComponentActivity() {
    private lateinit var core: CoreClient
    private var tab by mutableIntStateOf(0)
    private var busy by mutableStateOf(false)
    private var connected by mutableStateOf(false)
    private var installed by mutableStateOf(false)
    private var status by mutableStateOf("Checking your connection")
    private var tcp by mutableStateOf("Not tested")
    private var udp by mutableStateOf("Not tested")
    private var ip by mutableStateOf("--")
    private var country by mutableStateOf("--")
    private var report by mutableStateOf("")
    private var hotspotMode by mutableStateOf("Unknown")
    private var entries by mutableStateOf<List<ProxyEntry>>(emptyList())
    private var form by mutableStateOf(false)
    private var editing by mutableStateOf<ProxyEntry?>(null)
    private var dialog by mutableStateOf("")
    private var confirm by mutableStateOf<(() -> Unit)?>(null)
    private val latencies = mutableStateMapOf<String, String>()
    private var returningFromWeb = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        core = CoreClient(this)
        window.statusBarColor = android.graphics.Color.rgb(9, 20, 33)
        window.navigationBarColor = android.graphics.Color.rgb(9, 20, 33)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Blue, onPrimary = Midnight, secondary = Mint,
                    background = Midnight, surface = Layer, onSurface = White,
                    onBackground = White, surfaceVariant = Layer2,
                    onSurfaceVariant = Secondary, error = Coral
                )
            ) { AppContent() }
        }
        refresh()
        loadProfiles()
        readHotspot()
    }

    private fun openWebPanel() {
        if (busy) return
        returningFromWeb = true
        startActivity(Intent(this, WebPanelActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        if (returningFromWeb && ::core.isInitialized) {
            returningFromWeb = false
            tcp = "Not tested"
            udp = "Not tested"
            ip = "--"
            country = "--"
            report = ""
            latencies.clear()
            refresh()
            loadProfiles()
            readHotspot()
        }
    }

    private fun operate(command: String, after: (() -> Unit)? = null) {
        if (busy) return
        busy = true
        core.action(command) { r ->
            busy = false
            if (r.ok) {
                if (command == "check") {
                    report = r.output
                    tcp = if (r.output.contains("TCP: PASS")) "PASS" else if (r.output.contains("TCP: FAIL")) "FAIL" else "Unknown"
                    udp = if (r.output.contains("UDP: PASS")) "PASS" else if (r.output.contains("UDP: FAIL")) "FAIL" else "Unknown"
                    ip = Regex("(?m)^ip=([^\\r\\n]+)").find(r.output)?.groupValues?.get(1) ?: "Unavailable"
                    country = Regex("(?m)^loc=([^\\r\\n]+)").find(r.output)?.groupValues?.get(1) ?: "--"
                }
                after?.invoke()
            } else dialog = if (command == "check") "Diagnostics failed: " + r.output.take(800) else r.output.take(1000)
        }
    }

    private fun refresh() {
        core.status { r ->
            installed = !r.output.contains("CORE_MISSING")
            // Preserve the ability to stop an interrupted or unhealthy route.
            val lines = r.output.lineSequence().map { it.trim() }.toSet()
            connected = r.ok && ("ACTIVE" in lines || "TRANSITION" in lines)
            val processReady = "ENGINE_RUNNING" in lines
            val hooksReady = "ROUTING_PRESENT" in lines
            status = when {
                !installed -> "Initial setup required"
                r.output.contains("TRANSITION") -> "Updating connection"
                connected && (!processReady || !hooksReady) -> "Routing active — attention required"
                connected -> "Active — connection unverified"
                r.ok -> "Ready to connect"
                else -> "Unable to verify status"
            }
        }
    }

    private fun readHotspot() {
        core.hotspotMode { result ->
            if (result.ok) {
                val mode = result.output.trim()
                hotspotMode = if (mode == "proxy" || mode == "direct") mode else "Unknown"
            }
        }
    }

    private fun changeHotspot(next: String) {
        if (busy) return
        busy = true
        core.setHotspot(next) { result ->
            busy = false
            if (result.ok) {
                readHotspot()
                refresh()
                dialog = "Hotspot mode saved: " + next
            } else dialog = "Hotspot update failed: " + result.output.take(1000)
        }
    }

    private fun loadProfiles() {
        core.profile("list") { r ->
            if (r.ok) {
                entries = r.output.lineSequence().mapNotNull { line ->
                    val p = line.split('|')
                    if (p.size == 3 && p[0].matches(Regex("[0-9a-f]{24}")))
                        ProxyEntry(p[0], p[1], p[2]) else null
                }.toList()
            }
        }
    }

    private fun actionProfile(verb: String, item: ProxyEntry) {
        if (busy) return
        busy = true
        if (verb == "test") latencies[item.id] = "Testing…"
        core.profile(verb, item.id) { result ->
            busy = false
            when (verb) {
                "test" -> {
                    val ms = Regex("LATENCY_MS=([0-9]+)").find(result.output)?.groupValues?.get(1)
                    latencies[item.id] = if (result.ok && ms != null) ms + " ms" else "Failed"
                }
                "connect" -> {
                    if (result.ok) { refresh(); dialog = "Profile applied. Run diagnostics and verify the actual app connection." }
                    else dialog = "Connection failed: " + result.output.take(1100)
                }
                "delete", "duplicate" -> {
                    if (result.ok) loadProfiles() else dialog = result.output.take(1000)
                }
            }
        }
    }

    private fun saveProfile(
        id: String, name: String, host: String, port: String, user: String, pass: String
    ) {
        val validIp = host.split('.').let { parts ->
            parts.size == 4 && parts.all {
                it.matches(Regex("(0|[1-9][0-9]{0,2})")) && (it.toIntOrNull() ?: 256) <= 255
            }
        }
        val validPort = (port.toIntOrNull() ?: 0) in 1..65535
        val validName = name.matches(Regex("[a-zA-Z0-9._ -]{1,64}"))
        val validAuth = (user.isEmpty() && pass.isEmpty()) ||
            (user.isNotEmpty() && pass.isNotEmpty() &&
             (user + pass).matches(Regex("[a-zA-Z0-9._@%+=:/-]+")))
        if (!validIp || !validPort || !validName || !validAuth) {
            dialog = "Check the IPv4, port (1–65535), profile name and SOCKS5 credentials."
            return
        }
        val raw = host + ":" + port + if (user.isEmpty()) "" else ":" + user + ":" + pass
        if (busy) return
        busy = true
        core.profile("save", id, name + "\n" + raw + "\n") { r ->
            busy = false
            if (r.ok && r.output.contains("PROFILE_SAVED")) {
                form = false
                editing = null
                loadProfiles()
            } else dialog = "Unable to save: " + r.output.take(900)
        }
    }

    private fun ask(message: String, yes: () -> Unit) {
        dialog = message
        confirm = yes
    }

    @Composable
    private fun AppContent() {
        val tabs = listOf("Home", "Profiles", "Apps", "Settings")
        val icons = listOf(Icons.Rounded.Home, Icons.Rounded.Dns, Icons.Rounded.Apps, Icons.Rounded.Settings)
        Scaffold(
            containerColor = Midnight,
            topBar = {
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 18.dp, top = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Security, null, tint = Blue, modifier = Modifier.size(35.dp))
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ALSAYED", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = White)
                        Text("PROXY MANAGER", fontSize = 10.sp, letterSpacing = 3.sp, color = Secondary)
                    }
                    IconButton(onClick = { tab = 3 }) {
                        Icon(Icons.Rounded.Settings, "Settings", tint = Secondary)
                    }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = Layer, tonalElevation = 0.dp) {
                    tabs.forEachIndexed { i, name ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i; if (i == 1) loadProfiles() },
                            icon = { Icon(icons[i], name) },
                            label = { Text(name, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Blue, selectedTextColor = White,
                                indicatorColor = Layer2, unselectedIconColor = Secondary,
                                unselectedTextColor = Secondary
                            )
                        )
                    }
                }
            }
        ) { inset ->
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.fillMaxSize().padding(inset),
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInHorizontally(tween(330)) { it / 7 })
                        .togetherWith(fadeOut(tween(160)) + slideOutHorizontally(tween(230)) { -it / 9 })
                },
                label = "Page navigation"
            ) { page ->
                when (page) {
                    0 -> HomeScreen()
                    1 -> ProfilesScreen()
                    2 -> AppsScreen()
                    else -> SettingsScreen()
                }
            }
        }

        if (dialog.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { dialog = ""; confirm = null },
                title = { Text(if (confirm != null) "Confirm action" else "ALSAYED") },
                text = { Text(dialog) },
                confirmButton = {
                    TextButton(onClick = {
                        val task = confirm
                        dialog = ""
                        confirm = null
                        task?.invoke()
                    }) { Text(if (confirm == null) "OK" else "Continue") }
                },
                dismissButton = {
                    if (confirm != null) TextButton(onClick = {
                        dialog = ""
                        confirm = null
                    }) { Text("Cancel") }
                }
            )
        }
        if (form) ProfileEditor(
            entry = editing,
            onDismiss = { form = false; editing = null },
            onSave = { name, host, port, user, pass ->
                saveProfile(editing?.id ?: "", name, host, port, user, pass)
            }
        )
    }

    @Composable
    private fun HomeScreen() {
        val tint by animateColorAsState(if (connected) Color(0xFFF59E0B) else Blue, label = "Connection color")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .clip(Shape)
                    .background(Brush.linearGradient(listOf(Color(0xFF194364), Color(0xFF102B43), Color(0xFF13293C))))
                    .padding(22.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        color = if (connected) Color(0xFF164A43) else Layer2,
                        shape = RoundedCornerShape(40.dp)
                    ) {
                        Text(
                            if (connected) "●  ACTIVE · UNVERIFIED" else if (!installed) "SETUP REQUIRED" else "○  STANDBY",
                            modifier = Modifier.padding(horizontal = 17.dp, vertical = 8.dp),
                            fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                            color = tint
                        )
                    }
                    Spacer(Modifier.height(21.dp))
                    val breathe by rememberInfiniteTransition(label = "Connected breathing").animateFloat(
                        initialValue = 0.64f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
                        label = "Breathing ring"
                    )
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(170.dp)) {
                        if (connected) Box(
                            Modifier.size(166.dp).alpha(breathe * 0.35f)
                                .border(9.dp, Mint, CircleShape)
                        )
                        Box(
                            Modifier.size(148.dp).clip(CircleShape)
                                .background(if (connected) Color(0xFF15554A) else Layer2)
                                .border(2.5.dp, tint, CircleShape)
                                .clickable(enabled = !busy && installed) {
                                    ask(if (connected) "Disconnect the active proxy?" else "Start the transparent proxy?") {
                                        operate(if (connected) "stop" else "start") { refresh() }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.PowerSettingsNew, null,
                                    tint = tint, modifier = Modifier.size(57.dp))
                                Spacer(Modifier.height(7.dp))
                                Text(if (connected) "DISCONNECT" else "CONNECT",
                                    fontWeight = FontWeight.Bold, fontSize = 10.sp,
                                    letterSpacing = 1.4.sp, color = White)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    AnimatedContent(status, label = "Status text", transitionSpec = {
                        fadeIn(tween(260)).togetherWith(fadeOut(tween(170)))
                    }) {
                        Text(it, color = White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(if (ip == "--") "Your exit IP appears after diagnostics" else ip,
                        fontSize = if (ip == "--") 12.sp else 24.sp,
                        color = if (ip == "--") Secondary else White,
                        fontWeight = FontWeight.SemiBold)
                    if (country != "--") Text("EXIT LOCATION  ·  " + country,
                        fontSize = 11.sp, color = Secondary, letterSpacing = 1.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                MetricCard("TCP", tcp, tcp == "PASS", Modifier.weight(1f))
                MetricCard("UDP / STUN", udp, udp == "PASS", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { refresh() }, modifier = Modifier.weight(1f).height(53.dp),
                    shape = RoundedCornerShape(17.dp)
                ) { Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Refresh") }
                Button(
                    onClick = { operate("check") }, enabled = !busy && installed,
                    modifier = Modifier.weight(1.35f).height(53.dp),
                    shape = RoundedCornerShape(17.dp)
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.Speed, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Diagnostics")
                }
            }
            Text("TCP/UDP checks are engine-side. DNS, IPv6 and kill-switch leaks need separate verification.",
                color = Secondary, fontSize = 11.sp, lineHeight = 16.sp)
            if (!installed) {
                Button(
                    onClick = { ask("Install the bundled ALSAYED core? Root, Android 15+ ARM64 and internet access are required.") {
                        busy = true
                        core.install { r -> busy = false; dialog = if (r.ok) "Core installed." else r.output.take(1200); refresh() }
                    } },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)
                ) { Icon(Icons.Rounded.Security, null); Spacer(Modifier.width(8.dp)); Text("Install ALSAYED core") }
            }
            ActionCard("Open Web panel", "Original ALSAYED interface • inside the app", Icons.Rounded.Dns) { openWebPanel() }
            ActionCard("Saved connections", "Manage and test your SOCKS5 profiles", Icons.Rounded.Dns) { tab = 1 }
            ActionCard("App routing", "Choose which apps use the proxy", Icons.Rounded.Apps) { tab = 2 }
            if (report.isNotEmpty()) TextButton(onClick = { dialog = report.take(4000) }) {
                Text("View detailed diagnostics")
            }
        }
    }

    @Composable
    private fun MetricCard(label: String, value: String, success: Boolean, modifier: Modifier = Modifier) {
        Card(modifier = modifier, shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Layer)) {
            Column(Modifier.padding(17.dp)) {
                Text(label, fontSize = 12.sp, color = Secondary)
                Spacer(Modifier.height(12.dp))
                AnimatedContent(value, label = label) { shown ->
                    Text(shown, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        color = if (success) Mint else White)
                }
            }
        }
    }

    @Composable
    private fun ActionCard(title: String, desc: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
        Card(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Layer)
        ) {
            Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Blue, modifier = Modifier.size(25.dp))
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp, color = White, fontWeight = FontWeight.SemiBold)
                    Text(desc, fontSize = 12.sp, color = Secondary)
                }
                Icon(Icons.Rounded.ArrowForwardIos, null, tint = Secondary,
                    modifier = Modifier.size(15.dp))
            }
        }
    }

    @Composable
    private fun ProfilesScreen() {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("CONNECTIONS", fontSize = 11.sp, letterSpacing = 2.sp, color = Blue)
                    Text("Profiles", fontSize = 28.sp, color = White, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { editing = null; form = true },
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Add")
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Save, test or connect — just like your web panel.",
                color = Secondary, fontSize = 12.sp)
            Spacer(Modifier.height(15.dp))
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Dns, null, tint = Blue, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("No saved connections", color = White, fontWeight = FontWeight.SemiBold)
                        Text("Add your first SOCKS5 profile to begin.", color = Secondary, fontSize = 12.sp)
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 25.dp)) {
                    items(entries, key = { it.id }) { item ->
                        ProfileCard(item)
                    }
                }
            }
        }
    }

    @Composable
    private fun ProfileCard(item: ProxyEntry) {
        var menu by remember { mutableStateOf(false) }
        Card(Modifier.fillMaxWidth().animateContentSize(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Layer)) {
            Column(Modifier.padding(17.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp))
                        .background(Layer2), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Dns, null, tint = Blue, modifier = Modifier.size(25.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("SOCKS5  ·  " + item.endpoint, color = Secondary, fontSize = 12.sp)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Rounded.MoreVert, "More profile actions", tint = Secondary)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                onClick = { menu = false; editing = item; form = true })
                            DropdownMenuItem(text = { Text("Duplicate") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = { menu = false; actionProfile("duplicate", item) })
                            DropdownMenuItem(text = { Text("Delete", color = Coral) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = Coral) },
                                onClick = { menu = false; ask("Delete " + item.name + "?") {
                                    actionProfile("delete", item)
                                } })
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { actionProfile("test", item) },
                        enabled = !busy, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("Test") }
                    Button(
                        onClick = { ask("Connect with " + item.name + "? This changes transparent routing.") {
                            actionProfile("connect", item)
                        } },
                        enabled = !busy, modifier = Modifier.weight(1.2f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Icon(Icons.Rounded.PowerSettingsNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("Connect") }
                }
                AnimatedVisibility(latencies[item.id] != null) {
                    Text(
                        if (latencies[item.id] == "Testing…") "Testing connection…" else
                            "Test result  ·  " + latencies[item.id],
                        modifier = Modifier.padding(top = 11.dp),
                        color = if (latencies[item.id] == "Failed") Coral else Mint,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    @Composable
    private fun AppsScreen() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)) {
            Text("APP CONTROL", color = Blue, fontSize = 11.sp, letterSpacing = 2.sp)
            Text("App routing", color = White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(13.dp))
            Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                Column(Modifier.padding(20.dp)) {
                    Icon(Icons.Rounded.Apps, null, modifier = Modifier.size(33.dp), tint = Blue)
                    Spacer(Modifier.height(14.dp))
                    Text("Choose your traffic", fontWeight = FontWeight.SemiBold,
                        fontSize = 19.sp, color = White)
                    Text("All apps, exclude selected, or route selected apps only.",
                        fontSize = 13.sp, color = Secondary)
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { startActivity(Intent(this@StudioActivity, RoutingActivity::class.java)) },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)
                    ) { Text("Manage installed apps") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("App-specific routing uses the system Root engine. Shared Android UIDs cannot be split individually.",
                color = Secondary, fontSize = 12.sp)
        }
    }

    @Composable
    private fun SettingsScreen() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text("PREFERENCES", color = Blue, fontSize = 11.sp, letterSpacing = 2.sp)
            Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            ActionCard("Open Web panel", "Use the original local web interface", Icons.Rounded.Dns) { openWebPanel() }
            ActionCard("Setup or update core", "Install verified engine components", Icons.Rounded.Security) {
                ask("Install / update core? Disconnect first. Root and internet required.") {
                    busy = true
                    core.install { r ->
                        busy = false
                        dialog = if (r.ok) "Installation finished." else r.output.take(1100)
                        refresh()
                    }
                }
            }
            Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WifiTethering, null, tint = Blue)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Hotspot sharing", color = White, fontWeight = FontWeight.SemiBold)
                            Text("Current mode: " + hotspotMode.uppercase(),
                                fontSize = 12.sp, color = Secondary)
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { ask("Use Direct hotspot mode? This can restart the active routing policy.") {
                                changeHotspot("direct")
                            } }, enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Direct") }
                        Button(
                            onClick = { ask("Use Proxy hotspot mode? This can restart the active routing policy.") {
                                changeHotspot("proxy")
                            } }, enabled = !busy,
                            modifier = Modifier.weight(1f)
                        ) { Text("Proxy") }
                    }
                }
            }
            ActionCard(getString(R.string.audit_card), getString(R.string.audit_desc), Icons.Rounded.Speed) {
                if (!busy) startActivity(Intent(this@StudioActivity, NetworkAuditActivity::class.java))
            }
            ActionCard("Detailed diagnostics", "Inspect engine operation", Icons.Rounded.Speed) {
                if (report.isNotEmpty()) dialog = report.take(4000)
                else operate("check") { dialog = report.take(4000) }
            }
            Text("Root + ARM64 + Android 15 or newer required. No VPNService.",
                fontSize = 12.sp, color = Secondary)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ProfileEditor(
        entry: ProxyEntry?,
        onDismiss: () -> Unit,
        onSave: (String, String, String, String, String) -> Unit
    ) {
        var name by remember(entry?.id) { mutableStateOf(entry?.name ?: "") }
        var host by remember(entry?.id) { mutableStateOf(entry?.endpoint?.substringBefore(':') ?: "") }
        var port by remember(entry?.id) { mutableStateOf(entry?.endpoint?.substringAfter(':', "") ?: "") }
        var username by remember(entry?.id) { mutableStateOf("") }
        var password by remember(entry?.id) { mutableStateOf("") }
        var visible by remember { mutableStateOf(false) }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = Layer,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Secondary) }
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
                Text("PROFILE EDITOR  ·  SOCKS5", color = Blue, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(5.dp))
                Text(if (entry == null) "Add proxy" else "Edit proxy",
                    fontSize = 25.sp, color = White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(19.dp))
                OutlinedTextField(value = name, onValueChange = { name = it },
                    label = { Text("Profile name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it },
                        label = { Text("Server IPv4") }, singleLine = true,
                        modifier = Modifier.weight(1.6f))
                    OutlinedTextField(value = port, onValueChange = { port = it },
                        label = { Text("Port") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.8f))
                }
                Spacer(Modifier.height(19.dp))
                Text("AUTHENTICATION  ·  OPTIONAL", fontSize = 11.sp, color = Secondary, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = username, onValueChange = { username = it },
                    label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(9.dp))
                OutlinedTextField(value = password, onValueChange = { password = it },
                    label = { Text("Password") }, singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                "Toggle password")
                        }
                    }, modifier = Modifier.fillMaxWidth())
                if (entry != null) Text("Re-enter credentials if the proxy requires authentication.",
                    fontSize = 12.sp, color = Secondary, modifier = Modifier.padding(top = 9.dp))
                Spacer(Modifier.height(21.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onSave(name.trim(), host.trim(), port.trim(), username, password) },
                        enabled = !busy, modifier = Modifier.weight(1.5f)
                    ) { Text("Save profile") }
                }
            }
        }
    }
}
