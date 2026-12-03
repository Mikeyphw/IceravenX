package io.github.mikeyphw.iceravenx.foundation

import android.os.Bundle

/** Exact primitive fields only. Both directions reject malformed/unknown records. */
@Suppress("DEPRECATION")
object NativeSettingsWire {
    private val editKeys = setOf("revision", "enabled", "safeMode", "features")
    private val snapshotKeys = editKeys + "paused"
    private fun Bundle.revision() = (get("revision") as? Long)?.also { require(it in 0 until Long.MAX_VALUE) } ?: error("revision")
    private fun Bundle.flag(key: String) = get(key) as? Boolean ?: error(key)
    private fun Bundle.features(key: String) = NativeSettingsProtocol.decodeFeatures(get(key) as? String ?: error(key))
    fun readRequest() = Bundle()
    fun editRequest(edit: NativeSettingsEdit) = Bundle().apply {
        putLong("revision", edit.revision); putBoolean("enabled", edit.enabled); putBoolean("safeMode", edit.safeMode)
        putString("features", NativeSettingsProtocol.encodeFeatures(edit.features))
    }
    fun decodeEdit(bundle: Bundle): NativeSettingsEdit {
        require(bundle.keySet() == editKeys)
        return NativeSettingsEdit(bundle.revision(), bundle.flag("enabled"), bundle.flag("safeMode"), bundle.features("features"))
    }
    fun reply(result: NativeSettingsResult) = Bundle().apply {
        putString("status", result.status.name)
        result.snapshot?.let {
            putLong("revision", it.revision); putBoolean("enabled", it.enabled); putBoolean("safeMode", it.safeMode)
            putString("features", NativeSettingsProtocol.encodeFeatures(it.features))
            putString("paused", NativeSettingsProtocol.encodeFeatures(it.paused))
        }
    }
    fun decodeReply(bundle: Bundle): NativeSettingsResult {
        val status = NativeSettingsStatus.valueOf(bundle.get("status") as? String ?: error("status"))
        if (bundle.keySet() == setOf("status")) return NativeSettingsResult(status, null)
        require(bundle.keySet() == snapshotKeys + "status")
        return NativeSettingsResult(status, NativeSettingsSnapshot(bundle.revision(), bundle.flag("enabled"),
            bundle.flag("safeMode"), bundle.features("features"), bundle.features("paused")))
    }
}
