package io.github.mikeyphw.iceravenx.runtime

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.mikeyphw.iceravenx.foundation.*
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.lang.reflect.Method
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Only these two exact, observational hooks are registered in M00. */
class ModuleEntry : XposedModule() {
    private var process = ""
    private var system = true
    private var initialized = false
    @Volatile private var preferences: SharedPreferences? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    @Volatile private var registry: HookRegistry? = null
    @Volatile private var context = WeakReference<Context>(null)
    private val diagnosticsExecutor = ThreadPoolExecutor(0, 1, 10L, TimeUnit.SECONDS,
        ArrayBlockingQueue(1), { task -> Thread(task, "iceravenx-diagnostics").apply { isDaemon = true } }, ThreadPoolExecutor.DiscardOldestPolicy())
    private val reported = mutableMapOf<Feature, HookStatus>()
    private var reportRevision = -1L
    private fun event(code: String) { log(Log.INFO, "IceravenX", code) }
    override fun onModuleLoaded(param: ModuleLoadedParam) {
        process = param.processName; system = param.isSystemServer
    }
    private fun readConfig(): Config? = try { preferences?.let { ConfigCodec.safeDecode(it.getString(ConfigCodec.KEY, null)) } } catch (_: Exception) { null }
    private fun resolve(spec: MethodSpec, loader: ClassLoader, apk: String): Method? {
        spec.named(loader)?.let { event("NAMED_TARGET_RESOLVED"); return it }
        // Exact fingerprint only. No broad search, no other-version name guessing.
        return try {
            System.loadLibrary("dexkit")
            DexKitBridge.create(apk).use { bridge ->
                val data = bridge.getMethodData(spec.descriptor) ?: return null
                if (data.descriptor != spec.descriptor) return null
                data.getMethodInstance(loader).takeIf(spec::accepts)?.also { event("DEXKIT_TARGET_RESOLVED") }
            }
        } catch (_: Exception) { null } catch (_: LinkageError) { null }
    }
    override fun onPackageReady(param: PackageReadyParam) {
        if (!TargetProfile.allowsProcess(param.packageName, process, param.isFirstPackage, system)) return
        if (initialized) return
        initialized = true
        try {
            val app = param.applicationInfo
            val apk = File(app.sourceDir)
            if (!TargetProfile.allowsArtifact(sha256(apk), !app.splitSourceDirs.isNullOrEmpty())) { event("UNSUPPORTED_APK"); return }
            preferences = getRemotePreferences(ConfigCodec.GROUP)
            val r = HookRegistry(HookInstaller { feature ->
                val method = resolve(HookSpecs.forFeature(feature), param.classLoader, apk.path) ?: return@HookInstaller null
                val handle = hook(method).intercept { chain ->
                    // Always invoke the browser's original chain once, outside module catches.
                    val result = chain.proceed()
                    val current = registry
                    if (current != null && current.active(feature)) {
                        try {
                            val config = readConfig()
                            if (config == null || !config.allows(feature)) {
                                current.reconcile(config)
                            } else {
                                current.callbackSuccess(feature)
                                publishSnapshot(config)
                            }
                        } catch (_: Exception) { current.callbackFailure(feature) }
                        catch (_: LinkageError) { current.callbackFailure(feature) }
                    }
                    result
                }
                HookHandle { handle.unhook() }
            }, FileRecoveryStore(File(app.dataDir, "iceravenx_recovery"))) { f, state -> event("${f.name}:${state.name}") }
            registry = r
            listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == ConfigCodec.KEY) {
                    try { val config = readConfig(); r.reconcile(config); publishSnapshot(config) }
                    catch (_: Exception) { r.reconcile(null); event("CONFIG_UPDATE_FAILED") }
                    catch (_: LinkageError) { r.reconcile(null); event("CONFIG_UPDATE_FAILED") }
                }
            }
            preferences!!.registerOnSharedPreferenceChangeListener(listener!!)
            r.reconcile(readConfig())
            // One-shot foundation transport obtains the real app context without hidden APIs.
            try {
            val application = resolve(HookSpecs.application, param.classLoader, apk.path)
            if (application != null) {
                var bootstrapHandle: io.github.libxposed.api.XposedInterface.HookHandle? = null
                bootstrapHandle = hook(application).intercept { chain ->
                    val result = chain.proceed()
                    try {
                        val instance = chain.thisObject as? Application
                        if (instance != null) context = WeakReference(instance.applicationContext)
                        publishSnapshot(readConfig())
                    } catch (_: Exception) { event("DIAGNOSTICS_CONTEXT_UNAVAILABLE") }
                      catch (_: LinkageError) { event("DIAGNOSTICS_CONTEXT_UNAVAILABLE") }
                    try { bootstrapHandle?.unhook() } catch (_: Exception) { event("DIAGNOSTICS_UNHOOK_FAILED") }
                    result
                }
            } else event("DIAGNOSTICS_CONTEXT_UNSUPPORTED")
            } catch (_: Exception) { event("DIAGNOSTICS_CONTEXT_UNAVAILABLE") }
              catch (_: LinkageError) { event("DIAGNOSTICS_CONTEXT_UNAVAILABLE") }
            event("FOUNDATION_READY")
        } catch (_: Exception) { shutdown(); event("FOUNDATION_UNAVAILABLE") }
          catch (_: LinkageError) { shutdown(); event("FOUNDATION_UNAVAILABLE") }
    }
    private fun publishSnapshot(config: Config?) {
        val ctx = context.get() ?: return
        val snapshot = registry?.snapshot() ?: return
        val rev = config?.revision ?: -1
        diagnosticsExecutor.execute {
            synchronized(this) {
                if (reported == snapshot && reportRevision == rev) return@synchronized
                val bundle = Bundle().apply {
                    putLong("revision", rev)
                    putString("apk", TargetProfile.SHA256)
                    for ((feature, status) in snapshot) putString(feature.name, status.name)
                }
                try {
                    val result = ctx.contentResolver.call(Uri.parse("content://io.github.mikeyphw.iceravenx.diagnostics"), "report-v1", null, bundle)
                    if (result?.getBoolean("accepted") == true) { reported.clear(); reported.putAll(snapshot); reportRevision = rev }
                } catch (_: Exception) { event("DIAGNOSTICS_UNAVAILABLE") }
            }
        }
    }
    private fun shutdown() {
        try { listener?.let { preferences?.unregisterOnSharedPreferenceChangeListener(it) } } catch (_: Exception) { }
        try { registry?.close() } catch (_: Exception) { }
        listener = null; preferences = null; registry = null; context.clear(); diagnosticsExecutor.shutdownNow()
    }
}
