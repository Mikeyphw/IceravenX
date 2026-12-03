package io.github.mikeyphw.iceravenx.foundation

/** UX02 exposes only the activation/feature selection surface, never raw configuration. */
data class NativeSettingsSnapshot(val revision: Long, val enabled: Boolean, val safeMode: Boolean,
                                  val features: Set<Feature>, val paused: Set<Feature>) {
    init { require(revision in 0 until Long.MAX_VALUE && features.containsAll(paused)) }
    companion object {
        fun from(config: Config) = NativeSettingsSnapshot(config.revision, config.enabled, config.safeMode,
            config.features.toSet(), config.pausedFeatures.toSet())
    }
}

data class NativeSettingsEdit(val revision: Long, val enabled: Boolean, val safeMode: Boolean, val features: Set<Feature>) {
    init { require(revision in 0 until Long.MAX_VALUE) }
    fun plan(old: Config): NativeSettingsPlan {
        if (revision != old.revision) return NativeSettingsPlan(NativeSettingsStatus.STALE, null)
        if (enabled == old.enabled && safeMode == old.safeMode && features == old.features)
            return NativeSettingsPlan(NativeSettingsStatus.UNCHANGED, old)
        if (revision == Long.MAX_VALUE - 1) return NativeSettingsPlan(NativeSettingsStatus.REFUSED, null)
        return NativeSettingsPlan(NativeSettingsStatus.APPLIED, old.edit(enabled = enabled, safeMode = safeMode, features = features))
    }
    fun matches(snapshot: NativeSettingsSnapshot) = snapshot.enabled == enabled && snapshot.safeMode == safeMode && snapshot.features == features
}

enum class NativeSettingsStatus { READY, APPLIED, UNCHANGED, STALE, UNAVAILABLE, REFUSED, UNCERTAIN }
data class NativeSettingsPlan(val status: NativeSettingsStatus, val next: Config?)
data class NativeSettingsResult(val status: NativeSettingsStatus, val snapshot: NativeSettingsSnapshot?) {
    init {
        require((status in setOf(NativeSettingsStatus.READY, NativeSettingsStatus.APPLIED,
            NativeSettingsStatus.UNCHANGED, NativeSettingsStatus.STALE)) == (snapshot != null))
    }
}

object NativeSettingsProtocol {
    const val READ = "native-settings-read-v1"
    const val EDIT = "native-settings-edit-v1"
    const val AUTHORITY = "io.github.mikeyphw.iceravenx.diagnostics"
    const val COMPANION = "io.github.mikeyphw.iceravenx"
    const val ENTRY = "iceravenx_native_settings_v1"
    const val TITLE = "IceravenX"
    const val SUMMARY = "Enhanced browsing and customization"
    fun encodeFeatures(features: Set<Feature>) = features.sortedBy { it.name }.joinToString(",") { it.name }
    fun decodeFeatures(raw: String): Set<Feature> {
        require(raw.length <= 512)
        if (raw.isEmpty()) return emptySet()
        val values = raw.split(',')
        require(values.size <= Feature.entries.size && values.distinct().size == values.size)
        return values.map { Feature.valueOf(it) }.toSet().also { require(encodeFeatures(it) == raw) }
    }
}

/** Shared controller protocol. The caller serializes access with every other writer. */
object NativeSettingsTransactions {
    fun read(readCurrent: () -> Config?): NativeSettingsResult = try {
        val old = readCurrent()
        if (old == null) NativeSettingsResult(NativeSettingsStatus.UNAVAILABLE, null)
        else NativeSettingsResult(NativeSettingsStatus.READY, NativeSettingsSnapshot.from(old))
    } catch (_: Exception) { NativeSettingsResult(NativeSettingsStatus.UNAVAILABLE, null) }

    fun apply(edit: NativeSettingsEdit, readCurrent: () -> Config?, commit: (Config) -> Boolean): NativeSettingsResult {
        val old = try { readCurrent() } catch (_: Exception) { null }
            ?: return NativeSettingsResult(NativeSettingsStatus.UNAVAILABLE, null)
        val plan = edit.plan(old)
        if (plan.status == NativeSettingsStatus.STALE || plan.status == NativeSettingsStatus.UNCHANGED)
            return NativeSettingsResult(plan.status, NativeSettingsSnapshot.from(old))
        val next = plan.next ?: return NativeSettingsResult(NativeSettingsStatus.REFUSED, null)
        // Never retry a false commit, thrown write, or readback mismatch; the write may have occurred.
        return try {
            if (!commit(next) || readCurrent() != next) NativeSettingsResult(NativeSettingsStatus.UNCERTAIN, null)
            else NativeSettingsResult(NativeSettingsStatus.APPLIED, NativeSettingsSnapshot.from(next))
        } catch (_: Exception) { NativeSettingsResult(NativeSettingsStatus.UNCERTAIN, null) }
    }

    fun validateResponse(edit: NativeSettingsEdit?, before: NativeSettingsSnapshot?, result: NativeSettingsResult): NativeSettingsResult {
        if (edit == null) return if (result.status in setOf(NativeSettingsStatus.READY, NativeSettingsStatus.UNAVAILABLE)) result
            else NativeSettingsResult(NativeSettingsStatus.UNAVAILABLE, null)
        if (result.status == NativeSettingsStatus.APPLIED || result.status == NativeSettingsStatus.UNCHANGED) {
            val saved = result.snapshot
            val rev = edit.revision + if (result.status == NativeSettingsStatus.APPLIED) 1 else 0
            if (saved == null || before == null || before.revision != edit.revision || saved.revision != rev ||
                !edit.matches(saved) || saved.paused != before.paused.intersect(edit.features))
                return NativeSettingsResult(NativeSettingsStatus.UNCERTAIN, null)
        } else if (result.status == NativeSettingsStatus.READY ||
            (result.status == NativeSettingsStatus.STALE && result.snapshot?.revision == edit.revision))
            return NativeSettingsResult(NativeSettingsStatus.UNCERTAIN, null)
        return result
    }
}
