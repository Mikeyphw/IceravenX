package io.github.mikeyphw.iceravenx.runtime

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.Build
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

/** Exact target-only feature hooks and isolated lifecycle. */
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
    @Volatile private var b03Runtime:B03Runtime?=null
    @Volatile private var workspaceRuntime:WorkspaceRuntime?=null
    @Volatile private var extensionRuntime:ExtensionRuntime?=null
    private var navigationHandle:io.github.libxposed.api.XposedInterface.HookHandle?=null
    private var navigationLeases=0
    private var nativeSettingsRuntime: NativeSettingsRuntime? = null
    private val nativeSettingsHandles = mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
    /** Optional presentation hooks, independent of registry/activation; exact target admitted first. */
    private fun installNativeSettings(loader: ClassLoader) {
        try {
            val surfaces = NativeSettingsSurfaces(loader)
            val runtime = NativeSettingsRuntime(surfaces, ::event)
            nativeSettingsRuntime = runtime
            nativeSettingsHandles += hook(surfaces.onResume).intercept { chain ->
                val result = chain.proceed()
                try { runtime.resume(chain.thisObject) }
                catch (_: Exception) { runtime.stop(chain.thisObject); event("NATIVE_SETTINGS_UNAVAILABLE") }
                catch (_: LinkageError) { runtime.stop(chain.thisObject); event("NATIVE_SETTINGS_UNAVAILABLE") }
                result
            }
            for (method in listOf(surfaces.onPause, surfaces.onStop, surfaces.onDestroyView)) {
                nativeSettingsHandles += hook(method).intercept { chain ->
                    try { runtime.stop(chain.thisObject) } catch (_: Exception) { event("NATIVE_SETTINGS_CLEANUP_FAILED") }
                    catch (_: LinkageError) { event("NATIVE_SETTINGS_CLEANUP_FAILED") }
                    chain.proceed()
                }
            }
        } catch (_: Exception) { closeNativeSettings(); event("NATIVE_SETTINGS_UNSUPPORTED") }
          catch (_: LinkageError) { closeNativeSettings(); event("NATIVE_SETTINGS_UNSUPPORTED") }
    }
    private fun closeNativeSettings() {
        try { nativeSettingsRuntime?.close() } catch (_: Exception) {} catch (_: LinkageError) {}
        nativeSettingsRuntime = null
        nativeSettingsHandles.asReversed().forEach { try { it.unhook() } catch (_: Exception) {} catch (_: LinkageError) {} }
        nativeSettingsHandles.clear()
    }
    @Volatile private var linksRuntime: AppLinksRuntime? = null
    private val diagnosticMeter=DiagnosticMeter()
    @Volatile private var diagnosticActive=false
    @Volatile private var advancedRuntime:AdvancedRuntime?=null
    private val reported = mutableMapOf<Feature, HookStatus>()
    private var reportRevision = -1L
    private fun event(code: String) { if(diagnosticActive)diagnosticMeter.event(code);log(Log.INFO, "IceravenX", code) }
    private inline fun <T> measured(area:DiagnosticArea,block:()->T):T {
        if(!diagnosticActive)return block()
        val started=System.nanoTime();return try{block()}finally{diagnosticMeter.duration(area,System.nanoTime()-started)}
    }
    @Synchronized private fun ensureAdvanced():AdvancedRuntime = advancedRuntime?:AdvancedRuntime({feature->registry?.activeConfig(feature)?.takeIf{it==readConfig()}},::readConfig,{workspaceRuntime},diagnosticMeter,::event,::publishAdvanced,{registry?.callbackSuccess(it)},{registry?.callbackFailure(it)}).also{advancedRuntime=it;(context.get() as? Application)?.let(it::attach)}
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
    @Synchronized private fun ensureLinks(loader: ClassLoader): AppLinksRuntime = linksRuntime ?: AppLinksRuntime(LinkSurfaces(loader),{
        val accepted=registry?.activeConfig(Feature.APP_LINKS)
        accepted?.takeIf { it==readConfig() }
    },::event,{b03Runtime?.hasPrompt()==true||workspaceRuntime?.hasPrompt()==true}).also { linksRuntime=it; (context.get() as? Application)?.let(it::attach) }
    @Synchronized private fun ensureB03(loader:ClassLoader):B03Runtime = b03Runtime ?: B03Runtime(B03Surfaces(loader),{feature ->
        registry?.activeConfig(feature)?.takeIf{it==readConfig()}
    },{linksRuntime?.hasPrompt()==true||workspaceRuntime?.hasPrompt()==true},::event,{workspaceRuntime}).also{b03Runtime=it;(context.get() as? Application)?.let(it::attach)}
    @Synchronized private fun ensureWorkspace(loader:ClassLoader):WorkspaceRuntime = workspaceRuntime ?: WorkspaceRuntime(WorkspaceSurfaces(loader),{
        registry?.activeConfig(Feature.WORKSPACES)?.takeIf{it==readConfig()}
    },{linksRuntime?.hasPrompt()==true||b03Runtime?.hasPrompt()==true},::event).also{workspaceRuntime=it;(context.get() as? Application)?.let(it::attach)}
    @Synchronized private fun acquireNavigation(method:Method,loader:ClassLoader):HookHandle {
        if(navigationHandle==null){
            navigationHandle=hook(method).intercept{chain->
                var result=LinkHookResult(false)
                if(registry?.active(Feature.WORKSPACES)==true){
                    try{if(workspaceRuntime?.consumeBypass(chain.thisObject,chain.args)==true)result=LinkHookResult(true)}catch(_:Exception){registry?.callbackFailure(Feature.WORKSPACES)}catch(_:LinkageError){registry?.callbackFailure(Feature.WORKSPACES)}
                }
                if(!result.handled&&registry?.active(Feature.URL_ROUTING)==true){
                    result=try{measured(DiagnosticArea.ROUTING){b03Runtime?.navigate(chain.thisObject,chain.args) ?: LinkHookResult(false)}}catch(_:Exception){registry?.callbackFailure(Feature.URL_ROUTING);LinkHookResult(true)}catch(_:LinkageError){registry?.callbackFailure(Feature.URL_ROUTING);LinkHookResult(true)}
                    if(result.handled){registry?.callbackSuccess(Feature.URL_ROUTING);publishSnapshot(readConfig())}
                }
                if(!result.handled&&registry?.active(Feature.APP_LINKS)==true){
                    result=try{measured(DiagnosticArea.ROUTING){ensureLinks(loader).navigate(chain.thisObject,chain.args)}}catch(_:Exception){registry?.callbackFailure(Feature.APP_LINKS);LinkHookResult(true)}catch(_:LinkageError){registry?.callbackFailure(Feature.APP_LINKS);LinkHookResult(true)}
                    if(result.handled){registry?.callbackSuccess(Feature.APP_LINKS);publishSnapshot(readConfig())}
                }
                if(result.handled)result.result else chain.proceed()
            }
        }
        navigationLeases++
        return HookHandle{synchronized(this){check(navigationLeases>0);if(navigationLeases==1){navigationHandle?.unhook();navigationHandle=null};navigationLeases--}}
    }
    override fun onPackageReady(param: PackageReadyParam) {
        if (!TargetProfile.allowsProcess(param.packageName, process, param.isFirstPackage, system)) return
        if (initialized) return
        initialized = true
        try {
            val app = param.applicationInfo
            val apk = File(app.sourceDir)
            if (!TargetProfile.allowsArtifact(sha256(apk), !app.splitSourceDirs.isNullOrEmpty())) { event("UNSUPPORTED_APK"); return }
            installNativeSettings(param.classLoader)
            // The optional entry can show disconnected/recovery state even when the
            // enhancement preference connection itself cannot be established.
            preferences = try { getRemotePreferences(ConfigCodec.GROUP) }
            catch (_: Exception) { event("FOUNDATION_CONFIG_UNAVAILABLE"); return }
            catch (_: LinkageError) { event("FOUNDATION_CONFIG_UNAVAILABLE"); return }
            // Layout and theme are process-bound. Mid-session edits take effect on a browser restart.
            val bootAppearance=readConfig()?.takeIf{it.allows(Feature.APPEARANCE)}?.appearance
            val r = HookRegistry(HookInstaller { feature ->
                if(feature==Feature.GECKO||feature==Feature.DIAGNOSTICS){
                    val runtime=ensureAdvanced()
                    if(feature==Feature.GECKO)runtime.installGecko(GeckoSurfaces(param.classLoader))
                    if(feature==Feature.DIAGNOSTICS){diagnosticMeter.clear();diagnosticActive=true}
                    runtime.refresh()
                    return@HookInstaller HookHandle{if(feature==Feature.DIAGNOSTICS)diagnosticActive=false;runtime.refresh()}
                }
                if(feature==Feature.MEDIA){
                    val methods=HookSpecs.media.map{resolve(it,param.classLoader,apk.path) ?: return@HookInstaller null}
                    val menuMethod=resolve(HookSpecs.mediaMenu,param.classLoader,apk.path) ?: return@HookInstaller null
                    val runtime=MediaRuntime(MediaSurfaces(param.classLoader),{registry?.activeConfig(feature)?.let{it==readConfig()}==true},::event,{registry?.callbackSuccess(feature);publishSnapshot(readConfig())},{registry?.callbackFailure(feature)})
                    val handles=mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
                    try {
                        for(method in methods)handles+=hook(method).intercept{chain->
                            if(method.name!="onResume")try{chain.thisObject?.let(runtime::leave)}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                            val original=chain.proceed()
                            if(method.name=="onResume")try{measured(DiagnosticArea.MEDIA){chain.thisObject?.let(runtime::resume)}}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                            original
                        }
                        handles+=hook(menuMethod).intercept{chain->
                            val original=chain.proceed()
                            try{runtime.menuView(chain.thisObject,original)}catch(_:Exception){event("MEDIA_MENU_REFUSED");original}catch(_:LinkageError){event("MEDIA_MENU_REFUSED");original}
                        }
                        runtime.admit()
                    }catch(e:Throwable){runtime.disable();handles.asReversed().forEach{try{it.unhook()}catch(_:Exception){}catch(_:LinkageError){}};throw e}
                    return@HookInstaller HookHandle{runtime.disable();var failure:Throwable?=null;handles.asReversed().forEach{try{it.unhook()}catch(e:Exception){failure=e}catch(e:LinkageError){failure=e}};failure?.let{throw it}}
                }
                if(feature==Feature.EXTENSIONS){
                    val methods=HookSpecs.extensions.map{resolve(it,param.classLoader,apk.path) ?: return@HookInstaller null}
                    val runtime=extensionRuntime ?: ExtensionRuntime(ExtensionSurfaces(param.classLoader),{registry?.activeConfig(feature)?.let{it==readConfig()}==true},::event,{registry?.callbackSuccess(feature)},{registry?.callbackFailure(feature)}).also{extensionRuntime=it}
                    val handles=mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
                    try {
                        for(method in methods)handles+=hook(method).intercept{chain->
                            if(method.name!="onResume")try{chain.thisObject?.let(runtime::leave)}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                            val original=chain.proceed()
                            if(method.name=="onResume")try{measured(DiagnosticArea.EXTENSIONS){chain.thisObject?.let(runtime::resume)}}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                            original
                        }
                        runtime.admit()
                    }catch(e:Throwable){runtime.disable();handles.asReversed().forEach{try{it.unhook()}catch(_:Exception){}catch(_:LinkageError){}};throw e}
                    return@HookInstaller HookHandle{runtime.disable();var failure:Throwable?=null;handles.asReversed().forEach{try{it.unhook()}catch(e:Exception){failure=e}catch(e:LinkageError){failure=e}};failure?.let{throw it}}
                }
                if(feature==Feature.APPEARANCE){
                    val settings=bootAppearance ?: return@HookInstaller null
                    val methods=HookSpecs.appearance.map{resolve(it,param.classLoader,apk.path) ?: return@HookInstaller null}
                    val surfaces=AppearanceSurfaces(param.classLoader)
                    val immersiveSupported=settings.immersive&&Build.VERSION.SDK_INT>=30
                    val immersiveMethods=if(immersiveSupported)HookSpecs.immersive.map{resolve(it,param.classLoader,apk.path) ?: return@HookInstaller null}else emptyList()
                    val immersive=if(immersiveSupported)ImmersiveAppearance(param.classLoader){registry?.active(feature)==true}else null
                    val immersiveDispatch=if(immersive!=null)resolve(HookSpecs.workspaceDispatch,param.classLoader,apk.path) ?: return@HookInstaller null else null
                    val handles=mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
                    try {
                        handles+=hook(surfaces.menuConstructor).intercept { chain ->
                            val args=if(registry?.active(feature)==true)try {
                                val sections=surfaces.menuSections(chain.args[0],settings)
                                if(sections===chain.args[0])null else arrayOf(sections,chain.args[1])
                            }catch(_:Exception){registry?.callbackFailure(feature);null}catch(_:LinkageError){registry?.callbackFailure(feature);null} else null
                            if(args==null)chain.proceed() else chain.proceed(args)
                        }
                        if(immersiveDispatch!=null)handles+=hook(immersiveDispatch).intercept{chain->val original=chain.proceed();try{immersive?.afterDispatch(chain.thisObject)}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)};original}
                        for(method in immersiveMethods) handles+=hook(method).intercept { chain ->
                            if(method.name!="onResume" && (method.name!="fullScreenChanged\$app" || chain.args.firstOrNull()==true))try{immersive?.leave(chain.thisObject)}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                            val original=chain.proceed()
                            if(method.name=="onResume")try{immersive?.resume(chain.thisObject)}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                            original
                        }
                        for(method in methods) handles += hook(method).intercept { chain ->
                            val active=registry?.active(feature)==true
                            // Disabling a gesture before native admission avoids interrupting an already-started gesture.
                            if(active && method.name=="onSwipeStarted" && settings.traySwipe==AppearanceToggle.OFF) false
                            else if(method.name=="ProvideAcornTokens") {
                                val args=try{surfaces.gradientArgs(chain.args,settings,context.get(),active)}catch(_:Exception){registry?.callbackFailure(feature);null}catch(_:LinkageError){registry?.callbackFailure(feature);null}
                                if(args==null)chain.proceed() else chain.proceed(args)
                            }
                            else if(active && method.name=="height-3ABfNKs") {
                                val args=try{surfaces.heightArgs(chain.args,settings)}catch(_:Exception){registry?.callbackFailure(feature);null}
                                if(args==null)chain.proceed() else chain.proceed(args)
                            } else {
                                val original=chain.proceed()
                                if(!active)original else try {
                                    when(method.name){
                                        "buildAction\$app"->{val adjusted=surfaces.longPress(original,settings);surfaces.capture(chain.args.firstOrNull(),adjusted);adjusted}
                                        "buildEndBrowserActions","buildNavigationActions"->surfaces.reorder(original,settings)
                                        "getValue"->if(method.declaringClass.name.endsWith("FloatPreference"))surfaces.fontValue(chain.thisObject,chain.args,original,settings) else surfaces.batteryTheme(chain.thisObject,chain.args,original,settings)
                                        "getActiveSimpleToolbarShortcutKey"->surfaces.activeShortcut(chain.thisObject,original,settings)
                                        "getBrowserToolbarHeight"->surfaces.compensatedHeight(chain.args,original,settings)
                                        "getGridItemAspectRatio"->if(original is Float)settings.gridAspect(original)else original
                                        "acornLightColorScheme","acornDarkColorScheme"->surfaces.palette(original,settings,context.get(),method.name=="acornDarkColorScheme")
                                        else->settings.override(method.name,original)
                                    }
                                }catch(_:Exception){registry?.callbackFailure(feature);original}
                                catch(_:LinkageError){registry?.callbackFailure(feature);original}
                            }
                        }
                    }catch(e:Throwable){immersive?.disable();handles.asReversed().forEach{try{it.unhook()}catch(_:Exception){}catch(_:LinkageError){}};throw e}
                    return@HookInstaller HookHandle { immersive?.disable();var failure:Throwable?=null;handles.asReversed().forEach{try{it.unhook()}catch(e:Exception){failure=e}catch(e:LinkageError){failure=e}};failure?.let{throw it} }
                }
                if(feature==Feature.WORKSPACES){
                    val methods=listOf(HookSpecs.workspaceDispatch,HookSpecs.workspaceTrayResume,HookSpecs.workspaceTrayDestroy,HookSpecs.appLinks).map{resolve(it,param.classLoader,apk.path) ?: return@HookInstaller null}
                    val runtime=ensureWorkspace(param.classLoader);runtime.admit()
                    val handles=mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
                    val lease=acquireNavigation(methods.last(),param.classLoader)
                    try{
                        handles+=hook(methods[0]).intercept{chain->
                            val s=chain.thisObject;val a=chain.args.firstOrNull()
                            if(runtime.observesAccess(s)){val result=chain.proceed();try{runtime.accessChanged()}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)};result}
                            else if(s==null||a==null||!runtime.activeStore(s))chain.proceed() else synchronized(s){
                                var admitted=true;var prior:WorkspaceSurfaces.View?=null
                                try{admitted=runtime.before(s,a);if(admitted)prior=runtime.beforeView(s,a)}catch(e:Exception){if(runtime.managedCreation())throw e;registry?.callbackFailure(feature)}catch(e:LinkageError){if(runtime.managedCreation())throw e;registry?.callbackFailure(feature)}
                                if(!admitted)null else {
                                    val result=chain.proceed()
                                    try{if(runtime.needsObservation(a)){runtime.after(s,a,prior);registry?.callbackSuccess(feature);publishSnapshot(readConfig())}}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)}
                                    result
                                }
                            }
                        }
                        handles+=hook(methods[1]).intercept{chain->val result=chain.proceed();try{chain.thisObject?.let(runtime::trayResumed);registry?.callbackSuccess(feature);publishSnapshot(readConfig())}catch(_:Exception){registry?.callbackFailure(feature)}catch(_:LinkageError){registry?.callbackFailure(feature)};result}
                        handles+=hook(methods[2]).intercept{chain->try{chain.thisObject?.let(runtime::trayDestroyed)}catch(_:Exception){};chain.proceed()}
                    }catch(e:Throwable){handles.asReversed().forEach{try{it.unhook()}catch(_:Exception){}catch(_:LinkageError){}};runtime.disable();lease.close();throw e}
                    return@HookInstaller HookHandle{runtime.disable();var failure:Throwable?=null;handles.asReversed().forEach{try{it.unhook()}catch(e:Exception){failure=e}catch(e:LinkageError){failure=e}};try{lease.close()}catch(e:Exception){failure=e}catch(e:LinkageError){failure=e};failure?.let{throw it}}
                }
                if(feature==Feature.DOWNLOADS){
                    val method=resolve(HookSpecs.download,param.classLoader,apk.path) ?: return@HookInstaller null
                    val runtime=ensureB03(param.classLoader);runtime.admit(feature)
                    val handle=hook(method).intercept{chain->
                        val result=try{measured(DiagnosticArea.DOWNLOADS){runtime.download(chain.thisObject,chain.args)}}catch(_:Exception){registry?.callbackFailure(Feature.DOWNLOADS);LinkHookResult(false)}catch(_:LinkageError){registry?.callbackFailure(Feature.DOWNLOADS);LinkHookResult(false)}
                        if(result.handled){registry?.callbackSuccess(Feature.DOWNLOADS);publishSnapshot(readConfig());null}else chain.proceed()
                    }
                    return@HookInstaller HookHandle{runtime.disable(feature);handle.unhook()}
                }
                if(feature==Feature.URL_ROUTING){
                    val method=resolve(HookSpecs.appLinks,param.classLoader,apk.path) ?: return@HookInstaller null
                    val runtime=ensureB03(param.classLoader);runtime.admit(feature);val lease=acquireNavigation(method,param.classLoader)
                    return@HookInstaller HookHandle{runtime.disable(feature);lease.close()}
                }
                if (feature == Feature.APP_LINKS) {
                    val methods = listOf(HookSpecs.appLinks,HookSpecs.manualLinks,HookSpecs.contextMenu,HookSpecs.pageMenu).map { resolve(it,param.classLoader,apk.path) ?: return@HookInstaller null }
                    val runtime = ensureLinks(param.classLoader)
                    val handles=mutableListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
                    val lease=acquireNavigation(methods.first(),param.classLoader)
                    try {
                        for ((index,method) in methods.withIndex().drop(1)) {
                            handles += hook(method).intercept { chain ->
                                if (index==2) {
                                    try { runtime.captureMenu(chain.thisObject) } catch (_: Exception) { event("LINK_CONTEXT_UNAVAILABLE") }
                                    chain.proceed()
                                } else {
                                    val result = try {
                                        when(index) { 1 -> runtime.manual(chain.args); else -> runtime.page(chain.thisObject,chain.args) }
                                    } catch (_: Exception) {
                                        // No stock launch fallback after an uncertain managed action.
                                        registry?.callbackFailure(Feature.APP_LINKS); LinkHookResult(true,if(index==1) runtime.unit() else null)
                                    } catch (_: LinkageError) {
                                        registry?.callbackFailure(Feature.APP_LINKS); LinkHookResult(true,if(index==1) runtime.unit() else null)
                                    }
                                    if (result.handled) {
                                        registry?.callbackSuccess(Feature.APP_LINKS)
                                        publishSnapshot(readConfig())
                                        result.result
                                    } else chain.proceed()
                                }
                            }
                        }
                    } catch (e: Throwable) { handles.asReversed().forEach { try { it.unhook() } catch (_: Exception) {} catch (_: LinkageError) {} }; runtime.disable(); lease.close(); throw e }
                    return@HookInstaller HookHandle {
                        runtime.disable()
                        var failure: Throwable?=null
                        handles.asReversed().forEach { try { it.unhook() } catch (e: Exception) { failure=e } catch (e: LinkageError) { failure=e } }
                        try{lease.close()}catch(e:Exception){failure=e}catch(e:LinkageError){failure=e}
                        failure?.let { throw it }
                    }
                }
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
                    try { val config = readConfig(); r.reconcile(config); advancedRuntime?.refresh(); publishSnapshot(config) }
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
                        if (instance != null) {
                            context = WeakReference(instance)
                            // Track foreground lifecycle even before the independent feature is enabled.
                            try { ensureLinks(param.classLoader).attach(instance); b03Runtime?.attach(instance); workspaceRuntime?.attach(instance) } catch (_: Exception) { event("LINK_SURFACES_UNAVAILABLE") } catch (_: LinkageError) { event("LINK_SURFACES_UNAVAILABLE") }
                            try { advancedRuntime?.attach(instance) } catch (_: Exception) { event("GECKO_SURFACE_UNAVAILABLE") } catch (_: LinkageError) { event("GECKO_SURFACE_UNAVAILABLE") }
                        }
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
    private fun publishAdvanced(report:AdvancedReport) {
        val ctx=context.get()?:return
        diagnosticsExecutor.execute {
            try {
                val current=readConfig()?:return@execute
                if(current.revision!=report.revision)return@execute
                val bundle=Bundle().apply{putString("apk",TargetProfile.SHA256);putString("report",AdvancedReportCodec.encode(report))}
                ctx.contentResolver.call(Uri.parse("content://io.github.mikeyphw.iceravenx.diagnostics"),"advanced-report-v1",null,bundle)
            }catch(_:Exception){event("GECKO_DIAGNOSTICS_UNAVAILABLE")}
        }
    }
    private fun shutdown() {
        closeNativeSettings()
        try { listener?.let { preferences?.unregisterOnSharedPreferenceChangeListener(it) } } catch (_: Exception) { }
        try { registry?.close() } catch (_: Exception) { }
        try { linksRuntime?.close() } catch (_: Exception) {}
        try{b03Runtime?.close()}catch(_:Exception){}
        try{workspaceRuntime?.close()}catch(_:Exception){}
        try{extensionRuntime?.disable()}catch(_:Exception){}
        try{advancedRuntime?.close()}catch(_:Exception){}
        advancedRuntime=null;diagnosticActive=false
        extensionRuntime=null
        workspaceRuntime=null
        b03Runtime=null; linksRuntime=null; listener = null; preferences = null; registry = null; context.clear(); diagnosticsExecutor.shutdownNow()
    }
}
