package io.github.mikeyphw.iceravenx.foundation

/** UX03 presentation only. The search catalog contains static descriptions, never user data. */
object CompanionPresentation {
    data class Destination(val section: SettingsSection, val group: String, val description: String,
                           val keywords: String)

    val destinations = listOf(
        Destination(SettingsSection.ACTIVATION, "Getting started", "Turn enhancements on or off, or enter safe mode.", "enable disable framework activation safe mode"),
        Destination(SettingsSection.FEATURES, "Getting started", "Choose enhancements, pause them independently, and check reported status.", "features enable pause resume workspace tabs extensions lifecycle reload"),
        Destination(SettingsSection.APP_LINKS, "Browsing", "Choose when links open in apps and manage rules and profiles.", "app links external apps domain signer allow deny rules simulator history"),
        Destination(SettingsSection.TRANSFERS, "Browsing", "Manage downloads, transfer queues and URL routing.", "download queue retry cancel routing termux xdm profiles batch"),
        Destination(SettingsSection.APPEARANCE, "Browsing", "Customize the browser toolbar, menus, colors and gestures.", "appearance theme toolbar gestures colors menu layout"),
        Destination(SettingsSection.MEDIA, "Browsing", "Review media handoffs and choose external players.", "media video audio picture in picture vlc mpv"),
        Destination(SettingsSection.ADVANCED, "Tools and recovery", "Manage Gecko profiles, performance, compatibility and diagnostics.", "gecko font debugging memory pressure performance diagnostics report compatibility browser identity"),
        Destination(SettingsSection.RECOVERY, "Tools and recovery", "Pause enhancements, restore settings, or reset configuration.", "recovery reset restore quarantine emergency safe mode pause"),
    )

    fun route(id: String?, available: Boolean): SettingsSection =
        SettingsNavigation.sections(available).firstOrNull { it.id == id } ?: SettingsSection.OVERVIEW

    fun search(query: String, available: Boolean): List<Destination> {
        val words = query.take(128).trim().lowercase(java.util.Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val allowed = SettingsNavigation.sections(available)
        return destinations.filter { entry ->
            val haystack = "${entry.section.label} ${entry.group} ${entry.description} ${entry.keywords}".lowercase(java.util.Locale.ROOT)
            entry.section in allowed && words.all { it in haystack }
        }
    }

    fun destination(feature: Feature): SettingsSection = when (feature) {
        Feature.APP_LINKS -> SettingsSection.APP_LINKS
        Feature.DOWNLOADS, Feature.URL_ROUTING -> SettingsSection.TRANSFERS
        Feature.APPEARANCE -> SettingsSection.APPEARANCE
        Feature.MEDIA -> SettingsSection.MEDIA
        Feature.GECKO, Feature.DIAGNOSTICS, Feature.WORKSPACES, Feature.EXTENSIONS -> SettingsSection.ADVANCED
        Feature.LIFECYCLE, Feature.RELOAD -> SettingsSection.FEATURES
    }

    enum class StoredState(val title: String) {
        UNAVAILABLE("Settings unavailable"), OFF("Not selected"), PAUSED("Paused"),
        SAFE_MODE("Stored · safe mode"), DISABLED("Stored · enhancements off"), REQUESTED("Enabled in settings")
    }

    fun storedState(config: Config?, feature: Feature): StoredState = when {
        config == null -> StoredState.UNAVAILABLE
        feature !in config.features -> StoredState.OFF
        feature in config.pausedFeatures -> StoredState.PAUSED
        config.safeMode -> StoredState.SAFE_MODE
        !config.enabled -> StoredState.DISABLED
        else -> StoredState.REQUESTED
    }

    /** The report is historic, not a live heartbeat. Only matching revisions and typed codes are shown. */
    fun runtimeState(config: Config?, feature: Feature, report: Map<String, Any?>): HookStatus? {
        if (config == null || report["revision"] != config.revision || (report["received"] as? Long ?: 0L) <= 0L) return null
        val raw = report[feature.name] as? String ?: return null
        return HookStatus.entries.firstOrNull { it.name == raw }
    }

    fun runtimeLabel(status: HookStatus?): String = when (status) {
        HookStatus.ACTIVE -> "Last browser report: active"
        HookStatus.DISABLED -> "Last browser report: disabled"
        HookStatus.UNSUPPORTED -> "Last browser report: unsupported"
        HookStatus.FAILED -> "Last browser report: failed"
        HookStatus.QUARANTINED -> "Last browser report: quarantined"
        HookStatus.UNAVAILABLE -> "Last browser report: unavailable"
        null -> "No matching browser report"
    }
}
