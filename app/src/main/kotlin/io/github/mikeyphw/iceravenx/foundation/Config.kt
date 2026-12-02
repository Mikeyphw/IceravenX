package io.github.mikeyphw.iceravenx.foundation

/** The remote preference contains a single bounded, versioned atomic record. */
enum class Feature(val label: String) {
    LIFECYCLE("Browser lifecycle probe"), RELOAD("Gecko reload probe"), APP_LINKS("Advanced App Links Manager"),
    DOWNLOADS("Advanced downloads"), URL_ROUTING("General URL routing"), WORKSPACES("Advanced tabs and workspaces"), APPEARANCE("Native appearance and gestures"), EXTENSIONS("Extension management"), MEDIA("Native media dashboard"),
    GECKO("Advanced Gecko settings"), DIAGNOSTICS("Performance and diagnostics")
}

data class Config(val revision: Long = 0, val enabled: Boolean = false,
                  val safeMode: Boolean = true, val recoveryEpoch: Long = 0,
                  val features: Set<Feature> = emptySet(), val links: LinkSettings = LinkSettings(), val b03: B03Settings = B03Settings(), val appearance: AppearanceSettings = AppearanceSettings(),
                  val gecko: GeckoConfiguration = GeckoConfiguration(), val performance: PerformanceSettings = PerformanceSettings(),
                  val pausedFeatures: Set<Feature> = emptySet()) {
    init { require(revision in 0..Long.MAX_VALUE-1 && recoveryEpoch in 0..Long.MAX_VALUE-1 && features.containsAll(pausedFeatures)) }
    fun allows(feature: Feature) = enabled && !safeMode && feature in features && feature !in pausedFeatures
    fun edit(enabled: Boolean = this.enabled, safeMode: Boolean = this.safeMode,
             features: Set<Feature> = this.features, resetRecovery: Boolean = false, links: LinkSettings = this.links, b03: B03Settings = this.b03, appearance: AppearanceSettings = this.appearance,
             gecko: GeckoConfiguration = this.gecko, performance: PerformanceSettings = this.performance, pausedFeatures: Set<Feature> = this.pausedFeatures): Config =
        Config(Math.addExact(revision, 1), enabled, safeMode,
            if (resetRecovery) Math.addExact(recoveryEpoch, 1) else recoveryEpoch, features.toSet(), links, b03, appearance,
            if(enabled && !safeMode && Feature.GECKO in features && Feature.GECKO !in pausedFeatures)gecko else gecko.copy(debugUntil=0), performance, pausedFeatures.intersect(features))
}

object ConfigCodec {
    const val GROUP = "iceravenx.settings"
    const val KEY = "config"
    private fun encode2(c: Config) = listOf("2", c.revision.toString(), bit(c.enabled), bit(c.safeMode),
        c.recoveryEpoch.toString(), c.features.sortedBy { it.name }.joinToString(",") { it.name }, java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(LinkSettingsCodec.encode(c.links).toByteArray(Charsets.UTF_8))).joinToString("|")
    private fun encode3(c: Config) = "3" + encode2(c).substring(1) + "|" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(B03Codec.encode(c.b03).toByteArray(Charsets.UTF_8))
    private fun encode4(c: Config) = "4" + encode3(c).substring(1)
    private fun encode5(c: Config) = "5" + encode4(c).substring(1) + "|" + AppearanceCodec.encode(c.appearance)
    private fun encode6(c: Config) = "6" + encode5(c).substring(1)
    private fun encode7(c: Config) = "7" + encode6(c).substring(1)
    fun encode(c: Config) = "8" + encode7(c).substring(1) + "|" + GeckoCodec.encode(c.gecko) + "|" + (if(c.performance.suspendOnPressure)"1" else "0") + "," + c.performance.inactiveMinutes + "|" + c.pausedFeatures.sortedBy{it.name}.joinToString(","){it.name}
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
        require(raw.length <= 193000)
        val p = raw.split('|')
        if(p.firstOrNull() in setOf("0","1","2","3","4","5","6","7")) {
            val featureIndex=if(p[0]=="0")2 else 5
            require(p.size>featureIndex && features(p[featureIndex]).none{it==Feature.GECKO||it==Feature.DIAGNOSTICS})
        }
        return when (p.firstOrNull()) {
            "0" -> { require(p.size == 3); Config(enabled = bool(p[1]), safeMode = true, features = features(p[2]).also { require(it.none { f -> f in setOf(Feature.APP_LINKS,Feature.DOWNLOADS,Feature.URL_ROUTING,Feature.WORKSPACES,Feature.APPEARANCE,Feature.EXTENSIONS,Feature.MEDIA) }) }) }
            "1" -> { require(p.size == 6); Config(number(p[1]), bool(p[2]), bool(p[3]), number(p[4]), features(p[5]).also { require(it.none { f -> f in setOf(Feature.APP_LINKS,Feature.DOWNLOADS,Feature.URL_ROUTING,Feature.WORKSPACES,Feature.APPEARANCE,Feature.EXTENSIONS,Feature.MEDIA) }) }) }
            "2" -> { require(p.size == 7); val links = String(java.util.Base64.getUrlDecoder().decode(p[6]), Charsets.UTF_8); val c = Config(number(p[1]), bool(p[2]), bool(p[3]), number(p[4]), features(p[5]), LinkSettingsCodec.decode(links)); require(c.features.none { it in setOf(Feature.DOWNLOADS,Feature.URL_ROUTING,Feature.WORKSPACES,Feature.APPEARANCE,Feature.EXTENSIONS,Feature.MEDIA) } && encode2(c) == raw); c }
            "3", "4" -> { require(p.size == 8); val links = String(java.util.Base64.getUrlDecoder().decode(p[6]), Charsets.UTF_8); val b03=String(java.util.Base64.getUrlDecoder().decode(p[7]),Charsets.UTF_8); val c=Config(number(p[1]),bool(p[2]),bool(p[3]),number(p[4]),features(p[5]),LinkSettingsCodec.decode(links),B03Codec.decode(b03)); require(Feature.MEDIA !in c.features && Feature.EXTENSIONS !in c.features && Feature.APPEARANCE !in c.features && if(p[0]=="3") Feature.WORKSPACES !in c.features && encode3(c)==raw else encode4(c)==raw); c }
            "5", "6", "7" -> { require(p.size == 9); val links=String(java.util.Base64.getUrlDecoder().decode(p[6]),Charsets.UTF_8); val b03=String(java.util.Base64.getUrlDecoder().decode(p[7]),Charsets.UTF_8); val c=Config(number(p[1]),bool(p[2]),bool(p[3]),number(p[4]),features(p[5]),LinkSettingsCodec.decode(links),B03Codec.decode(b03),AppearanceCodec.decode(p[8])); require(when(p[0]) { "5" -> Feature.MEDIA !in c.features && Feature.EXTENSIONS !in c.features && encode5(c)==raw; "6" -> Feature.MEDIA !in c.features && encode6(c)==raw; else -> encode7(c)==raw }); c }
            "8" -> {
                require(p.size==12)
                val links=String(java.util.Base64.getUrlDecoder().decode(p[6]),Charsets.UTF_8)
                val b03=String(java.util.Base64.getUrlDecoder().decode(p[7]),Charsets.UTF_8)
                val perf=p[10].split(',');require(perf.size==2)
                val c=Config(number(p[1]),bool(p[2]),bool(p[3]),number(p[4]),features(p[5]),LinkSettingsCodec.decode(links),B03Codec.decode(b03),AppearanceCodec.decode(p[8]),GeckoCodec.decode(p[9]),PerformanceSettings(bool(perf[0]),perf[1].toInt()),features(p[11]))
                require(encode(c)==raw && (c.gecko.debugUntil==0L||c.allows(Feature.GECKO)));c
            }
            else -> error("unsupported config schema")
        }
    }
    fun safeDecode(raw: String?): Config? = try { decode(raw) } catch (_: Exception) { null }
}
