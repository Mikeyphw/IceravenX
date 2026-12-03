package io.github.mikeyphw.iceravenx.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** No clipboard read or native URL import. Discover only from a manually reviewed W03 envelope. */
@Composable internal fun MediaSettingsScreen(config: Config, visible: Boolean, currentConfig: () -> Config?) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var approved by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var reviewed by remember { mutableStateOf<MediaHandoff?>(null) }
    var reviewRevision by remember { mutableStateOf<Long?>(null) }
    var handlers by remember { mutableStateOf<List<ExternalRouteHandler>>(emptyList()) }
    var selected by remember { mutableStateOf<ExternalRouteHandler?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var discoveryEpoch by remember { mutableLongStateOf(0L) }
    fun clearReview() {
        discoveryEpoch++; reviewed = null; reviewRevision = null; handlers = emptyList(); selected = null
        confirm = false; loading = false; query = ""; status = ""
    }
    LaunchedEffect(config.revision, visible) {
        approved = false; clearReview()
        if (!config.allows(Feature.MEDIA)) text = ""
    }
    val available = visible && config.allows(Feature.MEDIA)
    // Cancellation and exact review binding prevent a late discovery result from restoring a stale chooser.
    LaunchedEffect(reviewed, reviewRevision, discoveryEpoch, config.revision, visible) {
        val request = reviewed ?: return@LaunchedEffect
        val revision = reviewRevision; val epoch = discoveryEpoch
        if (!available || revision != config.revision || currentConfig() != config) return@LaunchedEffect
        loading = true
        val found = withContext(Dispatchers.IO) {
            try { MediaPlayers.discover(context, request) } catch (_: Exception) { emptyList() }
        }
        if (reviewed == request && reviewRevision == revision && discoveryEpoch == epoch && available && currentConfig() == config) {
            handlers = found; loading = false
            status = if (found.isEmpty()) "No eligible installed player. Use the browser or install a compatible player." else "${found.size} eligible players · Select one to review"
        }
    }
    IcxHeading("Native media controls")
    IcxNotice("In Iceraven", "Open the Browser menu → IceravenX media controls, or tap the active media control. The browser owns playback, audio focus and media protection.")
    IcxHeading("External player")
    if (!available) IcxNotice("Media unavailable", "Enable Native media dashboard in Features before opening a reviewed handoff.")
    OutlinedTextField(value = text, onValueChange = { v -> if (v.length <= 4110) { text = v; approved = false; clearReview() } },
        label = { Text("Paste a W03 handoff manually") }, modifier = Modifier.fillMaxWidth(), enabled = available)
    Row(Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp).toggleable(
        value = approved, enabled = available, role = Role.Checkbox, onValueChange = { approved = it; clearReview() }),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = approved, onCheckedChange = null, enabled = available)
        Text("I reviewed this direct HTTPS media URL and recognize it as public and unprotected.", Modifier.weight(1f))
    }
    Button(onClick = {
        val h = try { MediaHandoff.decode(text) } catch (_: Exception) { null }
        clearReview()
        if (h == null) status = "Invalid, opaque or sensitive media source"
        else { reviewed = h; reviewRevision = config.revision; loading = true; status = "Discovering installed players…" }
    }, enabled = available && approved&&text.isNotEmpty() && !loading,
        modifier = Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)) { Text("Discover installed players") }
    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (handlers.isNotEmpty()) {
        OutlinedTextField(query, { query = it.take(128); selected = null }, label = { Text("Filter players") },
            singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = available)
        val filtered = handlers.filter { it.label.contains(query, ignoreCase = true) || it.app.pkg.contains(query, ignoreCase = true) }
        if (filtered.isEmpty()) Text("No matching player")
        for (handler in filtered) {
            Card(Modifier.fillMaxWidth().selectable(selected = selected == handler, enabled = available,
                role = Role.RadioButton, onClick = { selected = handler; confirm = false })) {
                Row(Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp).padding(UiMetrics.COMPACT.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selected == handler, onClick = null, enabled = available)
                    Column(Modifier.weight(1f).padding(UiMetrics.COMPACT.dp)) {
                        Text(handler.label.ifBlank { handler.app.pkg }, style = MaterialTheme.typography.titleMedium)
                        Text(handler.app.pkg, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Button(onClick = { confirm = true }, enabled = available && selected != null && reviewRevision == config.revision,
            modifier = Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)) { Text("Review selected player") }
    }
    val h = reviewed; val player = selected
    if (visible && available && confirm && approved && h != null && player != null && reviewRevision == config.revision) {
        AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Open in ${player.label.ifBlank { player.app.pkg }}?") },
            text = { Text("${h.url}\n\n${player.component.flattenToShortString()}\n\nThe selected app may contact the media server. Browser cookies and headers are not transferred.") },
            confirmButton = { TextButton(onClick = {
                // Consume before launch; never retry an uncertain external dispatch automatically.
                val allowed = visible && currentConfig() == config && config.allows(Feature.MEDIA) && approved && reviewRevision == config.revision && player in handlers && selected == player && reviewed == h && confirm
                clearReview(); approved = false; text = ""
                status = if (allowed) MediaPlayers.launch(context, h, player).name else "REFUSED"
            }) { Text("Open") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}
