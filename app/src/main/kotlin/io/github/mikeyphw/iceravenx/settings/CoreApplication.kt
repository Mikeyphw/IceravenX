package io.github.mikeyphw.iceravenx.settings

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.github.mikeyphw.iceravenx.foundation.*

class CoreApplication : Application() {
    lateinit var controller: SettingsController
        private set
    override fun onCreate() { super.onCreate(); controller = SettingsController(this); controller.start() }
}
class SettingsController(private val ctx: Context) : XposedServiceHelper.OnServiceListener {
    private val main = Handler(Looper.getMainLooper())
    private val services = linkedSetOf<XposedService>()
    private var remote: SharedPreferences? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val backup = ctx.getSharedPreferences("last-valid-v1", Context.MODE_PRIVATE)
    var config by mutableStateOf<Config?>(null); private set
    var connected by mutableStateOf(false); private set
    var message by mutableStateOf("Connect LSPosed and enable Iceraven scope."); private set
    fun start() { XposedServiceHelper.registerListener(this) }
    override fun onServiceBind(service: XposedService) { main.post { services.add(service); reconnect() } }
    override fun onServiceDied(service: XposedService) { main.post { services.remove(service); reconnect() } }
    private fun reconnect() {
        try { listener?.let { remote?.unregisterOnSharedPreferenceChangeListener(it) } } catch (_: Exception) { }
        remote = null; config = null; connected = false
        if (services.size != 1) { message = if (services.isEmpty()) "LSPosed service disconnected." else "Multiple frameworks; refusing ambiguous settings."; return }
        try {
            remote = services.single().getRemotePreferences(ConfigCodec.GROUP)
            listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> main.post { refresh() } }
            remote!!.registerOnSharedPreferenceChangeListener(listener!!)
            connected = true; refresh()
        } catch (_: Exception) { remote = null; message = "Remote configuration unavailable." }
    }
    fun refresh() {
        try {
            val p = remote ?: return
            config = ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null))
            if (config == null) { message = "Invalid configuration. Enhancements disabled; reset or restore explicitly."; return }
            backup.edit().putString(ConfigCodec.KEY, ConfigCodec.encode(config!!)).apply()
            message = "Settings stored by LSPosed. Restart Iceraven if no runtime report appears."
        } catch (_: Exception) { config = null; message = "Settings unavailable; no changes applied." }
    }
    fun update(change: (Config) -> Config) {
        val p = remote ?: return
        try {
            val old = ConfigCodec.decode(p.getString(ConfigCodec.KEY, null))
            write(change(old))
        } catch (_: Exception) { message = "Configuration update refused."; refresh() }
    }
    private fun write(next: Config) {
        val p = remote ?: return
        if (!p.edit().putString(ConfigCodec.KEY, ConfigCodec.encode(next)).commit()) { message = "Configuration write failed."; return }
        refresh()
    }
    fun reset() {
        val p = remote ?: return
        try {
            val current = ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null))
            val previous = ConfigCodec.safeDecode(backup.getString(ConfigCodec.KEY, null)) ?: Config()
            val revision = maxOf(current?.revision ?: 0, previous.revision)
            val epoch = maxOf(current?.recoveryEpoch ?: 0, previous.recoveryEpoch)
            write(Config(revision, false, true, epoch).edit(resetRecovery = true))
        } catch (_: Exception) { message = "Reset refused; reconnect the framework." }
    }
    fun restore() {
        val p = remote ?: return
        try {
            val saved = ConfigCodec.decode(backup.getString(ConfigCodec.KEY, null))
            val current = ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null))
            write(Config(maxOf(saved.revision, current?.revision ?: 0), false, true,
                maxOf(saved.recoveryEpoch, current?.recoveryEpoch ?: 0), saved.features).edit(resetRecovery = true))
        } catch (_: Exception) { message = "Restore refused." }
    }
}
