package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.net.Uri
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Exact target-side access only. All required reflection resolves before either hook is installed. */
internal class LinkSurfaces(private val loader: ClassLoader) {
    private fun type(name: String) = Class.forName(name,false,loader)
    private val components = type("org.mozilla.fenix.FenixApplication").getDeclaredMethod("getComponents")
    private val core = type("org.mozilla.fenix.components.Components").getDeclaredMethod("getCore")
    private val getStore = type("org.mozilla.fenix.components.Core").getDeclaredMethod("getStore")
    private val state = type("mozilla.components.browser.state.state.BrowserState")
    private val store = type("mozilla.components.browser.state.store.BrowserStore")
    private val session = type("mozilla.components.browser.state.state.SessionState")
    private val tab = type("mozilla.components.browser.state.state.TabSessionState")
    private val external = type("mozilla.components.browser.state.state.SessionState\$Source\$External")
    private val content = type("mozilla.components.browser.state.state.ContentState")
    private val engine = type("mozilla.components.concept.engine.EngineSession")
    private val interceptor = type("mozilla.components.feature.app.links.AppLinksInterceptor")
    private val menuFeature = type("mozilla.components.feature.contextmenu.ContextMenuFeature")
    private val menuStore = menuFeature.getDeclaredField("store").apply { require(type == store); isAccessible = true }
    private val pageMenu = type("org.mozilla.fenix.browser.applinks.OpenInAppMenuItemProvider")
    private val pageStore = pageMenu.getDeclaredField("browserStore").apply { require(type == store); isAccessible = true }
    private val menuTarget = pageMenu.getDeclaredField("target").apply { isAccessible = true }
    private val browserTabTarget = type("org.mozilla.fenix.components.menu.MenuTarget\$BrowserTab")
    private val openEvent = type("org.mozilla.fenix.components.menu.store.MenuAction\$OpenInApp")
    private val dismissMenu = type("org.mozilla.fenix.components.menu.DefaultMenuHost").getDeclaredMethod("dismiss")
    private val storeField = interceptor.getDeclaredField("store").apply { require(type == store); isAccessible = true }
    private val readState = type("mozilla.components.lib.state.Store").getDeclaredMethod("getState").apply { isAccessible = true }
    private val selectedId = state.getDeclaredField("selectedTabId").apply { isAccessible = true }
    private val select = type("mozilla.components.browser.state.selector.SelectorsKt").getDeclaredMethod("findTabOrCustomTab",state,engine).apply { isAccessible = true }
    private val selectId = type("mozilla.components.browser.state.selector.SelectorsKt").getDeclaredMethod("findTabOrCustomTab",state,String::class.java).apply { isAccessible = true }
    private val getContent = session.getDeclaredMethod("getContent").apply { isAccessible = true }
    private val getSource = session.getDeclaredMethod("getSource").apply { isAccessible = true }
    private val getId = session.getDeclaredMethod("getId").apply { isAccessible = true }
    private val privateField = content.getDeclaredField("private").apply { require(type == Boolean::class.javaPrimitiveType); isAccessible = true }
    private val urlField = content.getDeclaredField("url").apply { require(type == String::class.java); isAccessible = true }
    private val getLink = type("mozilla.components.feature.contextmenu.ContextMenuCandidateKt").getDeclaredMethod("getLink",type("mozilla.components.concept.engine.HitResult")).apply { isAccessible = true }
    val deny = type("mozilla.components.concept.engine.request.RequestInterceptor\$InterceptionResponse\$Deny").getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null) ?: error("missing Deny singleton")
    val unit = type("kotlin.Unit").getDeclaredField("INSTANCE").get(null) ?: error("missing Unit singleton")
    data class Session(val id: String, val url: String, val private: Boolean, val regular: Boolean)
    fun appStore(app: Application): Any? = components.invoke(app)?.let { core.invoke(it) }?.let { getStore.invoke(it) }
    fun store(receiver: Any): Any? = storeField.get(receiver)
    fun contextStore(receiver: Any): Any? = menuStore.get(receiver)
    fun pageStore(receiver: Any): Any? = pageStore.get(receiver)
    fun isPageOpen(receiver: Any, event: Any?) = openEvent.isInstance(event) && browserTabTarget.isInstance(menuTarget.get(receiver))
    fun dismiss(menu: Any?) { if (menu != null) dismissMenu.invoke(menu) }
    fun snapshot(value: Any?): Session? {
        if (value == null || !session.isInstance(value)) return null
        val c = getContent.invoke(value) ?: return null
        val source = getSource.invoke(value) ?: return null
        return Session(getId.invoke(value) as String,urlField.get(c) as String,privateField.getBoolean(c),tab.isInstance(value) && !external.isInstance(source))
    }
    fun forEngine(s: Any, e: Any): Session? {
        val st = readState.invoke(s) ?: return null
        val v = snapshot(select.invoke(null,st,e)) ?: return null
        return v.takeIf { !it.regular || it.id == selectedId.get(st) }
    }
    fun selected(s: Any): Session? {
        val st = readState.invoke(s) ?: return null
        val id = selectedId.get(st) as? String ?: return null
        return snapshot(selectId.invoke(null,st,id))
    }
    fun manual(session: Any?, hit: Any?): Pair<Session,String>? = snapshot(session)?.let { s -> (getLink.invoke(null,hit) as? String)?.let { s to it } }
}

/** A handled null means stay in the browser; unhandled means invoke the original hook chain once. */
internal data class LinkHookResult(val handled: Boolean, val result: Any? = null)
internal class AppLinksRuntime(private val surfaces: LinkSurfaces, private val config: () -> Config?, private val event: (String)->Unit, private val otherPrompt: ()->Boolean = {false}) : Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var resumed = WeakReference<Activity>(null)
    @Volatile private var browserStore = WeakReference<Any>(null)
    @Volatile private var application: Application? = null
    private var dialog: AlertDialog? = null
    private val prompts = LinkPromptGate()
    private var lastLaunch = -3000L
    private val executor = ThreadPoolExecutor(0,1,10L,TimeUnit.SECONDS,ArrayBlockingQueue(16),{ task -> Thread(task,"iceravenx-links").apply { isDaemon=true } },ThreadPoolExecutor.AbortPolicy())
    @Synchronized fun attach(app: Application) { if (application == null) { application=app; app.registerActivityLifecycleCallbacks(this) } }
    fun unit(): Any = surfaces.unit
    fun hasPrompt()=dialog?.isShowing==true
    fun disable() { main.post { prompts.invalidate(); dialog?.dismiss(); dialog=null } }
    fun close() { disable(); application?.unregisterActivityLifecycleCallbacks(this); application=null; resumed.clear(); browserStore.clear(); executor.shutdownNow() }
    override fun onActivityResumed(activity: Activity) { if (activity.javaClass.name == "org.mozilla.fenix.HomeActivity") resumed=WeakReference(activity) }
    override fun onActivityPaused(activity: Activity) { if (resumed.get()===activity) { resumed.clear(); disable() } }
    override fun onActivityDestroyed(activity: Activity) { if (resumed.get()===activity) { resumed.clear(); disable() } }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    private fun currentStore(): Any? = browserStore.get() ?: application?.let(surfaces::appStore)?.also { browserStore=WeakReference(it) }
    private fun activity() = resumed.get()?.takeIf { !it.isFinishing && !it.isDestroyed  }
    private fun report(session: LinkSurfaces.Session, decision: LinkDecision, reason: LinkReason=decision.reason) {
        if (session.private || !session.regular) return
        val app=application ?: return
        val revision=config()?.revision ?: return
        try { executor.execute {
            try { app.contentResolver.call(Uri.parse("content://io.github.mikeyphw.iceravenx.diagnostics"),"link-history-v1",null,Bundle().apply {
                putLong("revision",revision); putString("action",decision.action.name); putString("reason",reason.name)
            }) } catch (_: Exception) { event("LINK_HISTORY_UNAVAILABLE") }
        } } catch (_: Exception) { }
    }
    private fun remember(c: Config, s: LinkSurfaces.Session, target: WebTarget, handler: AndroidLinkHandler, scope: RememberScope) {
        if (s.private || !s.regular) return
        val app=application ?: return
        try { executor.execute {
            try { val accepted=app.contentResolver.call(Uri.parse("content://io.github.mikeyphw.iceravenx.diagnostics"),"remember-link-v1",null,Bundle().apply {
                putLong("revision",c.revision); putString("scope",scope.name); putString("domain",target.host); putString("package",handler.identity.pkg); putString("signer",handler.identity.signer)
            })?.getBoolean("accepted")==true
                if (!accepted) event("LINK_REMEMBER_REFUSED")
                main.post { android.widget.Toast.makeText(app,if(accepted) "IceravenX rule saved" else "Link opened; rule not saved",android.widget.Toast.LENGTH_SHORT).show() }
            } catch (_: Exception) { event("LINK_REMEMBER_REFUSED"); main.post { android.widget.Toast.makeText(app,"Link opened; rule not saved",android.widget.Toast.LENGTH_SHORT).show() } }
        } } catch (_: Exception) { event("LINK_REMEMBER_REFUSED"); main.post { android.widget.Toast.makeText(app,"Link opened; rule not saved",android.widget.Toast.LENGTH_SHORT).show() } }
    }
    private fun candidates(s: LinkSurfaces.Session, url: String, c: Config, gesture: Boolean, redirect: Boolean, subframe: Boolean, manual: Boolean): Pair<LinkDecision,List<AndroidLinkHandler>> {
        val ctx=application ?: return LinkDecision(LinkAction.BROWSER,LinkReason.UNKNOWN_SESSION) to emptyList()
        val handlers=AndroidLinkHandlers.discover(ctx,url)
        val req=LinkRequest(url,handlers.map { it.identity },AndroidLinkHandlers.default(ctx,url,handlers),true,s.private,gesture,redirect,subframe,manual)
        return AppLinksPolicy.decide(c.links.current,req) to handlers
    }
    private fun valid(c: Config, s: LinkSurfaces.Session, url: String, manual: Boolean): Boolean {
        if (config()!=c || activity()==null) return false
        val store=currentStore() ?: return false
        val current=surfaces.selected(store) ?: return false
        return current.regular && current.id==s.id && current.private==s.private && (current.url==s.url || !manual && current.url==url)
    }
    private fun launch(c: Config,s: LinkSurfaces.Session,url: String,h: AndroidLinkHandler,manual: Boolean): Boolean {
        if (!valid(c,s,url,manual) || SystemClock.elapsedRealtime()-lastLaunch < 1500L) return false
        val a=activity() ?: return false
        val (latest,_) = candidates(s,url,c,true,false,false,manual)
        if (latest.action !in setOf(LinkAction.ASK,LinkAction.LAUNCH) || h.identity !in latest.apps) return false
        if (!c.links.current.admits(h.identity)) return false
        if (!AndroidLinkHandlers.launch(a,url,h)) return false
        lastLaunch=SystemClock.elapsedRealtime();return true
    }
    /** For ASK the page remains in the browser; user rejection, stale context and failures are natural fallbacks. */
    private fun ask(c: Config,s: LinkSurfaces.Session,url: String,d: LinkDecision,handlers: List<AndroidLinkHandler>,manual: Boolean) {
        main.post {
            try {
                if (!valid(c,s,url,manual) || dialog?.isShowing==true || otherPrompt()) return@post
                val a=activity() ?: return@post
                val target=WebTarget.parse(url) ?: return@post
                val choices=handlers.filter { it.identity in d.apps }.distinctBy { it.component }
                if (choices.isEmpty()) return@post
                // A contextual browser action never preselects an external destination.
                var index=if(manual)-1 else 0
                val token=prompts.issue(SystemClock.elapsedRealtime())
                val picker=AlertDialog.Builder(a).setTitle(if(manual)"Link actions · ${target.host}" else "Open link in app?")
                    .setSingleChoiceItems(choices.map { "${it.label} · ${it.identity.pkg}" }.toTypedArray(),index) { pickerDialog,i ->
                        index=i
                        (pickerDialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=i in choices.indices
                    }
                    .setNegativeButton("Stay in browser") { _,_ -> report(s,d,LinkReason.USER_CANCELLED) }
                    .setNeutralButton("Link details") { _,_ ->
                        if (prompts.isCurrent(token,SystemClock.elapsedRealtime()) && valid(c,s,url,manual)) {
                            val details=AlertDialog.Builder(a).setTitle("Link details").setMessage("${target.scheme}://${target.host}:${target.port}\n${target.rawPath.take(512)}\n\nQuery and fragment are not stored. The selected app receives the original URL.")
                                .setPositiveButton("Back") { _,_ -> dialog=null; ask(c,s,url,d,handlers,manual) }.setNegativeButton("Cancel",null).create()
                            dialog=details; details.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);details.show()
                        }
                    }
                    .setPositiveButton(if(manual)"Review action" else "Continue") { _,_ ->
                        if (!prompts.isCurrent(token,SystemClock.elapsedRealtime()) || !valid(c,s,url,manual)) return@setPositiveButton
                        val chosen=choices.getOrNull(index) ?: return@setPositiveButton
                        if (s.private) {
                            if (!prompts.consume(token,SystemClock.elapsedRealtime())) return@setPositiveButton
                            val ok=launch(c,s,url,chosen,manual);report(s,d,if(ok) LinkReason.OPENED else LinkReason.LAUNCH_FAILED)
                        } else {
                            val options=arrayOf("Open once","Remember app","Remember domain","Remember domain + app")
                            val confirm=AlertDialog.Builder(a).setTitle("${chosen.label} · ${target.host}").setItems(options) { _,i ->
                                if (!valid(c,s,url,manual) || !prompts.consume(token,SystemClock.elapsedRealtime())) return@setItems
                                val ok=launch(c,s,url,chosen,manual);report(s,d,if(ok) LinkReason.OPENED else LinkReason.LAUNCH_FAILED)
                                if (ok && i>0) remember(c,s,target,chosen,RememberScope.entries[i-1])
                            }.setNegativeButton("Stay in browser",null).create()
                            dialog=confirm;confirm.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);confirm.show()
                        }
                    }.create()
                dialog=picker;picker.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);picker.show()
                picker.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=index in choices.indices
            } catch (_: Exception) { event("LINK_PROMPT_REFUSED") }
        }
    }
    fun navigate(receiver: Any?,args: List<Any?>): LinkHookResult {
        val c=config() ?: return LinkHookResult(false)
        val url=args.getOrNull(1) as? String ?: return LinkHookResult(false)
        // Preserve browser authentication, wallet and custom-scheme routing; M07A manages web links only.
        if (!url.startsWith("http:",true) && !url.startsWith("https:",true)) return LinkHookResult(false)
        if (WebTarget.parse(url)==null) return LinkHookResult(true)
        val store=receiver?.let(surfaces::store) ?: return LinkHookResult(true)
        browserStore=WeakReference(store)
        val s=surfaces.forEngine(store,args[0] ?: return LinkHookResult(true)) ?: return LinkHookResult(true)
        if (!s.regular) return LinkHookResult(s.private)
        val gesture=args[3]==true
        val redirect=args[5]==true;val subframe=args[7]==true
        val (d,handlers)=candidates(s,url,c,gesture,redirect,subframe,false)
        if (d.action==LinkAction.NATIVE) return LinkHookResult(false)
        when(d.action) {
            LinkAction.LAUNCH -> {
                val handler=handlers.filter { it.identity in d.apps }.singleOrNull()
                if (Looper.myLooper()==Looper.getMainLooper() && handler!=null && activity()?.hasWindowFocus()==true && dialog?.isShowing!=true && !otherPrompt()) {
                    if (launch(c,s,url,handler,false)) { report(s,d,LinkReason.OPENED);return LinkHookResult(true,surfaces.deny) }
                    report(s,d,LinkReason.LAUNCH_FAILED)
                } else {
                    // Multiple activities or off-main delivery must not silently launch an arbitrary component.
                    ask(c,s,url,d,handlers,false)
                }
            }
            LinkAction.ASK -> ask(c,s,url,d,handlers,false)
            else -> report(s,d)
        }
        return LinkHookResult(true)
    }
    fun captureMenu(receiver: Any?) { receiver?.let(surfaces::contextStore)?.let { browserStore=WeakReference(it) } }
    fun page(receiver: Any?,args: List<Any?>): LinkHookResult {
        val c=config() ?: return LinkHookResult(false)
        if (receiver==null || !surfaces.isPageOpen(receiver,args.getOrNull(0))) return LinkHookResult(false)
        val store=surfaces.pageStore(receiver) ?: return LinkHookResult(false)
        val s=surfaces.selected(store) ?: return LinkHookResult(false)
        if (!s.url.startsWith("http:",true) && !s.url.startsWith("https:",true)) return LinkHookResult(false)
        if (!s.regular || WebTarget.parse(s.url)==null) return LinkHookResult(true)
        browserStore=WeakReference(store)
        val (d,h)=candidates(s,s.url,c,true,false,false,true)
        surfaces.dismiss(args.getOrNull(1))
        if (d.action==LinkAction.ASK) ask(c,s,s.url,d,h,true) else report(s,d)
        return LinkHookResult(true)
    }
    fun manual(args: List<Any?>): LinkHookResult {
        val c=config() ?: return LinkHookResult(false)
        val (s,url)=surfaces.manual(args.getOrNull(0),args.getOrNull(1)) ?: return LinkHookResult(true,surfaces.unit)
        if (!url.startsWith("http:",true) && !url.startsWith("https:",true)) return LinkHookResult(false)
        if (!s.regular || WebTarget.parse(url)==null) return LinkHookResult(true,surfaces.unit)
        val (d,h)=candidates(s,url,c,true,false,false,true)
        if (d.action==LinkAction.ASK) ask(c,s,url,d,h,true) else report(s,d)
        return LinkHookResult(true,surfaces.unit)
    }
}
