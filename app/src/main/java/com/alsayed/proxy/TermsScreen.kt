package com.alsayed.proxy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun TermsWelcome(onAccept: (Boolean, Boolean) -> Unit, onExit: () -> Unit) {
    var accepted by rememberSaveable { mutableStateOf(false) }
    var share by rememberSaveable { mutableStateOf(false) }
    var reading by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background))
    if (reading) {
        TermsDocument(share, close = { reading = false }) {
            share = it
            reading = false
        }
        return
    }
    AlertDialog(
        onDismissRequest = onExit,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { Icon(Icons.Rounded.Security, null, tint = colors.primary) },
        title = { Text(stringResource(R.string.dashboard_title)) },
        text = {
            val prefix = stringResource(R.string.terms_accept)
            val title = stringResource(R.string.terms_title)
            val styles = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
            Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = accepted, onCheckedChange = { accepted = it },
                    modifier = Modifier.semantics { contentDescription = "$prefix $title" })
                Text(buildAnnotatedString {
                    append("$prefix ")
                    withLink(LinkAnnotation.Clickable("terms", styles) { reading = true }) { append(title) }
                }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {
            Button(enabled = accepted, onClick = { onAccept(accepted, share) },
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.continue_action)) }
        }
    )
}

@Composable
internal fun TermsDocument(initialSharing: Boolean, close: () -> Unit, done: (Boolean) -> Unit) {
    var sharing by rememberSaveable(initialSharing) { mutableStateOf(initialSharing) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cancel))
                    }
                    Text(stringResource(R.string.terms_title), style = MaterialTheme.typography.titleLarge)
                }
                HorizontalDivider()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    TermsSection(R.string.terms_use, R.string.terms_use_body)
                    TermsSection(R.string.terms_network, R.string.terms_network_body)
                    TermsSection(R.string.terms_storage, R.string.terms_storage_body)
                    Column {
                        TermsSection(R.string.terms_admin, R.string.terms_admin_body)
                        Row(Modifier.fillMaxWidth().toggleable(value = sharing, role = Role.Checkbox,
                            onValueChange = { sharing = it }).heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = sharing, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.terms_share))
                        }
                    }
                    TermsSection(R.string.terms_choices, R.string.terms_choices_body)
                }
                HorizontalDivider()
                Button(onClick = { done(sharing) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(stringResource(R.string.done))
                }
            }
        }
    }
}

@Composable
private fun TermsSection(title: Int, body: Int) {
    Column {
        Text(stringResource(title), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
