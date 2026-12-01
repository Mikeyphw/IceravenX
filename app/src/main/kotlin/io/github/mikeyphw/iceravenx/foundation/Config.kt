package io.github.mikeyphw.iceravenx.foundation

/** The remote preference contains a single bounded, versioned atomic record. */
enum class Feature(val label: String) {
    LIFECYCLE("Browser lifecycle probe"), RELOAD("Gecko reload probe")
}

data class Config(val revision: Long = 0, val enabled: Boolean = false,
                  val safeMode: Boolean = true, val recoveryEpoch: Long = 0,
                  val features: Set<Feature> = emptySet()) {
    init { require(revision in 0..Long.MAX_VALUE-1 && recoveryEpoch in 0..Long.MAX_VALUE-1) }
    fun allows(feature: Feature) = enabled && !safeMode && feature in features
    fun edit(enabled: Boolean = this.enabled, safeMode: Boolean = this.safeMode,
             features: Set<Feature> = this.features, resetRecovery: Boolean = false): Config =
        Config(Math.addExact(revision, 1), enabled, safeMode,
            if (resetRecovery) Math.addExact(recoveryEpoch, 1) else recoveryEpoch, features.toSet())
}

object ConfigCodec {
    const val GROUP = "iceravenx.settings"
    const val KEY = "config"
    fun encode(c: Config) = listOf("1", c.revision.toString(), bit(c.enabled), bit(c.safeMode),
        c.recoveryEpoch.toString(), c.features.sortedBy { it.name }.joinToString(",") { it.name }).joinToString("|")
    private fun bit(b: Boolean) = if (b) "1" else "0"
    private fun bool(s: String) = when (s) { "0" -> false; "1" -> true; else -> error("invalid flag") }
    private fun number(s: String): Long { require(s.matches(Regex("0|[1-9][0-9]{0,18}"))); return s.toLong() }
    private fun features(s: String): Set<Feature> {
        if (s.isEmpty()) return emptySet()
        val parts = s.split(','); require(parts.size <= Feature.entries.size && parts.distinct().size == parts.size)
        return parts.map { Feature.valueOf(it) }.toSet()
    }
    /** Schema 0 held enabled + selected probes. Migrate conservatively into safe mode. */
    fun decode(raw: String?): Config {
        if (raw == null) return Config()
        require(raw.length <= 256)
        val p = raw.split('|')
        return when (p.firstOrNull()) {
            "0" -> { require(p.size == 3); Config(enabled = bool(p[1]), safeMode = true, features = features(p[2])) }
            "1" -> { require(p.size == 6); Config(number(p[1]), bool(p[2]), bool(p[3]), number(p[4]), features(p[5])) }
            else -> error("unsupported config schema")
        }
    }
    fun safeDecode(raw: String?): Config? = try { decode(raw) } catch (_: Exception) { null }
}
