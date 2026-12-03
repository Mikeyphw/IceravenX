package io.github.mikeyphw.iceravenx.foundation

/** UX01: platform-independent presentation tokens. No settings, hooks or runtime writes. */
object UiMetrics {
    const val SMALL = 4
    const val COMPACT = 8
    const val CORNER = 12
    const val CONTENT = 16
    const val PAGE = 20
    const val SECTION = 24
    const val TOUCH = 48
}

/** Stable identities, not display text or ordinals. This is an internal presentation route. */
enum class SettingsSection(val id: String, val label: String, val requiresConfiguration: Boolean = false) {
    OVERVIEW("overview", "Overview"),
    ACTIVATION("activation", "Activation"),
    FEATURES("features", "Features"),
    APP_LINKS("app-links", "App links", true),
    TRANSFERS("transfers", "Downloads & routing", true),
    APPEARANCE("appearance", "Appearance", true),
    MEDIA("media", "Media", true),
    ADVANCED("advanced", "Gecko & diagnostics", true),
    RECOVERY("recovery", "Recovery")
}

object SettingsNavigation {
    fun sections(configurationAvailable: Boolean): List<SettingsSection> =
        SettingsSection.entries.filter { configurationAvailable || !it.requiresConfiguration }

    /** Resolve against currently composed destinations. Stale/hidden routes do not navigate. */
    fun targetOffset(section: SettingsSection, configurationAvailable: Boolean,
                     offsets: Map<SettingsSection, Int>, maximum: Int): Int? {
        require(maximum >= 0)
        if (section !in sections(configurationAvailable)) return null
        return offsets[section]?.coerceIn(0, maximum)
    }
}

/** A connection is not evidence of successful browser hook activation. */
enum class ConnectionPresentation(val title: String) {
    CONNECTED("Framework connected"),
    INVALID_CONFIGURATION("Configuration unavailable"),
    DISCONNECTED("Framework unavailable");

    companion object {
        fun from(connected: Boolean, configurationAvailable: Boolean): ConnectionPresentation = when {
            !connected -> DISCONNECTED
            !configurationAvailable -> INVALID_CONFIGURATION
            else -> CONNECTED
        }
    }
}
