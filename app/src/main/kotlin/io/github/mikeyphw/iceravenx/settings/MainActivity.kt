package io.github.mikeyphw.iceravenx.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = (application as CoreApplication).controller
        val initial = MediaPresentationRoute.initial(intent?.action)
        setContent { SettingsScreen(settings, initial) }
    }
    override fun onResume() { super.onResume(); (application as CoreApplication).controller.refresh() }
}

@Composable private fun SettingsScreen(settings: SettingsController, initial: SettingsSection) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val diagnosticPrefs = remember { context.getSharedPreferences(DiagnosticsProvider.STORE, Context.MODE_PRIVATE) }
    val advancedPrefs = remember { context.getSharedPreferences(DiagnosticsProvider.ADVANCED, Context.MODE_PRIVATE) }
    var generation by remember { mutableIntStateOf(0) }
    DisposableEffect(diagnosticPrefs, advancedPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> generation++ }
        diagnosticPrefs.registerOnSharedPreferenceChangeListener(listener)
        advancedPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            diagnosticPrefs.unregisterOnSharedPreferenceChangeListener(listener)
            advancedPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val report = remember(generation) { diagnosticPrefs.all.toMap() }
    val config = settings.config
    var routeId by rememberSaveable { mutableStateOf(initial.id) }
    val selected = CompanionPresentation.route(routeId, config != null)
    val sections = SettingsNavigation.sections(config != null)
    // An invalidated route falls back to Overview and does not reopen automatically on reconnect.
    LaunchedEffect(selected, routeId) { if (routeId != selected.id) routeId = selected.id }
    val navigate: (SettingsSection) -> Unit = { section ->
        focus.clearFocus(force = true)
        routeId = CompanionPresentation.route(section.id, config != null).id
    }
    BackHandler(enabled = selected != SettingsSection.OVERVIEW) { navigate(SettingsSection.OVERVIEW) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(selected, generation, config?.revision) {
        now = System.currentTimeMillis()
        if (selected == SettingsSection.ADVANCED) while (true) {
            kotlinx.coroutines.delay(2000)
            now = System.currentTimeMillis()
        }
    }
    val advanced = remember(generation, config?.revision, now) {
        try {
            advancedPrefs.getString("report", null)?.let(AdvancedReportCodec::decode)
                ?.takeIf { it.revision == config?.revision && now - it.received in -5000L..30000L }
        } catch (_: Exception) { null }
    }
    val version = remember(context) {
        try { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
        catch (_: Exception) { "" }
    }
    var confirm by remember { mutableStateOf<RecoveryAction?>(null) }
    IcxTheme {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
            IcxPageBar(selected) { navigate(SettingsSection.OVERVIEW) }
        }) { padding ->
            // Only the selected page is laid out; keyed siblings retain in-memory reviewed drafts.
            // A configuration disconnect removes protected pages, just as before UX03.
            IcxRouteHost(sections, selected, Modifier.fillMaxSize().padding(padding)) { section ->
                when (section) {
                    SettingsSection.OVERVIEW -> {
                        CompanionDashboard(settings.connected, config, settings.message, version, navigate)
                    }
                    SettingsSection.ACTIVATION -> {
                        IcxHeading("Enhancements")
                        IcxConnectionCard(ConnectionPresentation.from(settings.connected, config != null), settings.message,
                            "Target: ${TargetProfile.VERSION} · ARM64 supplied APK")
                        IcxToggleRow("Enable enhancements", "Off preserves ordinary browser behavior.", config?.enabled == true, config != null) { v ->
                            settings.update { it.edit(enabled = v) }
                        }
                        IcxToggleRow("Safe mode", "Stops every enhancement without removing configuration.", config?.safeMode != false, config != null) { v ->
                            settings.update { it.edit(safeMode = v) }
                        }
                        IcxNotice("Configuration and activation are separate", "Stored settings take effect only on an admitted browser with a working framework and eligible feature hooks.")
                        OutlinedButton(onClick = { navigate(SettingsSection.FEATURES) }, modifier = Modifier.fillMaxWidth()) { Text("Choose features") }
                    }
                    SettingsSection.FEATURES -> CompanionFeatures(settings, config, report, navigate)
                    SettingsSection.APP_LINKS -> if (config != null) AppLinksSettings(settings, config, selected == SettingsSection.APP_LINKS)
                    SettingsSection.TRANSFERS -> if (config != null) B03SettingsScreen(settings, config, selected == SettingsSection.TRANSFERS)
                    SettingsSection.APPEARANCE -> if (config != null) AppearanceSettingsScreen(settings, config)
                    SettingsSection.MEDIA -> if (config != null) MediaSettingsScreen(config, selected == SettingsSection.MEDIA) { settings.config }
                    SettingsSection.ADVANCED -> if (config != null) {
                        AdvancedSettingsScreen(settings,config,advanced)
                        if (config.allows(Feature.EXTENSIONS)) IcxNotice("Extensions", "In Iceraven’s normal browsing mode, open Add-ons, then the overflow menu → IceravenX extension dashboard. Native add-on details retain stock private browsing controls.")
                        if (config.allows(Feature.WORKSPACES)) IcxNotice("Workspaces", "Open Iceraven’s native tab tray and tap Workspaces. Private groups require an unlocked matching private browsing mode. Workspace data stays in the browser; no cookie isolation is implied.")
                    }
                    SettingsSection.RECOVERY -> {
                        IcxHeading("Recovery and safety")
                        IcxNotice("Protect browser data", "Repeated incomplete hook activation is quarantined. A browser crash is not automatically attributed to this module.")
                        if (config != null) {
                            Text("${config.pausedFeatures.size} features paused · ${config.features.size} selected")
                            OutlinedButton(onClick = { navigate(SettingsSection.FEATURES) }, modifier = Modifier.fillMaxWidth()) { Text("Manage individual pauses") }
                        }
                        RecoveryAction.entries.forEach { action ->
                            OutlinedButton(onClick = { confirm = action },
                                enabled = if (action == RecoveryAction.CLEAR) config != null else settings.connected,
                                modifier = Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)) { Text(action.title) }
                        }
                        Text("Device and release qualification require separate acceptance.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        confirm?.let { action ->
            IcxConfirmDialog(action.title, action.description, onConfirm = {
                when (action) {
                    RecoveryAction.CLEAR -> settings.update { it.edit(resetRecovery = true) }
                    RecoveryAction.RESTORE -> settings.restore()
                    RecoveryAction.RESET -> settings.reset()
                }
                confirm = null
            }, onDismiss = { confirm = null })
        }
    }
}

private enum class RecoveryAction(val title: String, val description: String) {
    CLEAR("Clear feature quarantine", "Allow another activation attempt. This does not delete browser data."),
    RESTORE("Restore last valid settings", "Restore the last valid configuration with enhancements off and safe mode on. Browser data is not deleted."),
    RESET("Reset configuration", "Replace IceravenX settings with safe defaults, with enhancements off. Browser data is not deleted.")
}
