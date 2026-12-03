package io.github.mikeyphw.iceravenx.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*

@Composable internal fun CompanionDashboard(connected: Boolean, config: Config?, message: String, version: String,
                                           navigate: (SettingsSection) -> Unit) {
    var query by remember { mutableStateOf("") }
    IcxHeading(if (version.isNotEmpty()) "Browser enhancements · $version" else "Browser enhancements")
    IcxConnectionCard(ConnectionPresentation.from(connected, config != null), message,
        "Target: ${TargetProfile.VERSION} · ARM64 supplied APK")
    if (config != null) {
        IcxNotice("Stored configuration", when {
            config.safeMode -> "Safe mode is on. Enhancements are stopped."
            !config.enabled -> "Enhancements are off."
            else -> "Enhancements are enabled in settings; browser activation requires readback."
        } + " ${config.features.size} selected · ${config.pausedFeatures.size} paused.")
    } else {
        IcxNotice("Feature settings unavailable", "Connect the framework and load a valid configuration to edit detailed settings. Recovery remains available.")
    }
    OutlinedTextField(query, { query = it.take(128) }, label = { Text("Search settings") },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
        trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("Clear") } })
    val results = CompanionPresentation.search(query, config != null)
    if (results.isEmpty()) IcxNotice("No matching settings", "Try another term or clear the search.")
    results.groupBy { it.group }.forEach { (group, entries) ->
        IcxHeading(group)
        entries.forEach { destination ->
            IcxDestinationCard(destination.section.label, destination.description) { navigate(destination.section) }
        }
    }
}

@Composable internal fun CompanionFeatures(settings: SettingsController, config: Config?, report: Map<String, Any?>,
                                          navigate: (SettingsSection) -> Unit) {
    IcxHeading("Choose and manage features")
    Text("Selection and pause are stored settings. The last browser report is historical, not a live health check.", style = MaterialTheme.typography.bodyMedium)
    if (config == null) IcxNotice("Read-only", "Connect the framework and load a valid configuration to make changes.")
    Feature.entries.forEach { f ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(UiMetrics.CONTENT.dp), verticalArrangement = Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
                IcxToggleRow(f.label, CompanionPresentation.storedState(config, f).title,
                    f in (config?.features ?: emptySet()), config != null) { v ->
                    settings.update { it.edit(features = if (v) it.features + f else it.features - f) }
                }
                Text(CompanionPresentation.runtimeLabel(CompanionPresentation.runtimeState(config, f, report)),
                    style = MaterialTheme.typography.bodySmall)
                if (config != null && f in config.features) {
                    IcxToggleRow("Pause ${f.label}", "Keep its settings while stopping this feature.", f in config.pausedFeatures, true) { v ->
                        settings.update { current ->
                            // A concurrent native edit may have removed this feature. Never reselect it.
                            require(f in current.features)
                            current.edit(pausedFeatures = if (v) current.pausedFeatures + f else current.pausedFeatures - f)
                        }
                    }
                }
                val destination = CompanionPresentation.destination(f)
                if (config != null && destination != SettingsSection.FEATURES) {
                    TextButton(onClick = { navigate(destination) }, modifier = Modifier.heightIn(min = UiMetrics.TOUCH.dp)) {
                        Text("Open ${destination.label} settings")
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = { navigate(SettingsSection.RECOVERY) }, modifier = Modifier.fillMaxWidth()) { Text("Recovery options") }
}

/** Only the already validated, revision-bound sanitized report is presented here. */
@Composable internal fun CompanionDiagnosticCard(report: AdvancedReport?, copy: () -> Unit) {
    if (report == null) {
        IcxNotice("Browser report unavailable", "Open the admitted browser and enable the relevant features. No fresh, matching report has been received.")
        return
    }
    var details by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(UiMetrics.CONTENT.dp), verticalArrangement = Arrangement.spacedBy(UiMetrics.COMPACT.dp)) {
            IcxHeading("Browser diagnostics")
            Text("Matching configuration · revision ${report.revision}", style = MaterialTheme.typography.titleMedium)
            Text("Received ${java.util.Date(report.received)}", style = MaterialTheme.typography.bodySmall)
            val issues = report.readings.filterValues { it.state == GeckoState.RESTORE_FAILED || it.state == GeckoState.CONFLICT }
            if (issues.isNotEmpty()) {
                IcxNotice("Settings need attention", "${issues.size} override conflicts or restoration failures. Review stock settings; restart the browser if restoration fails.")
                issues.forEach { (key, value) -> Text("${key.label}: ${value.state}") }
            }
            report.performance?.let { p ->
                fun mib(n: Long) = if (n < 0) "Unavailable" else "${n / 1048576} MiB"
                Text(if (p.lowMemory) "System reports low memory" else "No low-memory flag in this sample")
                Text("Java heap: ${mib(p.heapUsed)} / ${mib(p.heapMax)}")
                Text("Available system memory: ${mib(p.availableMemory)} / ${mib(p.totalMemory)}")
            }
            OutlinedButton(onClick = { details = !details }, modifier = Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)) {
                Text(if (details) "Hide detailed measurements" else "Show detailed measurements")
            }
            if (details) {
                report.performance?.let { p ->
                    Text("Pressure events: ${p.pressureEvents} · trim level: ${p.trimLevel}")
                    Text("Eligible tabs: ${if (p.eligibleTabs < 0) "Unavailable" else p.eligibleTabs} · suspension requests: ${p.suspendRequests} · immediate observed: ${p.suspendObserved}")
                    Text("Recent recorded main-process crash exits (up to 16 records): ${if (p.exitCrashes < 0) "Unavailable" else p.exitCrashes}. Not attributed to this module.")
                }
                report.counts.forEach { (area, count) ->
                    Text("${area.name}: ${count.events} events · ${count.samples} timing samples · mean ${if (count.samples > 0) count.totalNanos / count.samples / 1000 else 0} µs · max ${count.maxNanos / 1000} µs")
                }
            }
            OutlinedButton(onClick = copy, modifier = Modifier.fillMaxWidth().heightIn(min = UiMetrics.TOUCH.dp)) { Text("Copy sanitized report") }
        }
    }
}
