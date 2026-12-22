package com.alsayed.proxy

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class DeviceTraffic(
    val upload: Long, val download: Long, val upRate: Long?, val downRate: Long?
)

private val panel = RoundedCornerShape(22.dp)
private val colors @Composable get() = MaterialTheme.colorScheme

@Composable
private fun NetworkBadge(icon: ImageVector, tint: Color = colors.primary) {
    Box(Modifier.size(40.dp).background(tint.copy(alpha = .11f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(21.dp), tint)
    }
}

@Composable
private fun HotspotSummary(state: String, degraded: Boolean) {
    val active = state == "on"
    val attention = state == "changed" || state == "repair" || degraded
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val accent = when {
        attention -> Color(0xFFFFD598)
        active -> Color(0xFF72FFD0)
        else -> Color(0xFFABDCD4)
    }
    val title = when {
        attention -> R.string.dashboard_status_warn
        active -> R.string.dashboard_status_on
        state == "off" -> R.string.dashboard_status_off
        state == "legacy" -> R.string.dashboard_status_fail
        else -> R.string.hs_loading
    }
    val tip = when (state) {
        "changed" -> R.string.hs_changed
        "repair" -> R.string.hs_repair
        "legacy" -> R.string.dashboard_legacy
        "on" -> R.string.dashboard_on_tip
        "off" -> R.string.dashboard_off_tip
        else -> null
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(
        Brush.linearGradient(listOf(Color(0xFF102E32), if (active) Color(0xFF01634D) else Color(0xFF23464C))))) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(if (rtl) 54.dp.toPx() else size.width - 54.dp.toPx(), size.height / 2)
            for (i in 0..3) {
                drawCircle(accent.copy(alpha = .24f - i * .05f), (31 + 15 * i).dp.toPx(), center,
                    style = Stroke(width = 1.dp.toPx()))
            }
            drawCircle(accent.copy(alpha = .13f), 30.dp.toPx(), center)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 104.dp).padding(start = 18.dp, end = 33.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(title), color = if (attention) accent else Color.White, fontSize = 21.sp,
                    lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                if (tip != null) Text(stringResource(tip), color = Color(0xFFD4EBE7),
                    fontSize = 13.sp, lineHeight = 19.sp)
            }
            Icon(Icons.Rounded.WifiTethering, null, Modifier.size(42.dp), tint = accent)
        }
    }
}

@Composable
private fun RouteIcon(route: String) {
    when (route) {
        "block" -> NetworkBadge(Icons.Rounded.Block, colors.error)
        "direct" -> NetworkBadge(Icons.Rounded.Public)
        "vpn" -> NetworkBadge(Icons.Rounded.VpnLock)
        else -> NetworkBadge(Icons.Rounded.Dns)
    }
}

@Composable
private fun TrafficReading(label: Int, total: Long, rate: Long?, modifier: Modifier) {
    val context = LocalContext.current
    fun size(n: Long) = Formatter.formatShortFileSize(context, n)
    Column(modifier) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Text(size(total), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (rate != null) Text(stringResource(R.string.dashboard_rate, size(rate)),
            color = colors.primary, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ClientCard(mac: String, traffic: DeviceTraffic?, label: String, blocked: Boolean,
                       enabled: Boolean, onClick: () -> Unit) {
    Surface(shape = panel, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.clickable(enabled, role = Role.Button, onClick = onClick).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NetworkBadge(Icons.Rounded.Devices)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(mac, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Ltr),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(label, color = if (blocked) colors.error else colors.primary, fontSize = 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
            }
            if (traffic != null) {
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.outlineVariant)
                Row {
                    TrafficReading(R.string.dashboard_traffic_up, traffic.upload, traffic.upRate, Modifier.weight(1f))
                    TrafficReading(R.string.dashboard_traffic_down, traffic.download, traffic.downRate, Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RouteSheet(target: String, selected: String?, choices: Map<String, String>,
                       dismiss: () -> Unit, choose: (String) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state, containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            Text(stringResource(R.string.dashboard_route), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(if (target == "default") stringResource(R.string.dashboard_default)
                else stringResource(R.string.dashboard_device_label, "\u2066$target\u2069"),
                color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        }
        if (target != "default") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.route_auto_hint), Modifier.weight(1f),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (selected != null) TextButton(onClick = { choose("inherit") }) {
                    Text(stringResource(R.string.route_clear))
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(choices.keys.toList(), key = { it }) { route ->
                val picked = selected == route
                Row(Modifier.fillMaxWidth().background(if (picked) colors.primary.copy(alpha = .08f) else Color.Transparent)
                    .clickable(role = Role.RadioButton) {
                        choose(if (picked && target != "default") "inherit" else route)
                    }
                    .padding(horizontal = 22.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RouteIcon(route)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(choices.getValue(route), fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium)
                        if (route == "vpn") Text(stringResource(R.string.vpn_hint),
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    RadioButton(selected = picked, onClick = null)
                }
            }
            if (choices.keys.none { it.length == 24 }) item {
                Text(stringResource(R.string.dashboard_no_profiles), Modifier.padding(22.dp),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun HotspotDashboard(
    state: String, vpnSupported: Boolean, profiles: List<ProxyEntry>, clients: Map<String, DeviceTraffic?>, total: Int,
    draft: Map<String, String>, protection: Boolean, appliedProtection: Boolean, down: Set<String>,
    dirty: Boolean, busy: Boolean, stale: Boolean, inventoryUnavailable: Boolean, onRoute: (String, String) -> Unit,
    onProtect: (Boolean) -> Unit, onAction: (String) -> Unit, onUndo: () -> Unit,
    onSettings: () -> Unit, onRefresh: () -> Unit
) {
    val ready = state == "on" || state == "off"
    val managed = state == "on" || state == "changed" || state == "repair"
    val editable = ready && !busy && !stale
    var picker by remember { mutableStateOf<String?>(null) }
    var savedOpen by rememberSaveable { mutableStateOf(false) }
    val options = linkedMapOf("block" to stringResource(R.string.hs_block), "direct" to stringResource(R.string.direct))
    options["vpn"] = stringResource(R.string.phone_vpn)
    profiles.forEach { options[it.id] = it.name }
    val missing = draft.values.any { it !in options }
    val missingLabel = stringResource(R.string.hs_missing)
    val default = draft.getValue("default")
    val defaultLabel = options[default] ?: missingLabel
    val needsUpdate = !vpnSupported && "vpn" in draft.values
    val otherFailures = down - "vpn"
    val saved = (draft.keys - "default" - clients.keys).sorted()
    val current = clients.keys.sorted()
    val pending = dirty && ready
    val cs = colors
    val buttonShape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("status") { HotspotSummary(state, down.isNotEmpty() || stale) }
            if (stale) item("stale") {
                Text(stringResource(R.string.dashboard_unreadable), color = cs.error)
            }
            if (inventoryUnavailable) item("clients_unavailable") {
                Text(stringResource(R.string.hs_clients_unavailable), color = cs.error)
            }
            if ("vpn" in down) item("vpn_down") {
                Text(stringResource(R.string.vpn_off), color = cs.error)
            }
            if (otherFailures.isNotEmpty()) item("down") {
                Text(stringResource(if (appliedProtection) R.string.hs_down else R.string.hs_fallback) +
                    " " + otherFailures.joinToString { options[it] ?: missingLabel }, color = cs.error)
            }
            if (state == "legacy") item("setup") {
                Button(onClick = onSettings, modifier = Modifier.fillMaxWidth(), shape = buttonShape) {
                    Text(stringResource(R.string.nav_settings))
                }
            }
            if (ready) {
                item("defaults") {
                    Surface(Modifier.fillMaxWidth(), shape = panel, color = cs.surface) {
                        Column {
                            Row(Modifier.fillMaxWidth().clickable(enabled = editable, role = Role.Button) {
                                picker = "default"
                            }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                RouteIcon(default)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(stringResource(R.string.dashboard_default),
                                        style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                                    Text(defaultLabel, fontWeight = FontWeight.SemiBold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant)
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = cs.outlineVariant)
                            Row(Modifier.fillMaxWidth().toggleable(value = protection, enabled = editable,
                                role = Role.Switch, onValueChange = onProtect).padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                NetworkBadge(Icons.Rounded.Security, if (protection) cs.primary else cs.onSurfaceVariant)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(stringResource(R.string.dashboard_kill), fontWeight = FontWeight.SemiBold)
                                    Text(stringResource(if (protection) R.string.dashboard_kill_hint else R.string.dashboard_kill_off),
                                        color = if (protection) cs.onSurfaceVariant else cs.error,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                Switch(checked = protection, enabled = editable, onCheckedChange = null)
                            }
                        }
                    }
                }
            }
            if (ready || managed) {
                item("clients") {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(if (stale) R.string.hs_last_seen else R.string.dashboard_devices), fontWeight = FontWeight.Bold, fontSize = 18.sp,
                            modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(9.dp))
                        Surface(shape = CircleShape, color = cs.primaryContainer) {
                            Text(if (stale || inventoryUnavailable) "—" else total.toString(), Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer)
                        }
                    }
                }
                if (!stale && !inventoryUnavailable && total > current.size) item("unidentified") {
                    Text(stringResource(R.string.hs_unidentified, total - current.size),
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                if (!stale && !inventoryUnavailable && total == 0) item("none") {
                    Surface(shape = panel, color = cs.surface, modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, cs.outlineVariant)) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            NetworkBadge(Icons.Rounded.Devices)
                            Text(stringResource(R.string.dashboard_empty), Modifier.weight(1f).padding(start = 14.dp),
                                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(current, key = { it }) { mac ->
                    val route = draft[mac] ?: default
                    ClientCard(mac, if (stale) null else clients[mac], options[route] ?: missingLabel,
                        route == "block", editable) { picker = mac }
                }
                if (saved.isNotEmpty()) item("saved") {
                    Row(Modifier.fillMaxWidth().clickable { savedOpen = !savedOpen }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.dashboard_previous) + " (" + saved.size + ")",
                            Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
                        Icon(if (savedOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                }
                if (savedOpen) items(saved, key = { it }) { mac ->
                    ClientCard(mac, null, options[draft.getValue(mac)] ?: missingLabel,
                        draft[mac] == "block", editable) { picker = mac }
                }
            }
        }
        if (managed || ready || state == "legacy") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (needsUpdate) Text(stringResource(R.string.vpn_update), color = cs.error)
                if (missing && ready) Text(stringResource(R.string.dashboard_missing),
                    style = MaterialTheme.typography.bodySmall, color = cs.error)
                if (pending) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.hs_pending), Modifier.weight(1f),
                        color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = onUndo, enabled = !busy) { Text(stringResource(R.string.dashboard_discard)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (managed) {
                        OutlinedButton(onClick = { onAction("stop") }, enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp), shape = buttonShape,
                            contentPadding = PaddingValues(10.dp), border = BorderStroke(1.dp, cs.error.copy(alpha = .32f)),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.error.copy(alpha = .06f), contentColor = cs.error)) {
                            Text(stringResource(R.string.dashboard_stop))
                        }
                    } else if (pending) {
                        OutlinedButton(onClick = { onAction("save") }, enabled = editable && !missing && !needsUpdate,
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp), shape = buttonShape,
                            contentPadding = PaddingValues(10.dp)) { Text(stringResource(R.string.dashboard_save)) }
                    }
                    if (state == "legacy" || stale) {
                        OutlinedButton(onClick = onRefresh, enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp), shape = buttonShape) {
                            Text(stringResource(R.string.dashboard_retry))
                        }
                    } else if (ready && (!managed || dirty || down.isNotEmpty())) {
                        Button(onClick = { onAction("start") }, enabled = editable && !missing && !needsUpdate,
                            modifier = Modifier.weight(1.35f).heightIn(min = 50.dp), shape = buttonShape,
                            contentPadding = PaddingValues(10.dp)) {
                            Text(stringResource(when {
                                !managed -> R.string.dashboard_start
                                dirty -> R.string.dashboard_apply
                                else -> R.string.dashboard_restart
                            }))
                        }
                    }
                }
            }
        }
    }
    picker?.let { target ->
        if (editable) RouteSheet(target, draft[target], options, { picker = null }) { next ->
            picker = null
            onRoute(target, next)
        }
    }
}
