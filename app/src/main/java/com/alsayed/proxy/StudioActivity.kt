package com.alsayed.proxy

import com.alsayed.proxy.ReconnectPolicy.State as Recovery
import android.content.Intent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import android.os.PersistableBundle
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

private val Midnight: Color @Composable get() = MaterialTheme.colorScheme.background
private val Layer: Color @Composable get() = MaterialTheme.colorScheme.surface
private val Layer2: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant
private val White: Color @Composable get() = MaterialTheme.colorScheme.onSurface
private val Secondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val Blue: Color @Composable get() = MaterialTheme.colorScheme.primary
private val Mint: Color @Composable get() = MaterialTheme.colorScheme.secondary
private val Coral: Color @Composable get() = MaterialTheme.colorScheme.error
private val Amber: Color @Composable get() =
    if (MaterialTheme.colorScheme.background == LightEmerald.background) Color(0xFF94500A) else Color(0xFFFBBF65)
internal val DarkEmerald = darkColorScheme(
    primary = Color(0xFF34D399), onPrimary = Color(0xFF101319),
    secondary = Color(0xFF10B981), onSecondary = Color(0xFF101319),
    background = Color(0xFF101319), onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF1C242C), onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF26343D), onSurfaceVariant = Color(0xFFB9C7D1),
    primaryContainer = Color(0xFF133F36), onPrimaryContainer = Color(0xFF9BF4D0),
    secondaryContainer = Color(0xFF193D36), onSecondaryContainer = Color(0xFFACF3DC),
    surfaceContainer = Color(0xFF1C272D), surfaceContainerHigh = Color(0xFF253239),
    surfaceContainerHighest = Color(0xFF303E43), surfaceContainerLow = Color(0xFF182126),
    outline = Color(0xFF849792), outlineVariant = Color(0xFF334348),
    error = Color(0xFFFFA6A4)
)
internal val LightEmerald = lightColorScheme(
    primary = Color(0xFF047857), onPrimary = Color.White,
    secondary = Color(0xFF027757), onSecondary = Color.White,
    background = Color(0xFFF1F6F5), onBackground = Color(0xFF18262B),
    surface = Color.White, onSurface = Color(0xFF18262B),
    surfaceVariant = Color(0xFFE4F0E9), onSurfaceVariant = Color(0xFF455C57),
    primaryContainer = Color(0xFFCEF4E6), onPrimaryContainer = Color(0xFF00503E),
    secondaryContainer = Color(0xFFDDF4EB), onSecondaryContainer = Color(0xFF005740),
    surfaceContainer = Color(0xFFF3F8F6), surfaceContainerHigh = Color(0xFFECF4F0),
    surfaceContainerHighest = Color(0xFFE2EEE9), surfaceContainerLow = Color(0xFFF7FBF9),
    outline = Color(0xFF71867F), outlineVariant = Color(0xFFD8E5DF),
    error = Color(0xFFB42329)
)
private val Shape = RoundedCornerShape(24.dp)

class StudioActivity : ComponentActivity() {
    private lateinit var core: CoreClient
    private var tab by mutableIntStateOf(0)
    private var busy by mutableStateOf(false)
    private var rootStatus by mutableStateOf(RootStatus.initial())
    private val rootStatusUnknown get() = !vpnMode && !rootStatus.known
    private var vpnMode = false
    private val vpnSettings by lazy { VpnSettings(this) }
    private var hotspotAccess by mutableStateOf(false)
    private var hotspotDenied by mutableStateOf(false)
    private var routingRevision by mutableIntStateOf(0)
    private val legalPrefs by lazy { getSharedPreferences("legal-choices", MODE_PRIVATE) }
    private var termsState by mutableStateOf(ConsentState(0, 0, false, 0))

    private fun saveConsent(checked: Boolean, share: Boolean) {
        val first = !termsState.accepted()
        val next = termsState.save(checked, share, System.currentTimeMillis())
        legalPrefs.edit().putInt("version", ConsentState.VERSION)
            .putLong("accepted-at", next.acceptedAt)
            .putBoolean("share-selected", next.sharing)
            .putLong("sharing-changed-at", next.sharingChangedAt).apply()
        termsState = next
        if (first && resumed) resumeDashboard()
    }

    private val uiPrefs by lazy { getSharedPreferences("alsayed-ui", MODE_PRIVATE) }
    private val selectionKey = "shared_profile_id"
    private val connected get() = if (vpnMode) PhoneVpnService.profile.isNotEmpty() else rootStatus.connected
    private val vpnProfiles by lazy { VpnProfiles(applicationContext) }
    private var pendingVpn = ""
    private val consent = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingVpn
        pendingVpn = ""
        if (vpnMode && id.isNotEmpty() && result.resultCode == RESULT_OK && chosenId == id) {
            PhoneVpnService.connect(this, id)
        } else if (vpnMode) dialog = getString(R.string.vpn_denied)
    }

    private fun startVpn(id: String) {
        if (!vpnMode || connected || pendingVpn.isNotEmpty()) return
        try {
            val permission = android.net.VpnService.prepare(this)
            if (permission == null) PhoneVpnService.connect(this, id)
            else {
                pendingVpn = id
                consent.launch(permission)
            }
        } catch (_: RuntimeException) {
            pendingVpn = ""
            dialog = getString(R.string.vpn_denied)
        }
    }

    private fun changeMode(mode: String) {
        if (busy || pendingVpn.isNotEmpty() || (mode == "vpn") == vpnMode) return
        if (connected) {
            dialog = getString(R.string.mode_disconnect)
            return
        }
        fun switch() {
            if (isDestroyed || isFinishing) return
            if (connected) {
                dialog = getString(R.string.mode_disconnect)
                return
            }
            uiPrefs.edit().putString("connection_mode", mode).apply()
            recreate()
        }
        if (vpnMode) {
            // Phone routing is independent of a running hotspot.
            if (!vpnSettings.pending) { switch(); return }
            busy = true
            vpnSettings.applyPending(core) { ok ->
                busy = false
                if (!ok) android.widget.Toast.makeText(this, R.string.ar_pending_root,
                    android.widget.Toast.LENGTH_LONG).show()
                switch()
            }
            return
        }
        if (!installed) { switch(); return }
        // Capture web edits and current hotspot references while root is available.
        busy = true
        syncProfiles { reply ->
            vpnSettings.importRoot(core) { imported ->
                busy = false
                if (!reply.ok) ask(getString(R.string.shared_switch_failed)) { switch() }
                else if (!imported) ask(getString(R.string.ar_import_failed)) { switch() }
                else switch()
            }
        }
    }
    private var installed by mutableStateOf(false)
    private var allowDirect by mutableStateOf(false)
    private var autoReconnect by mutableStateOf(false)
    private var showDetails by mutableStateOf(false)
    private var canNotify by mutableStateOf(false)
    private val notificationPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {
        syncNoticePermission()
        if (hotspotState in listOf("on", "changed", "repair")) readHotspot()
    }

    private fun syncNoticePermission() {
        val allowed = if (vpnMode) getSystemService(android.app.NotificationManager::class.java)?.areNotificationsEnabled() == true
            else ReconnectService.canNotify(this)
        if (allowed != canNotify) {
            canNotify = allowed
            if (!vpnMode) ReconnectService.reconcile(this, connected)
        }
    }

    private fun requestNoticePermission(explicit: Boolean) {
        if (Build.VERSION.SDK_INT < 33 || isFinishing || isDestroyed ||
            !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("alsayed-ui", MODE_PRIVATE)
        if (!explicit && prefs.getBoolean("notice-requested", false)) return
        prefs.edit().putBoolean("notice-requested", true).apply()
        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun configureNotice(show: Boolean) {
        showDetails = show
        if (vpnMode) {
            uiPrefs.edit().putBoolean("connection-details", show).apply()
            PhoneVpnService.refreshNotice()
        } else ReconnectService.configureDetails(this, show, connected)
        if (show) {
            requestNoticePermission(true)
            readHotspot()
        } else HotspotNoticeService.dismiss(this)
    }

    private fun configureRecovery(enable: Boolean) {
        autoReconnect = enable
        ReconnectService.configure(this, enable, connected)
        if (enable) requestNoticePermission(true)
        if (!enable) refresh()
    }

    private var status by mutableIntStateOf(R.string.testing)
    private var report by mutableStateOf("")
    private var hotspotState by mutableStateOf("loading")
    private var hsDraft by mutableStateOf(mapOf("default" to "block"))
    private var hsProtected by mutableStateOf(true)
    private var hsDirty by mutableStateOf(false)
    private var hsDown by mutableStateOf(setOf<String>())
    private var hsTotal by mutableIntStateOf(0)
    private var hsClients by mutableStateOf(mapOf<String, DeviceTraffic?>())
    private var hsSaved = mapOf("default" to "block")
    private var hsSavedProtection by mutableStateOf(true)
    private var hsStale by mutableStateOf(false)
    private var hsClientUnavailable by mutableStateOf(false)
    private var vpnSupported by mutableStateOf(false)
    private var resumed by mutableStateOf(false)
    private var hsBytes = emptyMap<String, Pair<Long, Long>>()
    private var hsTime = 0L
    private var hsLoading by mutableStateOf(false)
    private var hsCheck by mutableStateOf("")
    private var hsComparison by mutableStateOf("")
    private var hsRevision = 0
    private var entries by mutableStateOf<List<ProxyEntry>>(emptyList())
    private var form by mutableStateOf(false)
    private var editing by mutableStateOf<ProxyEntry?>(null)
    private var dialog by mutableStateOf("")
    private var confirm by mutableStateOf<(() -> Unit)?>(null)
    private val manualChecks = mutableStateMapOf<String, Boolean>()
    private var returningFromWeb = false
    private var refreshPanelNotice = false
    private var appearance by mutableStateOf("system")
    private val measurements = mutableStateMapOf<String, ExitSample>()
    private var compatVisible by mutableStateOf(false)
    private var compatRunning by mutableStateOf(false)
    private var compatForInstall by mutableStateOf(false)
    private var compatReport by mutableStateOf<CompatibilityReport?>(null)
    private var setupVisible by mutableStateOf(false)
    private var setupRunning by mutableStateOf(false)
    private var setupSuccess by mutableStateOf(false)
    private var setupDetails by mutableStateOf("")
    private var setupShowDetails by mutableStateOf(false)
    private var privateWebUrl by mutableStateOf<String?>(null)

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("vpn_request", pendingVpn)
        outState.putInt("page", tab)
        if (hsDirty) {
            outState.putStringArrayList("routeMacs", ArrayList(hsDraft.keys))
            outState.putStringArrayList("routeTargets", ArrayList(hsDraft.values))
            outState.putBoolean("protect", hsProtected)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        termsState = ConsentState(legalPrefs.getInt("version", 0), legalPrefs.getLong("accepted-at", 0),
            legalPrefs.getBoolean("share-selected", false), legalPrefs.getLong("sharing-changed-at", 0))
        tab = savedInstanceState?.getInt("page")?.coerceIn(0, 2)
            ?: if (intent.action == HotspotNoticeService.OPEN) 1 else 0
        savedInstanceState?.let { saved ->
            val keys = saved.getStringArrayList("routeMacs")
            val targets = saved.getStringArrayList("routeTargets")
            if (keys != null && targets != null && keys.size == targets.size && "default" in keys) {
                hsDraft = keys.zip(targets).toMap()
                hsProtected = saved.getBoolean("protect", true)
                hsDirty = true
            }
        }
        core = CoreClient(this)
        val mode = uiPrefs.getString("connection_mode", null) ?: run {
            val first = if (uiPrefs.all.isEmpty()) "vpn" else "root"
            uiPrefs.edit().putString("connection_mode", first).apply()
            first
        }
        vpnMode = mode == "vpn"
        hotspotAccess = !vpnMode || uiPrefs.getBoolean("hotspot_authorized", false)
        if (vpnMode) {
            pendingVpn = savedInstanceState?.getString("vpn_request").orEmpty()
            installed = true
            status = R.string.exit_ready
        }
        if (!uiPrefs.contains(selectionKey)) {
            val preferred = uiPrefs.getString(if (vpnMode) "chosen_vpn" else "chosen_profile", "").orEmpty()
            val alternate = uiPrefs.getString(if (vpnMode) "chosen_profile" else "chosen_vpn", "").orEmpty()
            selectProfile(preferred.ifBlank { alternate })
        } else chosenId = uiPrefs.getString(selectionKey, "").orEmpty()
        allowDirect = ReconnectService.directAllowed(this)
        autoReconnect = ReconnectService.enabled(this)
        showDetails = ReconnectService.wantsDetails(this)
        canNotify = ReconnectService.canNotify(this)
        appearance = getSharedPreferences("alsayed-ui", MODE_PRIVATE).getString("appearance", "system")?.takeIf { it in listOf("system", "light", "dark") } ?: "system"
        setContent {
            val dark = when (appearance) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val palette = if (dark) DarkEmerald else LightEmerald
            SideEffect {
                window.statusBarColor = palette.background.toArgb()
                window.navigationBarColor = palette.surface.toArgb()
                if (Build.VERSION.SDK_INT >= 30) {
                    val mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    window.insetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
                }
            }
            MaterialTheme(colorScheme = palette) {
                if (termsState.accepted()) AppContent()
                else TermsWelcome(onAccept = ::saveConsent, onExit = { finish() })
            }
        }
    }

    private fun openWebPanel() {
        if (busy) return
        returningFromWeb = true
        startActivity(Intent(this, WebPanelActivity::class.java))
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val connectivity by lazy { getSystemService(android.net.ConnectivityManager::class.java) }
    private var defaultNetwork: android.net.Network? = null
    private var watchingHome = false
    private var eventsRegistered = false
    private var generation = 0L
    private var preferredId = ""
    private var chosenId by mutableStateOf("")
    private var statusRequest = 0L
    private var checkedSession: String? = null
    private var checkedNetwork: android.net.Network? = null
    private var checkedAt = 0L
    private var profileRequest = 0L

    private fun selectProfile(id: String) {
        chosenId = id
        uiPrefs.edit().putString(selectionKey, id).apply()
    }
    private var exitSample by mutableStateOf<ExitSample?>(null)
    private var checkingExit by mutableStateOf(false)
    private var exitFailed by mutableStateOf(false)
    private val rotationCheck = Runnable { if (watchingHome) refresh() }
    private val networkEvents = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            if (!watchingHome || network == defaultNetwork) return
            defaultNetwork = network
            refresh()
        }

        override fun onLost(network: android.net.Network) {
            if (!watchingHome || network != defaultNetwork) return
            defaultNetwork = null
            refresh()
        }
    }

    private fun clearSamples() {
        generation++
        statusRequest++
        checkedSession = null
        checkedNetwork = null
        checkedAt = 0L
        mainHandler.removeCallbacks(rotationCheck)
        exitSample = null
        checkingExit = false
        exitFailed = false
        measurements.clear()
        manualChecks.clear()
    }

    private fun enterHome() {
        if (watchingHome) return
        watchingHome = true
        if (vpnMode) { loadProfiles(); return }
        defaultNetwork = connectivity?.activeNetwork
        eventsRegistered = try {
            connectivity?.registerDefaultNetworkCallback(networkEvents, mainHandler) != null
        } catch (_: RuntimeException) {
            // Some ROMs limit callbacks. Entry and manual checks still work.
            false
        }
        loadProfiles()
        refresh(force = returningFromWeb)
    }

    private fun leaveHome() {
        if (!watchingHome) return
        watchingHome = false
        if (eventsRegistered) {
            connectivity?.unregisterNetworkCallback(networkEvents)
            eventsRegistered = false
        }
        defaultNetwork = null
        mainHandler.removeCallbacks(rotationCheck)
    }

    private fun selectTab(next: Int) {
        if (tab == next) return
        tab = next
        if (next == 0) enterHome() else {
            leaveHome()
            if (!busy) {
                if (next == 1) loadProfiles()
                readHotspot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!termsState.accepted()) {
            tab = if (intent.action == HotspotNoticeService.OPEN) 1 else 0
            return
        }
        if (intent.action == HotspotNoticeService.OPEN) {
            if (tab != 1) selectTab(1) else if (!busy) readHotspot()
            return
        }
        if (intent.action == ConnectionNotice.OPEN) {
            tab = 0
            if (watchingHome && !busy) refresh(force = false)
            else if (resumed) enterHome()
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (termsState.accepted()) resumeDashboard()
    }

    private fun resumeDashboard() {
        syncNoticePermission()
        routingRevision++
        if (returningFromWeb) refreshPanelNotice = true
        if (tab == 0) enterHome()
        else {
            refresh(force = returningFromWeb)
            readHotspot()
            if (!vpnMode || tab == 1) loadProfiles()
        }
        if (returningFromWeb) { report = ""; preferredId = "" }
        returningFromWeb = false
    }

    override fun onPause() {
        resumed = false
        leaveHome()
        super.onPause()
    }

    private fun probeExit(ticket: Long, session: String?) {
        if (!eventsRegistered) defaultNetwork = connectivity?.activeNetwork
        if (defaultNetwork == null) {
            exitFailed = true
            return
        }
        checkingExit = true
        checkedSession = session
        checkedNetwork = defaultNetwork
        profile("active-test", preferredId) { result ->
            if (ticket != generation || isDestroyed) return@profile
            checkingExit = false
            val sample = ExitSample.parse(result)?.takeIf { session == null || it.sessionKey == session }
            checkedAt = android.os.SystemClock.elapsedRealtime()
            exitSample = sample
            if (sample != null) ReconnectService.onHomeSample(sample)
            exitFailed = sample == null
            // Rotation has no Android callback when only the upstream IP changes.
            if (watchingHome) mainHandler.postDelayed(rotationCheck, 30 * 60_000L)
        }
    }

    private fun operate(command: String, after: (() -> Unit)? = null) {
        if (busy) return
        busy = true
        if (command != "check") {
            clearSamples()
            report = ""
        }
        if (command == "stop") ReconnectService.manualStop(this)
        if (command == "start") ReconnectService.beforeConnect(this)
        core.action(command) { r ->
            if (command == "start") ReconnectService.afterConnect()
            busy = false
            val stopLines = if (command == "stop") r.output.lineSequence().map { it.trim() }.toList() else emptyList()
            if (r.ok) {
                if (command == "check") report = r.output
                after?.invoke()
                if (command == "stop" && "STOP_CLEANUP_OK" !in stopLines)
                    dialog = getString(R.string.stop_cleanup_legacy)
            } else {
                if (command != "check") refresh()
                dialog = when {
                    stopLines.any { it.startsWith("STOP_CLEANUP_INCOMPLETE ") } -> getString(R.string.stop_cleanup_incomplete)
                    stopLines.any { it.startsWith("STOP_CLEANUP_UNVERIFIED ") } -> getString(R.string.stop_cleanup_unverified)
                    command == "check" -> "Diagnostics failed: " + r.output.take(800)
                    else -> r.output.take(1000)
                }
            }
        }
    }

    private fun refresh(force: Boolean = true) {
        if (vpnMode) return
        if (force) clearSamples()
        val request = ++statusRequest
        core.status { r ->
            if (request != statusRequest || isDestroyed) return@status
            rootStatus = RootStatus.observe(rootStatus, r.ok, r.output)
            installed = rootStatus.installed
            if (!rootStatus.known) {
                // An unreadable core is not a confirmed disconnect. Keep the last
                // connection state, but never display an old exit sample as live.
                status = R.string.exit_status_unknown
                if (checkedSession != null || checkingExit || exitSample != null || exitFailed) clearSamples()
                return@status
            }
            val lines = r.output.lineSequence().map { it.trim() }.toSet()
            val processReady = "ENGINE_RUNNING" in lines
            val hooksReady = "ROUTING_PRESENT" in lines
            val ready = connected && "TRANSITION" !in lines && processReady && hooksReady
            status = when {
                !installed -> R.string.exit_setup_needed
                "TRANSITION" in lines -> R.string.exit_changing
                connected && !ready -> R.string.exit_routing_unknown
                connected -> R.string.active_unverified
                r.ok -> R.string.exit_ready
                else -> R.string.exit_status_unknown
            }
            if (!connected) { preferredId = ""; report = "" }
            if (refreshPanelNotice && r.ok && !busy) {
                refreshPanelNotice = false
                ReconnectService.returnedFromPanel(this, connected)
            }
            if (connected && !busy && !isFinishing &&
                lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                if (showDetails && !canNotify) requestNoticePermission(false)
                ReconnectService.observe(this)
            }
            val session = lines.singleOrNull { it.startsWith("CORE_SESSION=") }?.substringAfter('=')
            val now = android.os.SystemClock.elapsedRealtime()
            val age = now - checkedAt
            val sameSession = ready && session != null && checkedSession == session &&
                checkedNetwork != null && checkedNetwork == connectivity?.activeNetwork
            // Only reuse a live sample for the same PID, start tick and Android network.
            val reusable = sameSession && (checkingExit ||
                (exitSample != null && age in 0 until 30 * 60_000L) ||
                (exitFailed && age in 0 until 60_000L))
            if (!reusable && (checkedSession != null || checkingExit || exitSample != null || exitFailed)) clearSamples()
            if (ready && watchingHome) {
                if (!reusable) probeExit(generation, session)
                else if (!checkingExit) {
                    mainHandler.removeCallbacks(rotationCheck)
                    mainHandler.postDelayed(rotationCheck, (30 * 60_000L - age).coerceAtLeast(1000L))
                }
            }
        }
    }

    private fun readHotspot(compare: Boolean = false) {
        if (hsLoading || isDestroyed || (vpnMode && (!hotspotAccess || tab != 1))) return
        hsLoading = true
        val revision = hsRevision
        if (compare) {
            hsCheck = ""
            hsComparison = getString(R.string.hs_loading)
        }
        core.tether(if (compare) "inspect" else "read") { result ->
            hsLoading = false
            if (isDestroyed) return@tether
            if (revision != hsRevision) {
                if (compare) hsComparison = getString(R.string.dashboard_unreadable)
                if (!busy) readHotspot()
                return@tether
            }
            val lines = result.output.lines()
            if (!result.ok || "HS_V1" !in lines || "HS_END" !in lines) {
                // Failed inventory is not a disconnect. Keep the last snapshot
                // read-only, and never show its rates as live measurements.
                hsBytes = emptyMap()
                hsClients = emptyMap()
                hsTotal = 0
                hsClientUnavailable = false
                if (compare) {
                    hsComparison = getString(R.string.dashboard_unreadable)
                    hsCheck = "Hotspot ${BuildConfig.VERSION_NAME}\nstatus=incomplete\ncore=${"HS_V1" in lines}"
                }
                if ("HS_V1" !in lines && hotspotState in listOf("loading", "legacy")) {
                    if (vpnMode && !uiPrefs.getBoolean("hotspot_authorized", false)) {
                        hotspotAccess = false
                        hotspotDenied = true
                    } else if (!vpnMode && !uiPrefs.getBoolean("hotspot_authorized", false)) {
                        hotspotState = "legacy"
                    } else hsStale = true
                } else hsStale = true
                return@tether
            }
            if (vpnMode && hotspotState == "loading" && !uiPrefs.getBoolean("hotspot_authorized", false)) loadProfiles()
            hotspotDenied = false
            if (!uiPrefs.getBoolean("hotspot_authorized", false))
                uiPrefs.edit().putBoolean("hotspot_authorized", true).apply()
            vpnSupported = "HS_VPN_SUPPORTED" in lines
            hsStale = false
            hsClientUnavailable = "HS_CLIENTS_UNAVAILABLE" in lines
            hotspotState = when {
                "HS_ON" in lines -> "on"
                "HS_OFF" in lines -> "off"
                "HS_CHANGED" in lines -> "changed"
                else -> "repair"
            }
            if (resumed && showDetails && hotspotState == "on") requestNoticePermission(false)
            if (resumed || hotspotState == "off") HotspotNoticeService.sync(this, lines)
            val routes = mutableMapOf("default" to "block")
            val clients = linkedMapOf<String, DeviceTraffic?>()
            val counts = mutableMapOf<String, Pair<Long, Long>>()
            val now = android.os.SystemClock.elapsedRealtime()
            val elapsed = (now - hsTime).coerceAtLeast(1)
            hsDown = lines.filter { it.startsWith("DOWN ") }.map { it.substringAfter(' ') }.toSet()
            for (row in lines) {
                val fields = row.split(' ')
                if (fields.size == 3 && fields[0] == "RULE") {
                    if (fields[1] in listOf("1","0")) {
                        routes["default"] = fields[2]
                        hsSavedProtection = fields[1] == "1"
                        if (!hsDirty) hsProtected = hsSavedProtection
                    } else routes[fields[1]] = fields[2]
                }
                if (fields.size != 4 || fields[0] != "CLIENT") continue
                val mac = fields[1]
                val up = fields[2].toLongOrNull()
                val down = fields[3].toLongOrNull()
                clients[mac] = null
                if (up == null || down == null) continue
                counts[mac] = up to down
                val old = hsBytes[mac]
                val valid = old != null && elapsed in 500L..15000L && up >= old.first && down >= old.second
                clients[mac] = DeviceTraffic(up, down,
                    if (valid) (up-old.first)*1000/elapsed else null,
                    if (valid) (down-old.second)*1000/elapsed else null)
            }
            hsBytes = counts
            hsTime = now
            hsClients = clients
            hsTotal = if (hsClientUnavailable) 0 else HotspotNoticeService.deviceCount(lines).coerceAtLeast(clients.size)
            if (compare) {
                val androidCount = lines.firstOrNull { it.startsWith("HS_ANDROID ") }
                    ?.substringAfter(' ')?.toIntOrNull()?.takeIf { it >= 0 }
                val source = lines.firstOrNull { it.startsWith("HS_SOURCE ") }?.substringAfter(' ')
                    ?.takeIf { it in setOf("softap", "unavailable") } ?: "unknown"
                hsComparison = if (hsClientUnavailable) getString(R.string.hs_clients_unavailable)
                    else getString(R.string.hs_compare_result, hsTotal, androidCount?.toString() ?: "—")
                val callbackError = lines.firstOrNull { it.startsWith("HS_AP_ERROR ") }
                    ?.substringAfter(' ')?.takeIf { it in setOf("context", "wifi", "callback", "registration", "event", "cleanup", "launch", "invalid") } ?: "none"
                // Allowlist only aggregate fields. Do not copy raw diagnostics.
                hsCheck = listOf("Hotspot ${BuildConfig.VERSION_NAME}", "sdk=${android.os.Build.VERSION.SDK_INT}",
                    "mode=${if (vpnMode) "vpn" else "proxy"}", "routing=$hotspotState",
                    "source=$source", "callback=$callbackError", "app=${if (hsClientUnavailable) "unknown" else hsTotal}", "identified=${clients.size}", "android=${androidCount ?: "unknown"}",
                    "saved=${(routes.keys - "default" - clients.keys).size}").joinToString("\n")
            }
            hsSaved = routes
            if (!hsDirty) hsDraft = routes
            else hsDirty = hsDraft != routes || hsProtected != hsSavedProtection
        }
    }

    private fun setTether(verb: String) {
        if (busy || !hotspotAccess) return
        if (vpnMode && verb != "stop") {
            busy = true
            syncProfiles { reply ->
                busy = false
                if (!reply.ok) {
                    dialog = getString(R.string.shared_sync_failed)
                    return@syncProfiles
                }
                val ids = reply.output.lineSequence().map { it.substringBefore('|') }.toSet()
                if (hsDraft.values.any { it.length == 24 && it !in ids }) {
                    dialog = getString(R.string.hs_missing)
                    loadProfiles()
                    return@syncProfiles
                }
                applyTether(verb)
            }
        } else applyTether(verb)
    }

    private fun applyTether(verb: String) {
        val payload = if (verb == "stop") null else buildString {
            appendLine((if (hsProtected) "1 " else "0 ") + hsDraft.getValue("default"))
            hsDraft.forEach { (mac, choice) -> if (mac != "default") appendLine("$mac $choice") }
        }
        busy = true
        hsRevision++
        core.tether(verb, payload) { result ->
            busy = false
            if ("HS_AUTO_CLEANUP" in result.output || "HS_AUTO_CHECK" in result.output) {
                ask(getString(R.string.hs_auto_check)) { openTetherSettings() }
            } else if ("HS_AUTO_UNAVAILABLE" in result.output) {
                ask(getString(R.string.hs_auto_manual)) { openTetherSettings() }
            } else if (result.ok) {
                if (verb == "stop") HotspotNoticeService.dismiss(this)
                if (verb != "stop") {
                    hsDirty = false
                    hsSaved = hsDraft
                    hsSavedProtection = hsProtected
                    if (vpnMode) vpnProfiles.rememberAssignments(hsSaved.values)
                }
                hsBytes = emptyMap()
            } else {
                dialog = getString(when {
                    "HS_INTERFACE" in result.output -> R.string.hs_interface
                    "HS_OFFLOAD" in result.output -> R.string.hs_offload
                    "HS_LEGACY" in result.output -> R.string.hs_legacy
                    "MISSING_PROFILE" in result.output -> R.string.hs_missing
                    else -> R.string.hs_failure
                })
            }
            hsRevision++
            readHotspot()
        }
    }

    private fun profile(verb: String, id: String = "", payload: String? = null, done: (CoreReply) -> Unit) {
        if (vpnMode) vpnProfiles.command(verb, id, payload, done)
        else core.profile(verb, id, payload, done)
    }

    private fun syncProfiles(done: (CoreReply) -> Unit) {
        vpnProfiles.synchronize(core) { reply, aliases, restored ->
            if (isDestroyed) return@synchronize
            aliases[chosenId]?.let { selectProfile(it) }
            if (restored) android.widget.Toast.makeText(this, R.string.shared_restored,
                android.widget.Toast.LENGTH_LONG).show()
            done(reply)
        }
    }

    private fun loadProfiles() {
        val request = ++profileRequest
        fun display(r: CoreReply) {
            if (!r.ok && vpnMode && !isDestroyed) dialog = getString(R.string.vpn_profile_failed)
            if (r.ok && request == profileRequest && !isDestroyed) {
                entries = r.output.lineSequence().mapNotNull { line ->
                    val p = line.split('|')
                    if (p.size == 4 && p[0].matches(Regex("[0-9a-f]{24}")))
                        ProxyEntry(p[0], p[1], p[2], p[3]) else null
                }.toList()
                if (chosenId.isNotBlank() && entries.none { it.id == chosenId } &&
                    (!vpnMode || uiPrefs.getBoolean("catalog_loaded", false) ||
                        uiPrefs.getString("chosen_profile", "") != chosenId)) selectProfile("")
            }
        }
        if (vpnMode && (tab != 1 || !hotspotAccess)) { profile("list-modes", done = ::display); return }
        syncProfiles { response ->
            if (response.ok) {
                uiPrefs.edit().putBoolean("catalog_loaded", true).apply()
                display(response)
            } else if (vpnMode) {
                if (tab == 1 && request == profileRequest) profile("list-modes", done = ::display)
            } else if (request == profileRequest) {
                // An unavailable core or a truncated snapshot must not clear the encrypted store.
                core.profile("list-modes") { fallback ->
                    if (fallback.ok && request == profileRequest && !isDestroyed) {
                        android.widget.Toast.makeText(this, R.string.shared_sync_failed,
                            android.widget.Toast.LENGTH_LONG).show()
                        display(fallback)
                    } else if (!isDestroyed && request == profileRequest) {
                        vpnProfiles.command("list-modes", "", null, ::display)
                    }
                }
            }
        }
    }

    private fun actionProfile(verb: String, item: ProxyEntry) {
        if (busy) return
        if (rootStatusUnknown && (verb == "connect" || verb == "delete")) {
            dialog = getString(R.string.exit_status_unknown)
            return
        }
        busy = true
        if (verb == "connect" && !vpnMode && vpnSettings.pending) {
            vpnSettings.applyPending(core) { ok ->
                busy = false
                if (isDestroyed) return@applyPending
                if (!ok) dialog = getString(R.string.ar_pending_root)
                else if (!connected && chosenId == item.id) actionProfile("connect", item)
            }
            return
        }
        if (verb == "connect" && vpnMode) {
            busy = false
            startVpn(item.id)
            return
        }
        if (verb == "connect") {
            ReconnectService.beforeConnect(this)
            clearSamples()
            report = ""
        }
        val ticket = generation
        if (verb == "test") { manualChecks[item.id] = true; measurements.remove(item.id) }
        profile(verb, item.id) { result ->
            busy = false
            when (verb) {
                "test" -> {
                    if (ticket != generation || isDestroyed) return@profile
                    val sample = ExitSample.parse(result)
                    manualChecks[item.id] = false
                    if (sample != null) measurements[item.id] = sample
                }
                "connect" -> {
                    ReconnectService.afterConnect(if (result.ok) item.id else "")
                    if (result.ok) preferredId = item.id
                    else dialog = if ("UPDATE_CORE" in result.output) getString(R.string.transport_update)
                    else "Connection failed: " + result.output.take(1100)
                    refresh()
                }
                "delete", "duplicate" -> {
                    if (result.ok) { measurements.remove(item.id); manualChecks.remove(item.id); loadProfiles() } else dialog = result.output.take(1000)
                }
            }
        }
    }

    private fun saveProfile(
        id: String, name: String, host: String, port: String, user: String, pass: String, keepAuth: Boolean, transport: String
    ) {
        val validIp = host.split('.').let { parts ->
            parts.size == 4 && parts.all {
                it.matches(Regex("(0|[1-9][0-9]{0,2})")) && (it.toIntOrNull() ?: 256) <= 255
            }
        }
        val validPort = (port.toIntOrNull() ?: 0) in 1..65535
        val validName = name.matches(Regex("[a-zA-Z0-9._ -]{1,64}"))
        val validAuth = (keepAuth && id.isNotEmpty()) || (user.isEmpty() && pass.isEmpty()) ||
            (user.isNotEmpty() && pass.isNotEmpty() &&
             (user + pass).matches(Regex("[a-zA-Z0-9._@%+=:/-]+")))
        if (!validIp || !validPort || !validName || !validAuth) {
            dialog = "Check the IPv4, port (1–65535), profile name and SOCKS5 credentials."
            return
        }
        val raw = host + ":" + port.toInt().toString() + if (keepAuth || user.isEmpty()) "" else ":" + user + ":" + pass
        if (busy) return
        busy = true
        profile("save", id, name + "\n" + raw + "\n" + (if (keepAuth) "keep-auth" else "") + "\n" + transport + "\n") { r ->
            busy = false
            if (r.ok && r.output.contains("PROFILE_SAVED")) {
                form = false
                editing = null
                if (id.isEmpty()) r.output.lineSequence().firstOrNull { it.startsWith("PROFILE_SAVED ") }
                    ?.substringAfter(' ')?.takeIf { it.matches(Regex("[0-9a-f]{24}")) }?.let { selectProfile(it) }
                measurements.remove(id)
                manualChecks.remove(id)
                loadProfiles()
                if (connected) refresh()
            } else dialog = "Unable to save: " + r.output.take(900)
        }
    }

    private fun ask(message: String, yes: () -> Unit) {
        dialog = message
        confirm = yes
    }

    @Composable
    private fun AppContent() {
        val tabs = listOf(stringResource(R.string.nav_home), stringResource(R.string.hotspot_title),
            stringResource(R.string.nav_settings))
        val icons = listOf(Icons.Rounded.Home, Icons.Rounded.WifiTethering, Icons.Rounded.Settings)
        val pages = rememberSaveableStateHolder()
        var info by remember { mutableStateOf(false) }
        BackHandler(enabled = tab != 0 && !info && !form && dialog.isBlank() && !setupVisible && !compatVisible) { selectTab(0) }
        Scaffold(
            containerColor = Midnight,
            topBar = {
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (tab == 0) {
                        Box(Modifier.size(38.dp).background(Blue, RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(if (tab == 0) stringResource(R.string.dashboard_title) else tabs[tab],
                        Modifier.weight(1f), fontSize = if (tab == 0) 21.sp else 25.sp,
                        fontWeight = FontWeight.Bold, color = White, letterSpacing = 0.sp)
                    if (tab == 1) {
                        IconButton(onClick = { hsCheck = ""; hsComparison = ""; info = true }) {
                            Icon(Icons.Rounded.Info, stringResource(R.string.dashboard_info), tint = Secondary)
                        }
                    }
                    if (tab != 2) {
                        IconButton(enabled = !busy, onClick = {
                            if (tab == 0) { refresh(); loadProfiles() } else { readHotspot(); loadProfiles() }
                        }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.dashboard_refresh)) }
                    }
                }
            },
            bottomBar = {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(containerColor = Layer, tonalElevation = 0.dp) {
                        tabs.forEachIndexed { i, name ->
                            NavigationBarItem(
                                selected = tab == i, onClick = { selectTab(i) },
                                icon = { Icon(icons[i], null) },
                                label = { Text(name, fontSize = 12.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Medium) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Blue, selectedTextColor = Blue,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = Secondary, unselectedTextColor = Secondary
                                )
                            )
                        }
                    }
                }
            }
        ) { inset ->
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.fillMaxSize().padding(inset).consumeWindowInsets(inset),
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                label = "Page navigation"
            ) { page ->
                pages.SaveableStateProvider(page) {
                    when (page) {
                        0 -> HomeScreen()
                        1 -> HotspotScreen()
                        else -> SettingsScreen()
                    }
                }
            }
        }
        if (info) {
            AlertDialog(onDismissRequest = { info = false },
                icon = { Icon(Icons.Rounded.WifiTethering, null) },
                title = { Text(stringResource(R.string.dashboard_info)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (hotspotAccess) {
                            OutlinedButton(enabled = !hsLoading && !busy, onClick = { readHotspot(compare = true) },
                                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.hs_compare)) }
                            if (hsComparison.isNotEmpty()) {
                                Text(hsComparison, modifier = Modifier.padding(vertical = 8.dp), fontWeight = FontWeight.Bold)
                                if (hsCheck.isNotEmpty()) TextButton(onClick = { copySensitive(hsCheck) }) {
                                    Text(stringResource(R.string.audit_copy))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        Text(stringResource(R.string.hs_note))
                    }
                },
                confirmButton = { TextButton(onClick = { info = false }) { Text(stringResource(R.string.dashboard_ok)) } })
        }

        CompatibilityDialog()
        SetupDialog()
        privateWebUrl?.let { url ->
            AlertDialog(
                onDismissRequest = { privateWebUrl = null },
                title = { Text(stringResource(R.string.web_reveal)) },
                text = { Column { Text(stringResource(R.string.web_sensitive_warning), color = Secondary); Text(url, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr)) } },
                confirmButton = {
                    TextButton(onClick = { copySensitive(url); privateWebUrl = null }) { Text(stringResource(R.string.copy)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        privateWebUrl = null
                        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, url) }
                        startActivity(Intent.createChooser(send, getString(R.string.share)))
                    }) { Text(stringResource(R.string.share)) }
                }
            )
        }
        if (dialog.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { dialog = ""; confirm = null },
                title = { Text(if (confirm != null) stringResource(R.string.confirm_action) else "ALSAYED") },
                text = { Text(dialog) },
                confirmButton = {
                    TextButton(onClick = {
                        val task = confirm
                        dialog = ""
                        confirm = null
                        task?.invoke()
                    }) { Text(stringResource(if (confirm == null) R.string.ok else R.string.continue_action)) }
                },
                dismissButton = {
                    if (confirm != null) TextButton(onClick = {
                        dialog = ""
                        confirm = null
                    }) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
        if (form) ProfileEditor(
            entry = editing,
            onDismiss = { form = false; editing = null },
            onSave = { name, host, port, user, pass, keep, transport ->
                saveProfile(editing?.id ?: "", name, host, port, user, pass, keep, transport)
            }
        )
    }

    @Composable
    private fun HomeScreen() {
        val stopVersion = ReconnectService.deviceStopped
        var seenStop by remember { mutableIntStateOf(stopVersion) }
        LaunchedEffect(stopVersion) {
            if (seenStop != stopVersion && watchingHome) refresh()
            seenStop = stopVersion
        }
        val recovery = if (!vpnMode && (allowDirect || autoReconnect || (showDetails && canNotify))) ReconnectService.state else Recovery.OFF
        val interrupted = recovery == Recovery.FAILED || recovery == Recovery.WAITING || recovery == Recovery.RETRYING
        var needsRefresh by remember { mutableStateOf(false) }
        LaunchedEffect(recovery) {
            if (interrupted) {
                needsRefresh = true
                clearSamples()
            } else if (needsRefresh && watchingHome && !busy && (recovery == Recovery.ONLINE || recovery == Recovery.OFF)) {
                needsRefresh = false
                refresh()
            }
        }
        val sample = exitSample?.takeUnless { interrupted || rootStatusUnknown }
        val owner = entries.firstOrNull { it.id == sample?.profileId }
        val selected = entries.firstOrNull { it.id == chosenId }
        var choosing by remember { mutableStateOf(false) }
        val tint = when {
            rootStatusUnknown -> Amber
            recovery == Recovery.FAILED -> Coral
            interrupted -> Amber
            sample != null || (vpnMode && PhoneVpnService.phase == "on") || (connected && recovery == Recovery.ONLINE) -> Blue
            connected -> Amber
            else -> Secondary
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            item(key = "device") {
                Card(Modifier.fillMaxWidth(), shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                        Blue.copy(alpha = if (connected) .09f else .035f), Color.Transparent)))
                        .padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (vpnMode) "VPN" else stringResource(R.string.device_proxy), color = White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, modifier = Modifier.weight(1f))
                            Surface(color = tint.copy(alpha = .11f), shape = RoundedCornerShape(30.dp),
                                modifier = Modifier.widthIn(max = 158.dp)) {
                                Text(stringResource(when {
                                    vpnMode && PhoneVpnService.phase == "starting" -> R.string.rc_connecting
                                    vpnMode && PhoneVpnService.phase == "stopping" -> R.string.vpn_stopping
                                    vpnMode && connected -> R.string.vpn_running
                                    rootStatusUnknown -> R.string.exit_status_unknown
                                    recovery == Recovery.CONNECTING -> recovery.label
                                    connected && recovery != Recovery.OFF && recovery != Recovery.UNAVAILABLE -> recovery.label
                                    sample != null -> R.string.exit_active
                                    checkingExit -> R.string.testing
                                    connected -> R.string.active_unverified
                                    else -> R.string.inactive
                                }), color = tint, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(Midnight.copy(alpha = .62f))
                                .clickable(enabled = !busy && installed) {
                                    if (entries.isEmpty()) { editing = null; form = true } else choosing = true
                                }.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Dns, null, tint = Blue)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(stringResource(if (connected) R.string.next_profile else R.string.chosen_profile),
                                        style = MaterialTheme.typography.labelMedium, color = Secondary)
                                    Text(selected?.name ?: stringResource(if (entries.isEmpty()) R.string.profile_add else R.string.pick_profile),
                                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Rounded.ExpandMore, null, tint = Secondary)
                            }
                            DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                                entries.forEach { profile ->
                                    DropdownMenuItem(
                                        text = { Text(profile.name) },
                                        leadingIcon = { RadioButton(selected = profile.id == chosenId, onClick = null) },
                                        onClick = { selectProfile(profile.id); choosing = false })
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        val signal by animateColorAsState(if (connected || rootStatusUnknown) tint else Blue, label = "Connection")
                        Box(Modifier.size(134.dp).background(signal.copy(alpha = .07f), CircleShape)
                            .border(1.dp, signal.copy(alpha = .15f), CircleShape)
                            .padding(8.dp).clip(CircleShape).background(Layer)
                            .border(2.dp, signal.copy(alpha = .8f), CircleShape)
                            .clickable(enabled = (installed || rootStatusUnknown) && !busy) {
                                when {
                                    connected -> ask(getString(R.string.confirm_stop)) {
                                        if (vpnMode) PhoneVpnService.disconnect(this@StudioActivity)
                                        else if (connected) operate("stop") { refresh() }
                                    }
                                    rootStatusUnknown -> refresh()
                                    selected != null -> ask(getString(if (vpnMode) R.string.vpn_confirm else R.string.dashboard_use, selected.name)) {
                                        if (!connected && selected.id == chosenId) actionProfile("connect", selected)
                                    }
                                    entries.isEmpty() -> { editing = null; form = true }
                                    else -> choosing = true
                                }
                            }, contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (busy) CircularProgressIndicator(Modifier.size(38.dp), strokeWidth = 3.dp)
                                else Icon(Icons.Rounded.PowerSettingsNew, null, tint = if (connected || rootStatusUnknown) tint else Blue, modifier = Modifier.size(38.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(when {
                                    connected -> R.string.disconnect
                                    rootStatusUnknown -> R.string.dashboard_retry
                                    else -> R.string.connect
                                }), color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        when {
                            vpnMode && connected -> Text(entries.firstOrNull { it.id == PhoneVpnService.profile }?.name
                                ?: stringResource(R.string.vpn_running), fontWeight = FontWeight.SemiBold, color = White)
                            vpnMode && PhoneVpnService.phase == "failed" -> Text(stringResource(R.string.vpn_failed),
                                color = Coral, fontSize = 13.sp, textAlign = TextAlign.Center)
                            rootStatusUnknown -> {
                                if (connected) TextButton(onClick = { refresh() }, enabled = !busy) {
                                    Text(stringResource(R.string.dashboard_retry))
                                }
                            }
                            interrupted && connected -> Text(stringResource(if (allowDirect) R.string.ks_enabled else R.string.rc_no_direct),
                                color = Secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
                            sample != null -> {
                                if (owner != null) {
                                    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                                    Text(owner.name, color = White, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(sample.location(locale) ?: stringResource(R.string.exit_verified),
                                        color = Secondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                                } else ExitDetails(sample)
                            }
                            checkingExit -> Text(stringResource(R.string.exit_checking), color = Secondary)
                            exitFailed -> TextButton(onClick = { refresh() }, enabled = !busy) {
                                Text(stringResource(R.string.exit_retry))
                            }
                            else -> Text(stringResource(status), fontSize = 15.sp, color = White, textAlign = TextAlign.Center)
                        }
                        if (recovery == Recovery.UNAVAILABLE) Text(stringResource(R.string.rc_unavailable),
                            color = Coral, fontSize = 12.sp, textAlign = TextAlign.Center)
                        if (!installed && !rootStatusUnknown) Button(onClick = { beginSetup() }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 13.dp)) {
                            Text(stringResource(R.string.setup_install))
                        }
                    }
                }
            }
            item(key = "profiles-title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.profiles_title), color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = { editing = null; form = true }, enabled = installed && !busy) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(stringResource(R.string.profile_add))
                    }
                }
            }
            if (entries.isEmpty()) item(key = "profiles-empty") {
                Text(stringResource(R.string.profiles_empty), color = Secondary, modifier = Modifier.padding(vertical = 12.dp))
            }
            items(entries, key = { it.id }) { item -> ProfileCard(item) }
        }
    }

    private fun openTetherSettings() {
        val options = listOf(Intent("android.settings.TETHER_SETTINGS"),
            Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
            Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS),
            Intent(android.provider.Settings.ACTION_SETTINGS))
        for (intent in options) if (runCatching { startActivity(intent) }.isSuccess) return
    }

    @Composable
    private fun HotspotScreen() {
        if (vpnMode && !hotspotAccess) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionCard(stringResource(R.string.system_hotspot), stringResource(R.string.system_hotspot_hint),
                    Icons.Rounded.WifiTethering) {
                    openTetherSettings()
                }
                Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.hs_notice_title), fontWeight = FontWeight.Bold, color = White)
                        Text(stringResource(if (hotspotDenied) R.string.hs_root_failed else R.string.hs_vpn_info),
                            style = MaterialTheme.typography.bodyMedium, color = Secondary)
                        Button(onClick = {
                            hotspotDenied = false
                            hotspotAccess = true
                            hotspotState = "loading"
                            readHotspot()
                        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (hotspotDenied) R.string.dashboard_retry else R.string.hs_use_root))
                        }
                        if (hotspotDenied) OutlinedButton(onClick = {
                            ask(getString(R.string.setup_confirm)) { beginSetup() }
                        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.setup_install))
                        }
                    }
                }
            }
            return
        }
        LaunchedEffect(resumed, tab) {
            while (resumed && tab == 1) {
                kotlinx.coroutines.delay(5000)
                if (resumed && tab == 1 && !busy && hotspotState != "legacy") readHotspot()
            }
        }
        fun updateProtection(value: Boolean) {
            hsProtected = value
            hsDirty = hsDraft != hsSaved || hsProtected != hsSavedProtection
        }
        HotspotDashboard(
            state = hotspotState, vpnSupported = vpnSupported, profiles = entries, clients = hsClients, total = hsTotal, draft = hsDraft,
            protection = hsProtected, appliedProtection = hsSavedProtection, down = hsDown,
            dirty = hsDirty, busy = busy, stale = hsStale, inventoryUnavailable = hsClientUnavailable,
            onRoute = { mac, value ->
                hsDraft = if (value == "inherit") hsDraft - mac else hsDraft + (mac to value)
                hsDirty = hsDraft != hsSaved || hsProtected != hsSavedProtection
            },
            onProtect = { enabled ->
                if (enabled) updateProtection(true)
                else ask(getString(R.string.hs_warn)) { updateProtection(false) }
            },
            onUndo = { hsDraft = hsSaved; updateProtection(hsSavedProtection) },
            onAction = { action ->
                when {
                    action == "stop" -> ask(getString(R.string.hs_stop_warn)) { setTether("stop") }
                    action == "start" && hotspotState == "on" ->
                        ask(getString(R.string.dashboard_warning)) { setTether("start") }
                    else -> setTether(action)
                }
            },
            onSettings = { selectTab(2) }, onRefresh = { readHotspot(); loadProfiles() }
        )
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
                Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = Blue, modifier = Modifier.size(23.dp))
                }
                Spacer(Modifier.width(15.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp, color = White, fontWeight = FontWeight.SemiBold)
                    Text(desc, fontSize = 12.sp, color = Secondary)
                }
                Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, null, tint = Secondary,
                    modifier = Modifier.size(15.dp))
            }
        }
    }

    @Composable
    private fun ExitDetails(sample: ExitSample) {
        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        val timing = "HTTPS ${sample.latencyMs} ms"
        val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(sample.measuredAt))
        Row(Modifier.fillMaxWidth().background(Midnight.copy(alpha = .60f), RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.2f).padding(end = 6.dp)) {
                Text(sample.exitIp, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
                Text(sample.location(locale) ?: stringResource(R.string.location_unavailable),
                    color = Secondary, fontSize = 12.sp, lineHeight = 18.sp)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                sample.tcpMs?.let { ms ->
                    Text("TCP $ms ms", color = if (ms >= 800) Amber else Blue,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Text(timing, color = Secondary,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                Text(stringResource(R.string.last_test, time), color = Secondary, fontSize = 12.sp,
                    lineHeight = 18.sp, textAlign = TextAlign.End)
            }
        }
    }

    @Composable
    private fun ProfileCard(item: ProxyEntry) {
        val live = exitSample?.takeIf { !rootStatusUnknown && connected && it.profileId == item.id }
        val measured = live ?: measurements[item.id]
        var menu by remember { mutableStateOf(false) }
        val selected = chosenId == item.id
        Card(Modifier.fillMaxWidth().animateContentSize().clickable(enabled = !busy) { selectProfile(item.id) },
            border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, Blue) else null,
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Layer)) {
            Column(Modifier.padding(17.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    RadioButton(selected = selected, onClick = { selectProfile(item.id) },
                        enabled = !busy, modifier = Modifier.semantics { contentDescription = item.name })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        if (item.transport != "both") Text(modeLabel(item.transport), color = Secondary, fontSize = 12.sp)
                        when {
                            live != null || (vpnMode && PhoneVpnService.profile == item.id && PhoneVpnService.phase == "on") -> Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(15.dp), tint = Blue)
                                Spacer(Modifier.width(5.dp))
                                Text(stringResource(R.string.exit_active), color = Blue, fontSize = 12.sp)
                            }
                            measured != null -> Text(stringResource(R.string.exit_verified), color = Secondary, fontSize = 12.sp)
                            manualChecks[item.id] == true -> Text(stringResource(R.string.testing), color = Secondary)
                            manualChecks[item.id] == false -> Text(stringResource(R.string.test_failed), color = Coral)
                            else -> Text(stringResource(R.string.no_exit_measurement), color = Secondary, fontSize = 12.sp)
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.dashboard_more), tint = Secondary)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.profile_edit)) },
                                enabled = !busy && (!vpnMode || item.id != PhoneVpnService.profile),
                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                onClick = { menu = false; editing = item; form = true })
                            DropdownMenuItem(text = { Text(stringResource(R.string.link_copy)) },
                                enabled = !busy, onClick = { menu = false; copyProfileLink(item) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.profile_duplicate)) },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = { menu = false; actionProfile("duplicate", item) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.profile_delete), color = Coral) },
                                enabled = !connected && !rootStatusUnknown && !busy,
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = Coral) },
                                onClick = { menu = false; ask(getString(R.string.dashboard_delete, item.name)) {
                                    actionProfile("delete", item)
                                } })
                        }
                    }
                }
                if (measured != null) {
                    Spacer(Modifier.height(10.dp))
                    ExitDetails(measured)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { if (live != null) refresh() else actionProfile("test", item) },
                        enabled = !busy && !checkingExit, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text(stringResource(if (live != null) R.string.profile_retest else R.string.profile_test)) }
                }
            }
        }
    }

    @Composable
    private fun VpnOptions() {
        var dns by remember { mutableStateOf(vpnSettings.dns) }
        var mtu by remember { mutableIntStateOf(vpnSettings.mtu) }
        var timeout by remember { mutableIntStateOf(vpnSettings.timeout) }
        var lan by remember { mutableStateOf(vpnSettings.lan) }
        var expanded by rememberSaveable { mutableStateOf(false) }
        Text(stringResource(R.string.settings_network), color = Blue, fontWeight = FontWeight.SemiBold)
        if (connected) Text(stringResource(R.string.vpn_reconnect_hint), color = Amber, fontSize = 13.sp)
        Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.vpn_dns), fontWeight = FontWeight.SemiBold, color = White)
                SettingsChoice(linkedMapOf("8.8.8.8" to "Google · 8.8.8.8",
                    "1.1.1.1" to "Cloudflare · 1.1.1.1", "9.9.9.9" to "Quad9 · 9.9.9.9"), dns, !busy) {
                    dns = it
                    vpnSettings.setDns(it)
                }
                Text(stringResource(R.string.vpn_dns_hint), color = Secondary, fontSize = 13.sp)
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(R.string.lan_title), fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.lan_hint), color = Secondary, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                    val title = stringResource(R.string.lan_title)
                    Switch(checked = lan, enabled = !busy, onCheckedChange = {
                        lan = it
                        vpnSettings.setLan(it)
                    }, modifier = Modifier.semantics { contentDescription = title })
                }
            }
        }
        Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
            Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.vpn_advanced), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Secondary)
                }
                if (expanded) {
                    Text("MTU", color = Secondary)
                    SettingsChoice(listOf(1280, 1360, 1400, 1420, 1500).associate { it.toString() to it.toString() },
                        mtu.toString(), !busy) { mtu = it.toInt(); vpnSettings.number("mtu", mtu) }
                    Text(stringResource(R.string.vpn_timeout), color = Secondary, modifier = Modifier.padding(top = 10.dp))
                    SettingsChoice(listOf(5, 10, 15, 30).associate { (it * 1000).toString() to "$it s" },
                        timeout.toString(), !busy) { timeout = it.toInt(); vpnSettings.number("timeout", timeout) }
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
        Text(stringResource(R.string.rc_group), color = Blue, fontWeight = FontWeight.SemiBold)
    }

    @Composable
    private fun SettingsScreen() {
        var reviewTerms by rememberSaveable { mutableStateOf(false) }
        if (reviewTerms) {
            TermsDocument(termsState.sharing, close = { reviewTerms = false }) { share ->
                saveConsent(true, share)
                reviewTerms = false
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.mode_title), color = White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Midnight)
                        .padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("vpn", "root").forEach { mode ->
                            val picked = (mode == "vpn") == vpnMode
                            val label = stringResource(if (mode == "vpn") R.string.mode_vpn else R.string.mode_inject)
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                                .background(if (picked) Blue else Color.Transparent)
                                .then(Modifier.clickable(enabled = !busy) { changeMode(mode) })
                                .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center) {
                                Text(label, color = if (picked) MaterialTheme.colorScheme.onPrimary else Secondary,
                                    textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                    }
                    Text(stringResource(if (vpnMode) R.string.mode_vpn_hint else R.string.mode_root_hint),
                        color = Secondary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
            ActionCard(stringResource(R.string.compat_title), stringResource(R.string.compat_card_desc),
                Icons.Rounded.HealthAndSafety) { startCompatibilityCheck(false) }
            val routing = remember(routingRevision) { vpnSettings.mode }
            val summary = if (vpnMode) stringResource(when (routing) {
                "only" -> R.string.ar_only
                "exclude" -> R.string.ar_exclude
                else -> R.string.ar_all
            }) else stringResource(R.string.dashboard_routing)
            ActionCard(stringResource(R.string.nav_routing), summary, Icons.Rounded.Apps) {
                if (!busy) startActivity(Intent(this@StudioActivity, RoutingActivity::class.java))
            }
            if (vpnMode) {
                VpnOptions()
            } else {
                ActionCard(stringResource(R.string.setup_install), stringResource(R.string.setup_desc), Icons.Rounded.Security) {
                    ask(getString(R.string.setup_confirm)) { beginSetup() }
                }
                if (hotspotState in listOf("on","changed","repair")) {
                    Row(Modifier.fillMaxWidth().background(Amber.copy(alpha = .08f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Info, null, Modifier.size(19.dp), tint = Amber)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.hs_stop_first), color = Amber, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
                Text(stringResource(R.string.settings_network), color = Blue, fontWeight = FontWeight.SemiBold)
                NetworkOptionsCard()
                LanBypassCard()
                RoutingOptionsCard()
                Text("DNS", color = Blue, fontWeight = FontWeight.SemiBold)
                DnsProviderCard()
                DnsPolicyCard()
                Text(stringResource(R.string.rc_group), color = Blue, fontWeight = FontWeight.SemiBold)
                Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(stringResource(R.string.ks_title), color = White, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(if (allowDirect) R.string.ks_enabled else R.string.ks_default),
                                color = if (allowDirect) Coral else Secondary, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        val label = stringResource(R.string.ks_title)
                        Switch(checked = !allowDirect, enabled = !busy, onCheckedChange = { protect ->
                                if (protect) {
                                    allowDirect = false
                                    ReconnectService.setDirectAllowed(this@StudioActivity, false, connected)
                                } else ask(getString(R.string.ks_warn)) {
                                    allowDirect = true
                                    ReconnectService.setDirectAllowed(this@StudioActivity, true, connected)
                                }
                        }, modifier = Modifier.semantics { contentDescription = label })
                    }
                }
                Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(stringResource(R.string.rc_title), fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.rc_desc), color = Secondary, fontSize = 13.sp, lineHeight = 19.sp)
                            if (autoReconnect && ReconnectService.state != Recovery.OFF) {
                                Text(stringResource(ReconnectService.state.label), color = if (ReconnectService.state == Recovery.ONLINE) Blue else Secondary, fontSize = 13.sp)
                            }
                        }
                        val label = stringResource(R.string.rc_title)
                        Switch(checked = autoReconnect, enabled = !busy, onCheckedChange = { configureRecovery(it) },
                            modifier = Modifier.semantics { contentDescription = label })
                    }
                }
            }
            Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    val title = stringResource(R.string.notice_title)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(title, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(if (vpnMode) R.string.vpn_notice_hint else R.string.notice_desc), color = Secondary, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                        Switch(checked = showDetails, enabled = !busy, onCheckedChange = { configureNotice(it) },
                            modifier = Modifier.semantics { contentDescription = title })
                    }
                    if (showDetails && !canNotify) {
                        TextButton(onClick = {
                            startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                        }) { Text(stringResource(R.string.notice_permission)) }
                    } else if (!vpnMode && !showDetails && autoReconnect) {
                        Text(stringResource(R.string.notice_minimal), color = Secondary, fontSize = 12.sp)
                    }
                }
            }
            Text(stringResource(R.string.group_appearance), color = Blue, fontWeight = FontWeight.SemiBold)
            Card(shape = Shape, colors = CardDefaults.cardColors(containerColor = Layer)) {
                Column(Modifier.padding(15.dp)) {
                    Text(stringResource(R.string.theme_title), fontWeight = FontWeight.SemiBold)
                    SettingsChoice(linkedMapOf(
                        "system" to stringResource(R.string.system_default),
                        "light" to stringResource(R.string.light_mode),
                        "dark" to stringResource(R.string.dark_mode)
                    ), appearance, !busy) { value ->
                        appearance = value
                        getSharedPreferences("alsayed-ui", MODE_PRIVATE).edit().putString("appearance", value).apply()
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        Text(stringResource(R.string.language_title), fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 10.dp))
                        val manager = getSystemService(LocaleManager::class.java)
                        val language = manager?.applicationLocales?.get(0)?.language.orEmpty()
                        val languages = linkedMapOf(
                            "" to stringResource(R.string.system_default),
                            "en" to stringResource(R.string.english),
                            "ar" to stringResource(R.string.arabic)
                        )
                        SettingsChoice(languages, language.takeIf { it in languages } ?: "", !busy) { value ->
                            manager?.applicationLocales = if (value.isEmpty()) LocaleList.getEmptyLocaleList()
                                else LocaleList.forLanguageTags(value)
                        }
                    }
                }
            }
            if (!vpnMode) {
                Text(stringResource(R.string.group_web), color = Blue, fontWeight = FontWeight.SemiBold)
                ActionCard(stringResource(R.string.web_open), "http://127.0.0.1:8787/", Icons.Rounded.Language) { openWebPanel() }
                TextButton(onClick = { revealWebUrl() }, enabled = installed && !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(Icons.Rounded.Link, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.web_reveal))
                }
                Text(stringResource(R.string.group_support), color = Blue, fontWeight = FontWeight.SemiBold)
                ActionCard(stringResource(R.string.audit_card), stringResource(R.string.audit_desc), Icons.Rounded.HealthAndSafety) {
                    if (!busy) startActivity(Intent(this@StudioActivity, NetworkAuditActivity::class.java))
                }
                ActionCard(stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_desc), Icons.Rounded.Speed) {
                    if (report.isNotEmpty()) dialog = report.take(4000)
                    else operate("check") { dialog = report.take(4000) }
                }
            }
            ActionCard(stringResource(R.string.terms_title), stringResource(R.string.terms_preferences),
                Icons.Rounded.Security) { reviewTerms = true }
            Text(stringResource(R.string.dashboard_title) + "  ·  " + BuildConfig.VERSION_NAME,
                Modifier.fillMaxWidth().padding(vertical = 8.dp), textAlign = TextAlign.Center, color = Secondary, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
        }
    }

    private fun revealWebUrl() {
        if (busy) return
        ask(getString(R.string.web_sensitive_warning)) {
            busy = true
            core.execute("sh /data/adb/alsayed-proxy/launch.sh url", seconds = 35) { r ->
                busy = false
                privateWebUrl = r.output.lineSequence().map { it.trim() }.firstOrNull {
                    it.matches(Regex("http://127\\.0\\.0\\.1:8787/#[0-9a-f]{64}"))
                }?.takeIf { r.ok }
                if (privateWebUrl == null) dialog = getString(R.string.web_unavailable)
            }
        }
    }

    @Composable
    private fun SettingsPanel(
        title: Int, command: String, value: String, reset: () -> Unit,
        read: (CoreReply) -> Unit, content: @Composable () -> Unit
    ) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        // Keep drafts in the caller when folded. Ignore late results after setup or navigation.
        LaunchedEffect(expanded, installed, setupRunning, busy, attempt) {
            if (!installed || setupRunning) reset()
            else if (expanded && !busy && value.isEmpty()) {
                val reply = suspendCancellableCoroutine<CoreReply> { continuation ->
                    core.execute(command) { continuation.resume(it) }
                }
                read(reply)
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Layer)) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val icon = when (title) {
                        R.string.net_options -> Icons.Rounded.Tune
                        R.string.lan_title -> Icons.Rounded.Lan
                        R.string.ro_title -> Icons.AutoMirrored.Rounded.AltRoute
                        R.string.doh_title -> Icons.Rounded.Public
                        else -> Icons.Rounded.Hub
                    }
                    Icon(icon, null, tint = if (expanded) Blue else Secondary, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(title), Modifier.weight(1f), color = White, fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp)
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Secondary)
                }
                if (expanded) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            setupRunning -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            !installed || value == "unknown" -> {
                                Text(stringResource(if (installed) R.string.settings_failed else R.string.net_update),
                                    color = Secondary, fontSize = 13.sp)
                                TextButton(enabled = !busy, onClick = {
                                    reset()
                                    attempt++
                                    if (!installed) refresh()
                                }) { Text(stringResource(R.string.retry)) }
                            }
                            value.isEmpty() -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            else -> content()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun RoutingOptionsCard() {
        val tool = "sh /data/adb/alsayed-proxy/tool.sh"
        val marks = listOf("0x01000000", "0x02000000", "0x04000000", "0x08000000",
            "0x10000000", "0x20000000", "0x40000000").associateWith { it }
        var saved by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("") }
        var table by remember { mutableStateOf("") }
        var mark by remember { mutableStateOf("0x01000000") }
        SettingsPanel(R.string.ro_title, "$tool routing-read", saved, { saved = "" }, { reply ->
            val result = reply.output.lines().singleOrNull { it.startsWith("ROUTING=") }
                ?.substringAfter('=') ?: ""
            val parts = result.split(' ')
            if (reply.ok && parts.size == 3 && parts[2] in marks) {
                port = parts[0]
                table = parts[1]
                mark = parts[2]
                saved = result
            } else saved = "unknown"
        }) {
            val enabled = !busy && !connected && !rootStatusUnknown
            val next = "$port $table $mark"
            Text(stringResource(R.string.ro_help), color = Secondary, fontSize = 13.sp)
            OutlinedTextField(port, { if (it.length <= 5 && it.all { c -> c in '0'..'9' }) port = it },
                modifier = Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text("TPROXY · 1024–65535") })
            OutlinedTextField(table, { if (it.length <= 4 && it.all { c -> c in '0'..'9' }) table = it },
                modifier = Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text(stringResource(R.string.ro_table)) })
            Text("Firewall Mark", color = Secondary)
            SettingsChoice(marks, mark, enabled) { mark = it }
            TextButton(enabled = enabled, onClick = {
                port = "1536"
                table = "2024"
                mark = "0x01000000"
            }) { Text(stringResource(R.string.ro_reset)) }
            Button(enabled = enabled && next != saved, modifier = Modifier.fillMaxWidth(), onClick = {
                if ((port.toIntOrNull() ?: 0) !in 1024..65535 || port.startsWith("0") ||
                    port == "8787" || (table.toIntOrNull() ?: 0) !in 1000..9999) {
                    dialog = getString(R.string.ro_invalid)
                } else {
                    busy = true
                    core.execute("$tool routing-save", stdin = next + "\n") { reply ->
                        busy = false
                        if (reply.ok) saved = next
                        dialog = getString(when {
                            reply.ok -> R.string.ro_done
                            "PORT_BUSY" in reply.output -> R.string.ro_port_busy
                            "TABLE_BUSY" in reply.output -> R.string.ro_table_busy
                            "MARK_BUSY" in reply.output -> R.string.ro_mark_busy
                            else -> R.string.net_failed
                        })
                    }
                }
            }) { Text(stringResource(R.string.ro_save)) }
        }
    }

    @Composable
    private fun NetworkOptionsCard() {
        val tool = "sh /data/adb/alsayed-proxy/tool.sh"
        var flags by remember { mutableStateOf("") }
        val titles = listOf(R.string.net_quic, R.string.net_sniff, R.string.net_fast)
        SettingsPanel(R.string.net_options, "$tool options-read", flags, { flags = "" }, { reply ->
            val result = reply.output.lines().singleOrNull { it.matches(Regex("OPTIONS=[01]{3}")) }
            flags = if (reply.ok && result != null) result.substringAfter('=') else "unknown"
        }) {
            titles.forEachIndexed { index, title ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(title), Modifier.weight(1f), color = White)
                    Switch(checked = flags[index] == '1', enabled = !busy && !connected && !rootStatusUnknown,
                        onCheckedChange = { checked ->
                            val next = flags.replaceRange(index, index + 1, if (checked) "1" else "0")
                            busy = true
                            core.execute("$tool options-save $next") { reply ->
                                busy = false
                                if (reply.ok) flags = next else dialog = getString(R.string.net_failed)
                            }
                        })
                }
            }
            Text(stringResource(R.string.net_hint), color = Secondary, fontSize = 13.sp)
            if (flags[1] == '0') Text(stringResource(if (flags[0] == '1')
                R.string.net_quic_only else R.string.net_port), color = Secondary, fontSize = 13.sp)
            if (flags[2] == '1') Text(stringResource(R.string.net_fast_hint), color = Secondary, fontSize = 13.sp)
        }
    }

    @Composable
    private fun LanBypassCard() {
        var mode by remember { mutableStateOf("") }
        val tool = "sh /data/adb/alsayed-proxy/tool.sh"
        val supported = mode == "on" || mode == "off"
        SettingsPanel(R.string.lan_title, "$tool lan-read", mode, { mode = "" }, { reply ->
            mode = if (reply.ok) reply.output.lines().singleOrNull {
                it == "LAN=on" || it == "LAN=off"
            }?.substringAfter('=') ?: "unknown" else "unknown"
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_enable), Modifier.weight(1f), color = White,
                    fontWeight = FontWeight.Bold)
                Switch(checked = mode == "on", enabled = supported && !connected && !rootStatusUnknown && !busy,
                    onCheckedChange = { checked ->
                        val next = if (checked) "on" else "off"
                        busy = true
                        core.execute("$tool lan-save $next") { reply ->
                            busy = false
                            if (reply.ok) mode = next else dialog = getString(R.string.lan_failed)
                        }
                    })
            }
            Text(stringResource(when {
                connected -> R.string.lan_connected
                else -> R.string.lan_hint
            }), color = Secondary, fontSize = 13.sp)
        }
    }

    @Composable
    private fun DnsPolicyCard() {
        val tool = "sh /data/adb/alsayed-proxy/tool.sh"
        val actions = mapOf("real" to stringResource(R.string.dns_real),
            "fresh" to stringResource(R.string.dns_fresh), "block" to stringResource(R.string.dns_block))
        var cache by remember { mutableStateOf(true) }
        var fake by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf("") }
        val rules = remember { mutableStateListOf<Pair<String, String>>() }
        val enabled = !busy && !connected && !rootStatusUnknown && installed
        SettingsPanel(R.string.dp_title, "$tool dns-policy-read", saved, { saved = "" }, { reply ->
            val lines = reply.output.lines().dropWhile { it != "DNS_POLICY" }.drop(1)
            val data = lines.takeWhile { it != "END_POLICY" }
            val rows = data.drop(1).map { it.substringBefore('|') to it.substringAfter('|') }
            if (reply.ok && "END_POLICY" in lines && data.firstOrNull() in listOf("0|0","0|1","1|0","1|1")
                && rows.size <= 32 && rows.all { it.first in actions }) {
                cache = data.first().startsWith("1")
                fake = data.first().endsWith("1")
                rules.clear()
                rules.addAll(rows)
                saved = data.joinToString("\n")
            } else saved = "unknown"
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dp_cache), Modifier.weight(1f), color = White)
                Switch(checked = cache, onCheckedChange = { cache = it }, enabled = enabled)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FakeIP · IPv4", Modifier.weight(1f), color = White)
                Switch(checked = fake, onCheckedChange = { fake = it }, enabled = enabled)
            }
            if (fake) Text(stringResource(R.string.dp_warning), color = Coral, fontSize = 13.sp)
            Text(stringResource(R.string.dp_hint), color = Secondary, fontSize = 13.sp)
            rules.forEachIndexed { index, row ->
                OutlinedTextField(row.second, { rules[index] = row.first to it },
                    label = { Text("example.org") }, singleLine = true,
                    enabled = enabled, modifier = Modifier.fillMaxWidth())
                SettingsChoice(actions, row.first, enabled) { rules[index] = it to row.second }
                Row {
                    TextButton(enabled = enabled && index > 0, onClick = {
                        val moved = rules.removeAt(index)
                        rules.add(index - 1, moved)
                    }) { Text(stringResource(R.string.dp_up)) }
                    TextButton(enabled = enabled, onClick = { rules.removeAt(index) }) {
                        Text(stringResource(R.string.profile_delete), color = Coral)
                    }
                }
            }
            OutlinedButton(enabled = enabled && rules.size < 32,
                onClick = { rules.add("real" to "") }) { Text(stringResource(R.string.dp_add)) }
            val header = (if (cache) "1" else "0") + "|" + (if (fake) "1" else "0")
            val domains = rules.map { it.second.trim().lowercase() }
            val payload = (listOf(header) + rules.mapIndexed { i, r -> r.first + "|" + domains[i] }).joinToString("\n")
            Button(enabled = enabled && saved != payload, onClick = {
                if (domains.distinct().size != domains.size || domains.any { domain ->
                    domain.length > 253 || domain.split('.').any {
                        it.length !in 1..63 || !it.matches(Regex("[a-z0-9-]+")) ||
                            it.startsWith("-") || it.endsWith("-")
                    }
                }) dialog = getString(R.string.dp_invalid)
                else {
                    busy = true
                    core.execute("$tool dns-policy-save", stdin = payload + "\n") { reply ->
                        busy = false
                        if (reply.ok) saved = payload else dialog = getString(R.string.doh_failed)
                    }
                }
            }) { Text(stringResource(R.string.dp_save)) }
        }
    }

    @Composable
    private fun DnsProviderCard() {
        val tool = "sh /data/adb/alsayed-proxy/tool.sh"
        val providers = mapOf("google" to "Google", "cloudflare" to "Cloudflare",
            "quad9" to "Quad9", "custom" to stringResource(R.string.dns_custom))
        val protocols = mapOf("https" to "DoH", "tls" to "DoT", "udp" to "UDP", "tcp" to "TCP")
        var saved by remember { mutableStateOf("") }
        var provider by remember { mutableStateOf("google") }
        var proto by remember { mutableStateOf("https") }
        var ip by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("") }
        var host by remember { mutableStateOf("") }
        var path by remember { mutableStateOf("/dns-query") }
        val ready = installed && saved.contains('|')
        val enabled = ready && !connected && !rootStatusUnknown && !busy
        val secure = proto == "https" || proto == "tls"
        val defaultPort = when (proto) { "https" -> "443"; "tls" -> "853"; else -> "53" }
        val spec = if (provider == "custom") listOf(provider, proto, ip.trim(),
            port.trim().ifEmpty { defaultPort }, if (secure) host.trim() else "-",
            if (proto == "https") path.trim() else "-").joinToString("|")
            else "$provider|$proto|-|-|-|-"
        SettingsPanel(R.string.doh_title, "$tool dns-options", saved, { saved = "" }, { reply ->
            val spec = reply.output.lines().singleOrNull { it.startsWith("DNS_OPTIONS=") }
                ?.substringAfter('=') ?: ""
            val fields = spec.split('|')
            if (reply.ok && fields.size == 6 && fields[0] in providers && fields[1] in protocols) {
                provider = fields[0]
                proto = fields[1]
                if (provider == "custom") {
                    ip = fields[2]
                    port = fields[3]
                    host = fields[4].takeUnless { it == "-" } ?: ""
                    path = fields[5].takeUnless { it == "-" } ?: "/dns-query"
                }
                saved = spec
            } else saved = "unknown"
        }) {
            Text(stringResource(R.string.doh_hint), color = Secondary, fontSize = 13.sp)
            SettingsChoice(providers, provider, enabled) { provider = it }
            SettingsChoice(protocols, proto, enabled) { if (proto != it) port = ""; proto = it }
            if (!secure) Text(stringResource(R.string.dns_plain), color = Coral, fontSize = 13.sp)
            if (provider == "custom") {
                OutlinedTextField(ip, { ip = it }, enabled = enabled, singleLine = true,
                    label = { Text("IPv4") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(port, { port = it }, enabled = enabled, singleLine = true,
                    label = { Text(stringResource(R.string.port) + " ($defaultPort)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth())
                if (secure) OutlinedTextField(host, { host = it }, enabled = enabled, singleLine = true,
                    label = { Text(stringResource(R.string.dns_host)) }, modifier = Modifier.fillMaxWidth())
                if (proto == "https") OutlinedTextField(path, { path = it }, enabled = enabled,
                    singleLine = true, label = { Text(stringResource(R.string.dns_path)) },
                    modifier = Modifier.fillMaxWidth())
            }
            Button(enabled = enabled && saved != spec, onClick = {
                if (spec.length > 540 || !spec.matches(Regex("[a-zA-Z0-9./_|-]+")) || spec.count { it == '|' } != 5) {
                    dialog = getString(R.string.doh_failed)
                } else {
                    busy = true
                    core.execute("$tool dns-configure", stdin = spec + "\n") { reply ->
                        busy = false
                        if (reply.ok) saved = spec else dialog = getString(R.string.doh_failed)
                    }
                }
            }) { Text(stringResource(R.string.dns_save)) }
        }
    }

    @Composable
    private fun SettingsChoice(options: Map<String, String>, value: String, enabled: Boolean, select: (String) -> Unit) {
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(enabled = enabled, onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Text(options.getValue(value), Modifier.weight(1f))
                Icon(Icons.Rounded.ExpandMore, null)
            }
            DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                options.forEach { (key, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; select(key) })
                }
            }
        }
    }

    private fun modeLabel(mode: String) = when (mode) {
        "tcp" -> "TCP"
        "udp" -> "UDP"
        "uot" -> "TCP + UDP over TCP"
        else -> "TCP + UDP"
    }

    private fun copyProfileLink(item: ProxyEntry) {
        if (busy) return
        ask(getString(R.string.link_warning)) {
            busy = true
            profile("export-link", item.id) { result ->
                busy = false
                if (isFinishing || isDestroyed || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@profile
                val link = if (result.ok) ProfileLink.fromBridge(result.output) else null
                val copied = link != null && runCatching { copySensitive(link) }.isSuccess
                android.widget.Toast.makeText(this,
                    if (copied) R.string.link_copied else R.string.link_failed,
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun copySensitive(text: String) {
        val clip = ClipData.newPlainText("AlSayed private URL", text)
        if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
    }

    private fun setupAllowed(): Boolean {
        if (busy) return false
        if (vpnMode && connected) { dialog = getString(R.string.mode_disconnect); return false }
        if (hotspotState in listOf("on","changed","repair")) {
            dialog = getString(R.string.hs_stop_first)
            return false
        }
        return true
    }

    private fun beginSetup() {
        if (!setupAllowed()) return
        setupVisible = false
        startCompatibilityCheck(true)
    }

    private fun startCompatibilityCheck(forInstall: Boolean) {
        if (busy || compatRunning) return
        compatForInstall = forInstall
        compatReport = null
        compatVisible = true
        compatRunning = true
        busy = true
        core.compatibility { result ->
            busy = false
            compatRunning = false
            if (!isDestroyed && !isFinishing) compatReport = result
        }
    }

    @Composable
    private fun CompatRow(title: String, value: String, tint: Color, hint: String? = null) {
        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(value, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
            if (hint != null) Text(hint, color = Secondary, fontSize = 12.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(top = 3.dp))
        }
    }

    @Composable
    private fun CompatibilityDialog() {
        if (!compatVisible) return
        val result = compatReport
        AlertDialog(onDismissRequest = { if (!compatRunning) compatVisible = false },
            title = { Text(stringResource(R.string.compat_title)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stringResource(R.string.compat_android, Build.VERSION.SDK_INT), color = Secondary, fontSize = 13.sp)
                    if (compatRunning) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.compat_checking), color = Secondary, fontSize = 13.sp)
                    } else if (result != null) {
                        val ready = result.canInstall()
                        Text(stringResource(if (ready) R.string.compat_ready_summary
                            else if (result.hasBlocker()) R.string.compat_block_summary else R.string.compat_unknown_summary),
                            color = if (ready) Blue else Amber, fontWeight = FontWeight.SemiBold)
                        val rows = listOf(
                            Triple("ROOT", R.string.compat_root, R.string.compat_root_hint),
                            Triple("PLATFORM", R.string.compat_platform, R.string.compat_platform_hint),
                            Triple("NF4", R.string.compat_nf4, R.string.compat_nf_hint),
                            Triple("NF6", R.string.compat_nf6, R.string.compat_nf_hint),
                            Triple("TPROXY", R.string.compat_tproxy, R.string.compat_tproxy_hint),
                            Triple("TOOLS", R.string.compat_tools, R.string.compat_tools_hint),
                            Triple("ROUTING", R.string.compat_routing, R.string.compat_routing_hint),
                            Triple("IDLE", R.string.compat_idle, R.string.compat_idle_hint)
                        )
                        for ((key, label, hint) in rows) {
                            val state = result.status(key)
                            val value = when (state) {
                                CompatibilityReport.Status.OK -> if (key == "PLATFORM") result.abi
                                    else stringResource(R.string.compat_pass)
                                CompatibilityReport.Status.FAIL -> stringResource(R.string.compat_blocked)
                                else -> stringResource(R.string.compat_unknown)
                            }
                            CompatRow(stringResource(label), value,
                                when (state) {
                                    CompatibilityReport.Status.OK -> Blue
                                    CompatibilityReport.Status.FAIL -> Coral
                                    else -> Amber
                                },
                                if (state != CompatibilityReport.Status.OK) stringResource(hint)
                                else if (key == "TPROXY") stringResource(R.string.compat_tproxy_limit) else null)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        CompatRow(stringResource(R.string.compat_bootstrap), when (result.bootstrap) {
                            CompatibilityReport.Bootstrap.READY -> stringResource(R.string.compat_reuse)
                            CompatibilityReport.Bootstrap.DOWNLOAD -> stringResource(R.string.compat_download)
                            else -> stringResource(R.string.compat_unknown)
                        }, if (result.bootstrap == CompatibilityReport.Bootstrap.READY) Blue else Amber,
                            if (result.bootstrap == CompatibilityReport.Bootstrap.DOWNLOAD)
                                stringResource(R.string.compat_download_hint) else null)
                        CompatRow(stringResource(R.string.compat_engine), when (result.engine) {
                            CompatibilityReport.Engine.FOUND -> stringResource(R.string.compat_engine_found)
                            CompatibilityReport.Engine.MISSING -> stringResource(R.string.compat_engine_missing)
                            else -> stringResource(R.string.compat_unknown)
                        }, Secondary)
                        Text(stringResource(R.string.compat_limits), color = Secondary, fontSize = 12.sp, lineHeight = 17.sp)
                        TextButton(onClick = { copySensitive("SDK=" + Build.VERSION.SDK_INT + "\n" + result.reportText()) }) {
                            Text(stringResource(R.string.compat_copy))
                        }
                    }
                }
            },
            confirmButton = {
                if (!compatRunning) TextButton(onClick = {
                    if (compatForInstall && result?.canInstall() == true) {
                        compatVisible = false
                        performSetup()
                    } else if (compatForInstall) {
                        startCompatibilityCheck(true)
                    } else compatVisible = false
                }) {
                    Text(stringResource(if (compatForInstall && result?.canInstall() == true) R.string.compat_continue
                        else if (compatForInstall) R.string.retry else R.string.done))
                }
            },
            dismissButton = {
                if (!compatRunning) TextButton(onClick = {
                    if (compatForInstall) compatVisible = false else startCompatibilityCheck(false)
                }) { Text(stringResource(if (compatForInstall) R.string.cancel else R.string.retry)) }
            }
        )
    }

    private fun performSetup() {
        if (!setupAllowed()) return
        setupVisible = true; setupRunning = true; setupSuccess = false; setupShowDetails = false; setupDetails = ""
        busy = true
        core.install { result ->
            busy = false; setupRunning = false; setupSuccess = result.ok
            // The installer skips browser launch. Redact any accidental private URL before display.
            setupDetails = result.output.replace(Regex("http://127\\.0\\.0\\.1:8787/#[0-9a-f]{64}"), "[private URL redacted]").take(5000)
            if (result.ok && vpnMode) { hotspotAccess = true; hotspotDenied = false }
            refresh(); loadProfiles(); readHotspot()
        }
    }

    @Composable
    private fun SetupDialog() {
        if (!setupVisible) return
        val pulse by rememberInfiniteTransition(label = "Setup shield").animateFloat(
            initialValue = 0.93f, targetValue = 1.05f,
            animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "Shield pulse")
        AlertDialog(onDismissRequest = { if (!setupRunning) setupVisible = false },
            title = { Text(stringResource(if (setupRunning) R.string.setup_running else if (setupSuccess) R.string.setup_done else R.string.setup_failed)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Icon(if (setupSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.Security, null,
                        modifier = Modifier.size(78.dp).scale(if (setupRunning) pulse else 1f),
                        tint = if (!setupRunning && !setupSuccess) Coral else Blue)
                    Spacer(Modifier.height(14.dp))
                    if (setupRunning) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(9.dp))
                        Text(stringResource(R.string.setup_real_progress), color = Secondary, fontSize = 13.sp)
                    } else if (!setupSuccess) {
                        TextButton(onClick = { setupShowDetails = !setupShowDetails }) { Text(stringResource(R.string.view_details)) }
                        if (setupShowDetails) Text(setupDetails, modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()), fontSize = 11.sp)
                        TextButton(onClick = {
                            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("AlSayed setup report", setupDetails))
                        }) { Text(stringResource(R.string.copy_error)) }
                    }
                }
            },
            confirmButton = {
                if (!setupRunning) TextButton(onClick = {
                    if (setupSuccess) setupVisible = false else beginSetup()
                }) { Text(stringResource(if (setupSuccess) R.string.done else R.string.retry)) }
            },
            dismissButton = { if (!setupRunning && !setupSuccess) TextButton(onClick = { setupVisible = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun ProfileEditor(
        entry: ProxyEntry?,
        onDismiss: () -> Unit,
        onSave: (String, String, String, String, String, Boolean, String) -> Unit
    ) {
        var name by remember(entry?.id) { mutableStateOf(entry?.name ?: "") }
        var host by remember(entry?.id) { mutableStateOf(entry?.endpoint?.substringBefore(':') ?: "") }
        var port by remember(entry?.id) { mutableStateOf(entry?.endpoint?.substringAfter(':', "") ?: "") }
        var username by remember(entry?.id) { mutableStateOf("") }
        var password by remember(entry?.id) { mutableStateOf("") }
        var visible by remember { mutableStateOf(false) }
        var transport by remember(entry?.id) { mutableStateOf(entry?.transport ?: "both") }
        var keepAuth by remember(entry?.id) { mutableStateOf(entry != null) }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = Layer,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Secondary) }
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
                Text(stringResource(R.string.editor_title), color = Blue, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(5.dp))
                Text(stringResource(if (entry == null) R.string.add_proxy else R.string.edit_proxy),
                    fontSize = 25.sp, color = White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(19.dp))
                if (entry == null) {
                    OutlinedButton(enabled = !busy, onClick = {
                        val parsed = runCatching {
                            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                            val value = clip?.getItemAt(0)?.text?.toString()?.trim()
                            ProfileLink.parse(value)
                        }.getOrNull()
                        if (parsed == null) {
                            android.widget.Toast.makeText(this@StudioActivity, R.string.link_invalid,
                                android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            visible = false
                            name = parsed.name
                            host = parsed.host
                            port = parsed.port
                            username = parsed.username
                            password = parsed.password
                        }
                    }) { Text(stringResource(R.string.link_paste)) }
                }
                OutlinedTextField(value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.profile_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it },
                        label = { Text(stringResource(R.string.server_ip)) }, singleLine = true,
                        modifier = Modifier.weight(1.6f))
                    OutlinedTextField(value = port, onValueChange = { port = it },
                        label = { Text(stringResource(R.string.port)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.8f))
                }
                Spacer(Modifier.height(19.dp))
                Text(stringResource(R.string.auth_optional), fontSize = 11.sp, color = Secondary, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                if (entry != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = keepAuth, onCheckedChange = { keepAuth = it })
                    Text(stringResource(R.string.keep_credentials))
                }
                OutlinedTextField(value = username, onValueChange = { username = it },
                    enabled = !keepAuth,
                    label = { Text(stringResource(R.string.username)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(9.dp))
                OutlinedTextField(value = password, onValueChange = { password = it },
                    enabled = !keepAuth,
                    label = { Text(stringResource(R.string.password)) }, singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                "Toggle password")
                        }
                    }, modifier = Modifier.fillMaxWidth())
                if (entry != null && !keepAuth) Text(stringResource(R.string.replace_credentials), fontSize = 12.sp, color = Secondary, modifier = Modifier.padding(top = 9.dp))
                Spacer(Modifier.height(16.dp))
                if (!vpnMode) {
                    Text(stringResource(R.string.transport_title), color = White)
                    listOf("both", "tcp", "udp", "uot").forEach { mode ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { transport = mode },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = transport == mode, onClick = { transport = mode }, enabled = !busy)
                            Text(modeLabel(mode), color = White)
                        }
                    }
                    Text(stringResource(R.string.transport_hint), color = Secondary, fontSize = 12.sp)
                    if (transport == "uot") Text(stringResource(R.string.transport_uot), color = Coral, fontSize = 12.sp)
                } else Text(stringResource(R.string.vpn_transport, vpnSettings.dns), fontSize = 13.sp, color = Secondary)
                Spacer(Modifier.height(21.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = { onSave(name.trim(), host.trim(), port.trim(), username, password, keepAuth, transport) },
                        enabled = !busy, modifier = Modifier.weight(1.5f)
                    ) { Text(stringResource(R.string.profile_save)) }
                }
            }
        }
    }
}
