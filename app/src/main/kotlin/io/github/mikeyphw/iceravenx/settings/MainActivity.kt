package io.github.mikeyphw.iceravenx.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = (application as CoreApplication).controller
        setContent { SettingsScreen(settings) }
    }
    override fun onResume() { super.onResume(); (application as CoreApplication).controller.refresh() }
}
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable private fun SettingsScreen(settings: SettingsController) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val color = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) darkColorScheme() else lightColorScheme()
    val diagnosticPrefs = remember { context.getSharedPreferences(DiagnosticsProvider.STORE, Context.MODE_PRIVATE) }
    val advancedPrefs=remember { context.getSharedPreferences(DiagnosticsProvider.ADVANCED,Context.MODE_PRIVATE) }
    var generation by remember { mutableIntStateOf(0) }
    DisposableEffect(diagnosticPrefs,advancedPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> generation++ }
        diagnosticPrefs.registerOnSharedPreferenceChangeListener(listener)
        advancedPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { diagnosticPrefs.unregisterOnSharedPreferenceChangeListener(listener);advancedPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val report = remember(generation) { diagnosticPrefs.all.toMap() }
    val config = settings.config
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();kotlinx.coroutines.delay(2000)}}
    val advanced=remember(generation,config?.revision,now){try{advancedPrefs.getString("report",null)?.let(AdvancedReportCodec::decode)?.takeIf{it.revision==config?.revision&&now-it.received in -5000L..30000L}}catch(_:Exception){null}}
    var confirm by remember { mutableStateOf<String?>(null) }
    MaterialExpressiveTheme(colorScheme = color) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("IceravenX", style = MaterialTheme.typography.displaySmall)
                Text("Gecko settings and performance · 0.9.0", style = MaterialTheme.typography.titleMedium)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (settings.connected) "Framework connected" else "Framework unavailable", style = MaterialTheme.typography.titleLarge)
                        Text(settings.message)
                        Text("Target: ${TargetProfile.VERSION} · ARM64 supplied APK", style = MaterialTheme.typography.bodySmall)
                        Text("Other builds are not admitted automatically.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("Activation", style = MaterialTheme.typography.titleLarge)
                ToggleRow("Enable enhancements", "Off preserves ordinary browser behavior.", config?.enabled == true, config != null) { v -> settings.update { it.edit(enabled = v) } }
                ToggleRow("Safe mode", "Stops every enhancement without removing configuration.", config?.safeMode != false, config != null) { v -> settings.update { it.edit(safeMode = v) } }
                Text("Features", style = MaterialTheme.typography.titleLarge)
                Feature.entries.forEach { f ->
                    val current = report["revision"] == config?.revision && report["received"] != null
                    val last = report[f.name] as? String
                    ToggleRow(f.label, if (current && last != null) "Last runtime report: $last" else "No matching runtime report", f in (config?.features ?: emptySet()), config != null) { v ->
                        settings.update { it.edit(features = if (v) it.features + f else it.features - f) }
                    }
                }
                if (config != null) {
                    AppLinksSettings(settings, config); B03SettingsScreen(settings, config); AppearanceSettingsScreen(settings, config); MediaSettingsScreen(config); AdvancedSettingsScreen(settings,config,advanced)
                    if(config.allows(Feature.EXTENSIONS)) Text("In Iceraven’s normal browsing mode, open Add-ons, then the overflow menu → IceravenX extension dashboard. Native add-on details retain their stock private browsing controls.")
                    if(config.allows(Feature.WORKSPACES)) Text("Open Iceraven’s native tab tray and tap Workspaces. Private groups require an unlocked matching private browsing mode. Workspace data stays in the browser; no cookie isolation is implied.")
                }
                Text("Recovery", style = MaterialTheme.typography.titleLarge)
                Text("Repeated incomplete hook activation is quarantined. A browser crash is not automatically attributed to this module.")
                if(config!=null)config.features.sortedBy{it.name}.forEach{f->ToggleRow("Pause ${f.label}","Keep stored settings; stop this feature independently.",f in config.pausedFeatures,true){v->settings.update{it.edit(pausedFeatures=if(v)it.pausedFeatures+f else it.pausedFeatures-f)}}}
                OutlinedButton(onClick = { confirm = "Clear feature quarantine" }, enabled = config != null, modifier = Modifier.fillMaxWidth()) { Text("Clear feature quarantine") }
                OutlinedButton(onClick = { confirm = "Restore last valid settings" }, enabled = settings.connected, modifier = Modifier.fillMaxWidth()) { Text("Restore last valid settings") }
                OutlinedButton(onClick = { confirm = "Reset configuration" }, enabled = settings.connected, modifier = Modifier.fillMaxWidth()) { Text("Reset configuration") }
                HorizontalDivider()
                Text("Planned enhancements", style = MaterialTheme.typography.titleLarge)
                Text("Consolidated security and release qualification remain planned.")
            }
        }
        confirm?.let { action ->
            AlertDialog(onDismissRequest = { confirm = null }, title = { Text(action) },
                text = { Text("This changes only IceravenX settings or recovery state. Browser data will not be deleted.") },
                confirmButton = { TextButton(onClick = {
                    when (action) {
                        "Clear feature quarantine" -> settings.update { it.edit(resetRecovery = true) }
                        "Restore last valid settings" -> settings.restore()
                        "Reset configuration" -> settings.reset()
                    }; confirm = null
                }) { Text("Confirm") } }, dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } })
        }
    }
}
@Composable private fun ToggleRow(title: String, description: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(description, style = MaterialTheme.typography.bodySmall) }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
