package com.alsayed.proxy

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

class RoutingActivity : ComponentActivity() {
    private val vpnMode by lazy {
        getSharedPreferences("alsayed-ui", MODE_PRIVATE).getString("connection_mode", "vpn") == "vpn"
    }
    private val settings by lazy { VpnSettings(this) }
    private val core by lazy { CoreClient(this) }
    private val base = "/data/adb/alsayed-proxy"
    private data class App(val id: String, val title: String, val pkg: String)
    private var inventory by mutableStateOf<RoutingList?>(null)
    private var apps by mutableStateOf(emptyList<App>())
    private var busy by mutableStateOf(false)
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = getSharedPreferences("alsayed-ui", MODE_PRIVATE).getString("appearance", "system")
        setContent {
            val dark = when (theme) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            MaterialTheme(colorScheme = if (dark) DarkEmerald else LightEmerald) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                        val state = inventory
                        if (state != null) Editor(state)
                        else if (failed) {
                            Text(stringResource(if (vpnMode) R.string.vpn_apps_failed else R.string.ar_load_failed))
                            Button(onClick = { load() }) { Text(stringResource(R.string.ar_refresh)) }
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        load()
    }

    private fun load() {
        if (busy) return
        busy = true
        failed = false
        inventory = null
        if (vpnMode) {
            thread { display(runCatching { settings.inventory() }.getOrNull()) }
            return
        }
        val command = "cd '$base' || exit 1; " +
            "printf 'MODE|'; if [ -f app-mode ]; then cat app-mode || exit 1; else echo all; fi; " +
            "for t in only exclude; do if [ -f apps-\$t ]; then " +
            "sed \"s/^/SELECT|\$t|/\" apps-\$t || exit 1; fi; done; " +
            "sh ./app-inventory.sh metadata && sh ./app-inventory.sh inventory && echo END_APPS"
        core.execute(command, seconds = 160, maxOutput = 2_000_000) { reply ->
            thread { display(if (reply.ok) runCatching { RoutingList(reply.output) }.getOrNull() else null) }
        }
    }

    private fun display(state: RoutingList?) {
        val list = state?.let {
            (it.apps + it.only + it.exclude).map { id ->
                val pkg = id.substringAfter('|')
                val title = runCatching {
                    packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString()
                }.getOrDefault(pkg)
                App(id, title, pkg)
            }.sortedBy { app -> app.title.lowercase() }
        }.orEmpty()
        runOnUiThread {
            if (!isDestroyed && !isFinishing) {
                apps = list
                inventory = state
                failed = state == null
                busy = false
            }
        }
    }

    @Composable
    private fun ColumnScope.Editor(state: RoutingList) {
        val modes = mapOf("all" to R.string.ar_all, "exclude" to R.string.ar_exclude, "only" to R.string.ar_only)
        var mode by rememberSaveable { mutableStateOf(state.mode) }
        var only by rememberSaveable { mutableStateOf(ArrayList(state.only)) }
        var exclude by rememberSaveable { mutableStateOf(ArrayList(state.exclude)) }
        var search by rememberSaveable { mutableStateOf("") }
        var marked by rememberSaveable { mutableStateOf(false) }
        var showSystem by rememberSaveable { mutableStateOf(false) }
        var prompt by remember { mutableStateOf("") }
        val selected = remember(mode, only, exclude) {
            when (mode) { "only" -> only.toSet(); "exclude" -> exclude.toSet(); else -> emptySet() }
        }
        val dirty = mode != state.mode || selected != state.selection(mode)
        val editable = mode != "all"
        val visible = remember(search, marked, selected, apps, showSystem) {
            val term = search.trim()
            apps.filter { state.visible(it.id, selected, showSystem, marked) &&
                (it.title.contains(term, true) || it.pkg.contains(term, true)) }.sortedBy { if (it.id in selected) 0 else 1 }
        }
        fun close() {
            if (!busy) { if (dirty) prompt = "back" else finish() }
        }
        BackHandler { close() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { close() }, enabled = !busy) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.ar_back))
            }
            Text(stringResource(R.string.routing_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(enabled = !busy, onClick = { if (dirty) prompt = "refresh" else load() }) {
                Icon(Icons.Rounded.Refresh, stringResource(R.string.ar_refresh))
            }
        }
        TabRow(selectedTabIndex = modes.keys.indexOf(mode), containerColor = MaterialTheme.colorScheme.surface) {
            modes.forEach { (value, label) ->
                Tab(selected = mode == value, enabled = !busy,
                    onClick = { mode = value; marked = false },
                    text = { Text(stringResource(label), maxLines = 2, style = MaterialTheme.typography.labelLarge) })
            }
        }
        Text(stringResource(when (mode) {
            "exclude" -> R.string.ar_bypass_hint
            "only" -> R.string.ar_proxy_hint
            else -> R.string.ar_all_info
        }), Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(search, { search = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = if (search.isEmpty()) null else ({
                IconButton(onClick = { search = "" }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.dashboard_clear_search))
                }
            }),
            placeholder = { Text(stringResource(R.string.ar_search)) })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = showSystem, onClick = { showSystem = !showSystem },
                label = { Text(stringResource(R.string.ar_system)) })
            if (editable) {
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = marked, onClick = { marked = !marked },
                    label = { Text(stringResource(R.string.ar_selected)) })
            }
        }
        Text(if (editable) stringResource(R.string.ar_count, selected.size, visible.size)
            else stringResource(R.string.ar_total, visible.size), style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (visible.isEmpty()) item { Text(stringResource(R.string.ar_empty)) }
            else items(visible, key = { it.id }) { app ->
                val checked = app.id in selected
                Row(Modifier.fillMaxWidth().clickable(enabled = editable && !busy) {
                    val next = ArrayList(selected)
                    if (checked) next.remove(app.id) else next.add(app.id)
                    if (mode == "only") only = next else exclude = next
                }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app.pkg)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(app.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(app.pkg + " · " + app.id.substringBefore('|'), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (app.id in state.system) Text(stringResource(R.string.ar_badge), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    if (editable) Checkbox(checked = checked, onCheckedChange = null)
                }
                HorizontalDivider(Modifier.padding(start = 48.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            item { Text(stringResource(if (vpnMode) R.string.vpn_apps_hint else R.string.routing_shared), style = MaterialTheme.typography.bodySmall) }
        }
        if (mode == "only" && selected.isEmpty()) Text(stringResource(if (vpnMode) R.string.vpn_choose_app else R.string.ar_none), color = MaterialTheme.colorScheme.error)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(onClick = { prompt = "save" }, enabled = !busy && dirty && !(vpnMode && mode == "only" && selected.isEmpty()),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 50.dp), shape = RoundedCornerShape(16.dp)) {
            Text(stringResource(if (vpnMode) R.string.vpn_save_apps else R.string.ar_apply))
        }
        if (prompt.isNotEmpty()) {
            val saving = prompt == "save"
            AlertDialog(onDismissRequest = { prompt = "" },
                title = { Text(stringResource(if (!saving) R.string.ar_discard else if (vpnMode) R.string.vpn_save_apps else R.string.ar_apply)) },
                text = { Text(if (saving) stringResource(if (vpnMode) R.string.vpn_apps_confirm else R.string.ar_confirm, stringResource(modes.getValue(mode)), selected.size)
                    else stringResource(R.string.ar_unsaved)) },
                dismissButton = { TextButton(onClick = { prompt = "" }) { Text(stringResource(R.string.cancel)) } },
                confirmButton = {
                    TextButton(onClick = {
                        val action = prompt
                        prompt = ""
                        when (action) {
                            "refresh" -> load()
                            "back" -> finish()
                            "save" -> save(state.request(mode, selected))
                        }
                    }) { Text(stringResource(if (!saving) R.string.ar_discard else if (vpnMode) R.string.vpn_save_apps else R.string.ar_apply)) }
                })
        }
    }

    @Composable
    private fun AppIcon(pkg: String) {
        val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, pkg) {
            value = withContext(Dispatchers.IO) {
                runCatching { packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            }
        }
        Box(Modifier.size(36.dp)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
    }

    private fun save(payload: String) {
        busy = true
        if (vpnMode) {
            thread {
                val ok = runCatching { settings.save(payload, true) }.getOrDefault(false)
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    busy = false
                    Toast.makeText(this, if (ok) R.string.vpn_apps_saved else R.string.vpn_apps_failed, Toast.LENGTH_LONG).show()
                    if (ok) finish()
                }
            }
            return
        }
        core.execute("sh '$base/tool.sh' app-save", stdin = payload, seconds = 160) { result ->
            if (result.ok) settings.save(payload, false)
            busy = false
            if (!isDestroyed && !isFinishing) {
                Toast.makeText(this, if (result.ok) R.string.ar_saved else R.string.ar_failed, Toast.LENGTH_LONG).show()
                if (result.ok) finish()
            }
        }
    }
}
