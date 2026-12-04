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
    override fun onCreate() { super.onCreate(); controller = SettingsController(this); controller.start(); try { TransferQueue.kick(this) } catch (_:Exception) {} }
}
class SettingsController(private val ctx: Context) : XposedServiceHelper.OnServiceListener {
    private val main = Handler(Looper.getMainLooper())
    private val services = linkedSetOf<XposedService>()
    private var remote: SharedPreferences? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val geckoBackup = ctx.getSharedPreferences("previous-gecko-v1",Context.MODE_PRIVATE)
    private val b03Backup = ctx.getSharedPreferences("previous-b03-v1",Context.MODE_PRIVATE)
    private val linkBackup = ctx.getSharedPreferences("previous-links-v1", Context.MODE_PRIVATE)
    private val backup = ctx.getSharedPreferences("last-valid-v1", Context.MODE_PRIVATE)
    var config by mutableStateOf<Config?>(null); private set
    var connected by mutableStateOf(false); private set
    var message by mutableStateOf("Connect LSPosed and enable Iceraven scope."); private set
    fun start() { XposedServiceHelper.registerListener(this) }
    override fun onServiceBind(service: XposedService) { main.post { services.add(service); reconnect() } }
    override fun onServiceDied(service: XposedService) { main.post { services.remove(service); reconnect() } }
    @Synchronized private fun reconnect() {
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
    @Synchronized fun refresh() {
        try {
            val p = remote ?: return
            config = ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null))
            if (config == null) { message = "Invalid configuration. Enhancements disabled; reset or restore explicitly."; return }
            backup.edit().putString(ConfigCodec.KEY, ConfigCodec.encode(config!!.copy(gecko=config!!.gecko.copy(debugUntil=0)))).apply()
            message = "Settings stored by LSPosed. Restart Iceraven if no runtime report appears."
        } catch (_: Exception) { config = null; message = "Settings unavailable; no changes applied." }
    }
    @Synchronized fun update(change: (Config) -> Config): Boolean {
        val p = remote ?: return false
        return try {
            val old = ConfigCodec.decode(p.getString(ConfigCodec.KEY, null))
            write(change(old))
        } catch (_: Exception) { refresh(); message = "Configuration update refused."; false }
    }
    /** Read and compare-and-write under the same controller lock as companion edits. */
    @Synchronized fun nativeSettingsRead(): NativeSettingsResult = NativeSettingsTransactions.read {
        remote?.let { ConfigCodec.safeDecode(it.getString(ConfigCodec.KEY, null)) }
    }

    @Synchronized fun nativeSettingsEdit(edit: NativeSettingsEdit): NativeSettingsResult {
        val p = remote ?: return NativeSettingsResult(NativeSettingsStatus.UNAVAILABLE, null)
        return try {
            NativeSettingsTransactions.apply(edit, { ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null)) }) { next ->
                p.edit().putString(ConfigCodec.KEY, ConfigCodec.encode(next)).commit()
            }
        } finally { main.post { refresh() } }
    }
    @Synchronized fun authorizedReportConfig(revision:Long):Config? = try { remote?.let{ConfigCodec.safeDecode(it.getString(ConfigCodec.KEY,null))}?.takeIf{it.revision==revision} } catch (_:Exception) { null }
    @Synchronized fun authorizedConfig(revision:Long,feature:Feature):Config? = try { remote?.let { ConfigCodec.safeDecode(it.getString(ConfigCodec.KEY,null)) }?.takeIf { it.revision==revision && it.allows(feature) } } catch (_:Exception) { null }
    @Synchronized fun rememberLink(revision: Long, scope: RememberScope, domain: String, app: LinkApp): Boolean {
        val p=remote ?: return false
        val old=ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY,null)) ?: return false
        if (old.revision!=revision || !old.allows(Feature.APP_LINKS) || old.links.current.emergency || !old.links.current.admits(app)) return false
        val target=WebTarget.parse("https://$domain/")?.takeIf { it.host==domain } ?: return false
        if (AndroidLinkHandlers.identity(ctx.packageManager,app.pkg)!=app) return false
        val next=old.edit(links=old.links.remember(scope,target,app))
        if (!p.edit().putString(ConfigCodec.KEY,ConfigCodec.encode(next)).commit()) return false
        linkBackup.edit().putString("profiles",LinkSettingsCodec.encode(old.links)).apply()
        main.post { refresh() };return true
    }
    private fun write(next: Config): Boolean {
        val p = remote ?: return false
        val old=ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY,null))
        if (!p.edit().putString(ConfigCodec.KEY, ConfigCodec.encode(next)).commit()) { message = "Configuration write failed."; return false }
        if (old!=null && old.b03!=next.b03) b03Backup.edit().putString("profiles",B03Codec.encode(old.b03)).apply()
        if (old!=null && old.links!=next.links) linkBackup.edit().putString("profiles",LinkSettingsCodec.encode(old.links)).apply()
        if(old!=null && old.gecko.copy(debugUntil=0)!=next.gecko.copy(debugUntil=0))geckoBackup.edit().putString("profiles",GeckoCodec.export(old.gecko)).apply()
        refresh();return config==next
    }
    @Synchronized fun restorePreviousGecko(expected:Config):Boolean = try { val saved=GeckoCodec.import(geckoBackup.getString("profiles",null)?:error("no backup"));update{require(it==expected);it.edit(safeMode=true,gecko=saved)} } catch (_:Exception) {message="No valid previous Gecko profile.";false}
    @Synchronized fun restorePreviousB03(expected:Config):Boolean = try {
        val saved=B03Codec.decode(b03Backup.getString("profiles",null) ?: error("no backup"))
        update { require(it==expected);it.edit(safeMode=true,b03=saved) }
    } catch (_:Exception) {message="No valid previous download/routing configuration.";false}
    @Synchronized fun restorePreviousLinks(expected:Config):Boolean = try {
        val raw=linkBackup.getString("profiles",null) ?: error("no backup")
        val previous=LinkSettingsCodec.decode(raw)
        update { require(it==expected);it.edit(safeMode=true,links=previous) }
    } catch (_:Exception) {message="No valid previous link configuration.";false}
    @Synchronized fun reset() {
        val p = remote ?: return
        try {
            val current = ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null))
            val previous = ConfigCodec.safeDecode(backup.getString(ConfigCodec.KEY, null)) ?: Config()
            val revision = maxOf(current?.revision ?: 0, previous.revision)
            val epoch = maxOf(current?.recoveryEpoch ?: 0, previous.recoveryEpoch)
            write(Config(revision, false, true, epoch).edit(resetRecovery = true))
        } catch (_: Exception) { message = "Reset refused; reconnect the framework." }
    }
    @Synchronized fun restore() {
        val p = remote ?: return
        try {
            val saved = ConfigCodec.decode(backup.getString(ConfigCodec.KEY, null))
            val current = ConfigCodec.safeDecode(p.getString(ConfigCodec.KEY, null))
            write(saved.copy(revision=maxOf(saved.revision,current?.revision?:0),enabled=false,safeMode=true,recoveryEpoch=maxOf(saved.recoveryEpoch,current?.recoveryEpoch?:0),gecko=saved.gecko.copy(debugUntil=0)).edit(resetRecovery=true))
        } catch (_: Exception) { message = "Restore refused." }
    }
}
