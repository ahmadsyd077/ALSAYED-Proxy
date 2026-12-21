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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun TermsWelcome(onAccept: (Boolean, Boolean) -> Unit, onExit: () -> Unit) {
    var includeMetadata by rememberSaveable(ConsentState.VERSION) { mutableStateOf(false) }
    var reading by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background))
    if (reading) {
        TermsDocument(close = { reading = false })
        return
    }
    AlertDialog(
        onDismissRequest = onExit,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { Icon(Icons.Rounded.Security, null, tint = colors.primary) },
        title = { Text(stringResource(R.string.dashboard_title)) },
        text = {
            val label = stringResource(R.string.terms_accept)
            val styles = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
            Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeMetadata, onCheckedChange = { includeMetadata = it },
                    modifier = Modifier.semantics { contentDescription = label })
                Text(buildAnnotatedString {
                    val begin = label.indexOf('"')
                    val end = label.lastIndexOf('"')
                    val link = LinkAnnotation.Clickable("terms", styles) { reading = true }
                    if (begin >= 0 && end > begin) {
                        append(label.substring(0, begin))
                        withLink(link) { append(label.substring(begin, end + 1)) }
                        append(label.substring(end + 1))
                    } else withLink(link) { append(label) }
                }, modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr))
            }
        },
        confirmButton = {
            Button(onClick = { onAccept(true, includeMetadata) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (includeMetadata) R.string.continue_action else R.string.terms_without_sharing))
            }
        }
    )
}

@Composable
internal fun TermsDocument(initialSharing: Boolean = false, close: () -> Unit, done: ((Boolean) -> Unit)? = null) {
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
                        if (done != null) {
                            Row(Modifier.fillMaxWidth().toggleable(value = sharing, role = Role.Switch,
                                onValueChange = { sharing = it }).heightIn(min = 52.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.terms_share), Modifier.weight(1f))
                                Spacer(Modifier.width(12.dp))
                                Switch(checked = sharing, onCheckedChange = null)
                            }
                        }
                    }
                    TermsSection(R.string.terms_choices, R.string.terms_choices_body)
                }
                HorizontalDivider()
                Button(onClick = { if (done == null) close() else done(sharing) },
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
