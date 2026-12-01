package io.github.mikeyphw.iceravenx.foundation

/** Only these bounded codes may cross process boundaries. No URLs, page titles or exceptions. */
enum class HookStatus { DISABLED, UNSUPPORTED, ACTIVE, FAILED, QUARANTINED, UNAVAILABLE }
fun interface HookHandle { fun close() }
fun interface HookInstaller { fun install(feature: Feature): HookHandle? }
class HookRegistry(private val installer: HookInstaller, private val recovery: RecoveryStore,
                   private val publish: (Feature, HookStatus) -> Unit) {
    private val handles = mutableMapOf<Feature, HookHandle>()
    private val statuses = mutableMapOf<Feature, HookStatus>()
    private val attempted = mutableMapOf<Feature, Long>()
    private val outcomes = mutableMapOf<Feature, HookStatus>()
    private val corruptAt = mutableMapOf<Feature, Long>()
    private var config = Config()
    private var accepted: Config? = null
    private fun status(feature: Feature, value: HookStatus) {
        statuses[feature] = value
        try { publish(feature, value) } catch (_: Exception) { /* Diagnostics are non-authoritative. */ }
    }
    @Synchronized fun snapshot(): Map<Feature, HookStatus> = Feature.entries.associateWith { statuses[it] ?: HookStatus.DISABLED }
    @Synchronized fun active(feature: Feature) = config.allows(feature) && statuses[feature] == HookStatus.ACTIVE && handles.containsKey(feature)
    @Synchronized fun activeConfig(feature: Feature): Config? = config.takeIf { active(feature) }
    private fun remove(feature: Feature): Boolean {
        val h = handles[feature] ?: return true
        return try { h.close(); handles.remove(feature); true } catch (_: Exception) { false } catch (_: LinkageError) { false }
    }
    @Synchronized fun reconcile(next: Config?) {
        // Invalid config, stale revisions and rollback epochs never enable hooks.
        val last = accepted
        val valid = next != null && (last == null || (next.revision >= last.revision && next.recoveryEpoch >= last.recoveryEpoch &&
            (next.revision != last.revision || next == last)))
        if (valid) accepted = next
        val desired = if (valid) next!! else config.copy(enabled = false, safeMode = true)
        config = desired
        for (f in Feature.entries) {
            if (!desired.allows(f)) {
                val wasActive = statuses[f] == HookStatus.ACTIVE
                if (remove(f)) { if (wasActive) { attempted.remove(f); outcomes.remove(f) }; status(f, HookStatus.DISABLED) }
                else status(f, HookStatus.FAILED)
                continue
            }
            if (handles.containsKey(f)) {
                if (statuses[f] == HookStatus.ACTIVE) continue
                if (!remove(f)) { status(f, HookStatus.FAILED); continue }
            }
            if (attempted[f] == desired.recoveryEpoch) {
                status(f, outcomes[f] ?: HookStatus.FAILED)
                continue
            }
            attempted[f] = desired.recoveryEpoch
            try {
                val prior = try { recovery.read(f) ?: RecoveryState(desired.recoveryEpoch) } catch (e: Exception) {
                    val failedEpoch = corruptAt.getOrPut(f) { desired.recoveryEpoch }
                    if (desired.recoveryEpoch <= failedEpoch) throw e
                    // Explicit owner reset following a detected corrupt journal; never infer a valid prior record.
                    RecoveryState(desired.recoveryEpoch).also { recovery.write(f, it); corruptAt.remove(f) }
                }
                val state = prior.begin(desired.recoveryEpoch)
                recovery.write(f, state)
                if (state.quarantined) { outcomes[f] = HookStatus.QUARANTINED; status(f, HookStatus.QUARANTINED); continue }
                val handle = installer.install(f)
                if (handle == null) {
                    recovery.write(f, state.complete()); outcomes[f] = HookStatus.UNSUPPORTED; status(f, HookStatus.UNSUPPORTED)
                } else {
                    handles[f] = handle
                    recovery.write(f, state.installed()); outcomes[f] = HookStatus.ACTIVE; status(f, HookStatus.ACTIVE)
                }
            } catch (_: Exception) { activationFailed(f, desired.recoveryEpoch) }
              catch (_: LinkageError) { activationFailed(f, desired.recoveryEpoch) }
        }
    }
    private fun activationFailed(f: Feature, epoch: Long) {
        remove(f)
        try { val prior = recovery.read(f) ?: RecoveryState(epoch); if (prior.epoch <= epoch) recovery.write(f, (if (prior.epoch == epoch) prior else RecoveryState(epoch)).failed()) } catch (_: Exception) { }
        outcomes[f] = HookStatus.FAILED
        status(f, HookStatus.FAILED)
    }
    @Synchronized fun callbackSuccess(f: Feature) {
        if (!active(f)) return
        try {
            val old = recovery.read(f) ?: RecoveryState(config.recoveryEpoch)
            if (old.failures != 0 || old.pending || old.epoch != config.recoveryEpoch) recovery.write(f, RecoveryState(config.recoveryEpoch))
        } catch (_: Exception) { activationFailed(f, config.recoveryEpoch) }
    }
    @Synchronized fun callbackFailure(f: Feature) { if (active(f)) activationFailed(f, config.recoveryEpoch) }
    @Synchronized fun close() { reconcile(null) }
}
