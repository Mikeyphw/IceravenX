package io.github.mikeyphw.iceravenx.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = (application as CoreApplication).controller
        setContent { SettingsScreen(settings) }
    }
    override fun onResume() { super.onResume(); (application as CoreApplication).controller.refresh() }
}
@Composable private fun SettingsScreen(settings: SettingsController) {
    val context = LocalContext.current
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
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val offsets = remember(config != null) { mutableMapOf<SettingsSection, Int>() }
    val rememberOffset: (SettingsSection, Int) -> Unit = { section, offset -> offsets[section] = offset }
    val version = remember(context) {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
        catch (_: Exception) { "" }
    }
    IcxTheme {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
            IcxTopBar(SettingsNavigation.sections(config != null)) { section ->
                SettingsNavigation.targetOffset(section, config != null, offsets, scroll.maxValue)?.let { target ->
                    scope.launch { scroll.scrollTo(target) }
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(UiMetrics.PAGE.dp),
                   verticalArrangement = Arrangement.spacedBy(UiMetrics.SECTION.dp)) {
                IcxSection(SettingsSection.OVERVIEW, rememberOffset) {
                    IcxHeading("Overview")
                    Text(if (version.isNotEmpty()) "Browser enhancements · $version" else "Browser enhancements",
                         style = MaterialTheme.typography.bodyMedium)
                    IcxConnectionCard(ConnectionPresentation.from(settings.connected, config != null), settings.message,
                                      "Target: ${TargetProfile.VERSION} · ARM64 supplied APK")
                }
                IcxSection(SettingsSection.ACTIVATION, rememberOffset) {
                    IcxHeading("Activation")
                    IcxToggleRow("Enable enhancements", "Off preserves ordinary browser behavior.", config?.enabled == true, config != null) { v -> settings.update { it.edit(enabled = v) } }
                    IcxToggleRow("Safe mode", "Stops every enhancement without removing configuration.", config?.safeMode != false, config != null) { v -> settings.update { it.edit(safeMode = v) } }
                }
                IcxSection(SettingsSection.FEATURES, rememberOffset) {
                    IcxHeading("Features")
                    Feature.entries.forEach { f ->
                        val current = report["revision"] == config?.revision && report["received"] != null
                        val last = report[f.name] as? String
                        IcxToggleRow(f.label, if (current && last != null) "Last runtime report: $last" else "No matching runtime report", f in (config?.features ?: emptySet()), config != null) { v ->
                            settings.update { it.edit(features = if (v) it.features + f else it.features - f) }
                        }
                    }
                }
                if (config != null) {
                    IcxSection(SettingsSection.APP_LINKS, rememberOffset) { AppLinksSettings(settings, config) }
                    IcxSection(SettingsSection.TRANSFERS, rememberOffset) { B03SettingsScreen(settings, config) }
                    IcxSection(SettingsSection.APPEARANCE, rememberOffset) { AppearanceSettingsScreen(settings, config) }
                    IcxSection(SettingsSection.MEDIA, rememberOffset) { MediaSettingsScreen(config) }
                    IcxSection(SettingsSection.ADVANCED, rememberOffset) {
                        AdvancedSettingsScreen(settings,config,advanced)
                        if(config.allows(Feature.EXTENSIONS)) Text("In Iceraven’s normal browsing mode, open Add-ons, then the overflow menu → IceravenX extension dashboard. Native add-on details retain their stock private browsing controls.")
                        if(config.allows(Feature.WORKSPACES)) Text("Open Iceraven’s native tab tray and tap Workspaces. Private groups require an unlocked matching private browsing mode. Workspace data stays in the browser; no cookie isolation is implied.")
                    }
                } else {
                    IcxNotice("Feature settings unavailable", "Connect the framework and load a valid configuration to edit features. Recovery remains available below.")
                }
                IcxSection(SettingsSection.RECOVERY, rememberOffset) {
                    IcxHeading("Recovery")
                    Text("Repeated incomplete hook activation is quarantined. A browser crash is not automatically attributed to this module.")
                    if(config!=null)config.features.sortedBy{it.name}.forEach{f->IcxToggleRow("Pause ${f.label}","Keep stored settings; stop this feature independently.",f in config.pausedFeatures,true){v->settings.update{it.edit(pausedFeatures=if(v)it.pausedFeatures+f else it.pausedFeatures-f)}}}
                    OutlinedButton(onClick = { confirm = "Clear feature quarantine" }, enabled = config != null, modifier = Modifier.fillMaxWidth()) { Text("Clear feature quarantine") }
                    OutlinedButton(onClick = { confirm = "Restore last valid settings" }, enabled = settings.connected, modifier = Modifier.fillMaxWidth()) { Text("Restore last valid settings") }
                    OutlinedButton(onClick = { confirm = "Reset configuration" }, enabled = settings.connected, modifier = Modifier.fillMaxWidth()) { Text("Reset configuration") }
                }
                HorizontalDivider()
                Text("Device and release qualification require separate acceptance.", style = MaterialTheme.typography.bodySmall)
            }
        }
        confirm?.let { action ->
            IcxConfirmDialog(action, "This changes only IceravenX settings or recovery state. Browser data will not be deleted.", onConfirm = {
                when (action) {
                    "Clear feature quarantine" -> settings.update { it.edit(resetRecovery = true) }
                    "Restore last valid settings" -> settings.restore()
                    "Reset configuration" -> settings.reset()
                }
                confirm = null
            }, onDismiss = { confirm = null })
        }
    }
}
