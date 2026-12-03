package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Intent
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

/** All names and optimized descriptors are bound to the admitted APK. */
internal class B03Surfaces(private val loader:ClassLoader) {
    private fun type(n:String)=Class.forName(n,false,loader)
    val links=LinkSurfaces(loader)
    private val store=type("mozilla.components.browser.state.store.BrowserStore")
    private val browserState=type("mozilla.components.browser.state.state.BrowserState")
    private val session=type("mozilla.components.browser.state.state.SessionState")
    private val content=type("mozilla.components.browser.state.state.ContentState")
    private val engine=type("mozilla.components.concept.engine.EngineSession")
    private val state by lazy { type("mozilla.components.browser.state.state.content.DownloadState") }
    private val feature by lazy { type("mozilla.components.feature.downloads.DownloadsFeature") }
    private val useCases by lazy { type("mozilla.components.feature.downloads.DownloadsUseCases") }
    private val consumeType by lazy { type("mozilla.components.feature.downloads.DownloadsUseCases\$ConsumeDownloadUseCase") }
    private val cancelType by lazy { type("mozilla.components.feature.downloads.DownloadsUseCases\$CancelDownloadRequestUseCase") }
    private val useField by lazy { feature.getDeclaredField("useCases").apply{require(type==useCases);isAccessible=true} }
    private val featureStore by lazy { feature.getDeclaredField("store").apply{require(type==store);isAccessible=true} }
    private val consume by lazy { useCases.getDeclaredField("consumeDownload").apply{require(type==consumeType);isAccessible=true} }
    private val cancel by lazy { useCases.getDeclaredField("cancelDownloadRequest").apply{require(type==cancelType);isAccessible=true} }
    private val consumeInvoke by lazy { consumeType.getDeclaredMethod("invoke",String::class.java,String::class.java) }
    private val cancelInvoke by lazy { cancelType.getDeclaredMethod("invoke",String::class.java,String::class.java) }
    private val getContent=session.getDeclaredMethod("getContent")
    private val readState=type("mozilla.components.lib.state.Store").getDeclaredMethod("getState")
    private val selected=browserState.getDeclaredField("selectedTabId").apply{isAccessible=true}
    private val find=type("mozilla.components.browser.state.selector.SelectorsKt").getDeclaredMethod("findTabOrCustomTab",browserState,String::class.java)
    private val pending by lazy { content.getDeclaredField("download").apply{require(type==state);isAccessible=true} }
    private fun field(n:String)=state.getDeclaredField(n).apply{isAccessible=true}
    private val id by lazy{field("id")};private val url by lazy{field("url")};private val mime by lazy{field("contentType")};private val name by lazy{field("fileName")};private val size by lazy{field("contentLength")}
    private val privateField by lazy{field("private")};private val response by lazy{field("response")}
    private val rewrite by lazy { type("mozilla.components.concept.engine.request.RequestInterceptor\$InterceptionResponse\$Url").getDeclaredConstructor(String::class.java) }
    private val flags by lazy { type("mozilla.components.concept.engine.EngineSession\$LoadUrlFlags") }
    private val load by lazy { engine.getDeclaredMethod("loadUrl\$default",engine,String::class.java,engine,flags,Map::class.java,String::class.java,Boolean::class.javaPrimitiveType,Int::class.javaPrimitiveType) }
    private val desktop by lazy { engine.getDeclaredMethod("toggleDesktopMode",Boolean::class.javaPrimitiveType,Boolean::class.javaPrimitiveType) }
    private val tabs by lazy { type("mozilla.components.feature.tabs.TabsUseCases\$AddNewTabUseCase") }
    private val tabsConstructor by lazy { tabs.getDeclaredConstructor(store) }
    private val addPrivate by lazy { tabs.getDeclaredMethod("invoke\$default",tabs,String::class.java,Boolean::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,String::class.java,flags,String::class.java,String::class.java,engine,type("mozilla.components.browser.state.state.SessionState\$Source"),Boolean::class.javaPrimitiveType,String::class.java,Map::class.java,String::class.java,Int::class.javaPrimitiveType) }
    val originalDownload:Method by lazy { HookSpecs.download.named(loader) ?: error("missing download hook") }
    fun admit(feature:Feature){if(feature==Feature.DOWNLOADS){originalDownload;useField;featureStore;consume;cancel;consumeInvoke;cancelInvoke;pending;id;url;mime;name;size;privateField;response}else{rewrite;load;desktop;tabsConstructor;addPrivate}}
    data class Download(val session:LinkSurfaces.Session,val request:DownloadRequest,val id:String,val nativeReceiver:Any,val nativeTab:Any,val nativeState:Any,val store:Any)
    fun readDownload(receiver:Any?,tab:Any?,value:Any?):Download? {
        if(receiver==null||tab==null||value==null||!feature.isInstance(receiver)||!state.isInstance(value))return null
        val s=links.snapshot(tab) ?: return null;val raw=url.get(value) as? String ?: return null
        val downloadId=id.get(value) as? String ?: return null
        if(downloadId.length !in 1..160||downloadId.any{it.isISOControl()})return null
        val fileName=(name.get(value) as? String) ?: PublicTransfer.inferredName(raw)
        val req=DownloadRequest(raw,mime.get(value) as? String,fileName,(size.get(value) as? Number)?.toLong(),s.private||privateField.getBoolean(value),s.regular,response.get(value)!=null)
        return Download(s,req,downloadId,receiver,tab,value,featureStore.get(receiver) ?: return null)
    }
    fun isPending(d:Download):Boolean {
        val st=readState.invoke(d.store) ?: return false
        if(selected.get(st)!=d.session.id)return false
        val tab=find.invoke(null,st,d.session.id) ?: return false
        val s=links.snapshot(tab) ?: return false
        if(s!=d.session)return false
        val v=pending.get(getContent.invoke(tab)) ?: return false
        return id.get(v)==d.id && url.get(v)==d.request.url && !privateField.getBoolean(v)
    }
    fun consume(d:Download){consumeInvoke.invoke(consume.get(useField.get(d.nativeReceiver)),d.session.id,d.id)}
    fun cancel(d:Download){cancelInvoke.invoke(cancel.get(useField.get(d.nativeReceiver)),d.session.id,d.id)}
    fun native(d:Download){originalDownload.invoke(d.nativeReceiver,d.nativeTab,d.nativeState)}
    fun rewrite(url:String):Any=rewrite.newInstance(url)
    // DEX-verified optimized Kotlin default masks: URL is supplied, other flags/defaults remain native.
    fun load(engineSession:Any,url:String){load.invoke(null,engineSession,url,null,null,null,null,false,62)}
    fun desktop(engineSession:Any){desktop.invoke(engineSession,true,false)}
    fun privateTab(browserStore:Any,url:String):String = addPrivate.invoke(null,tabsConstructor.newInstance(browserStore),url,true,true,null,null,null,null,null,null,true,null,null,null,130046) as String
}

internal class B03Runtime(private val surfaces:B03Surfaces,private val config:(Feature)->Config?,private val otherPrompt:()->Boolean,private val event:(String)->Unit,private val workspaces:()->WorkspaceRuntime?={null}):Application.ActivityLifecycleCallbacks {
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var resumed=WeakReference<Activity>(null)
    private var application:Application?=null
    private var dialog:AlertDialog?=null
    private var promptFeature:Feature?=null
    private var closePrompt:(()->Unit)?=null
    private val bypassDownload=ThreadLocal<Boolean>()
    private val nativePass=linkedMapOf<String,Long>()
    private val bridgeWorker=java.util.concurrent.ThreadPoolExecutor(1,1,0L,java.util.concurrent.TimeUnit.MILLISECONDS,java.util.concurrent.ArrayBlockingQueue<Runnable>(8))
    fun admit(feature:Feature){surfaces.admit(feature)}
    private fun asyncBridge(task:()->String,complete:(String)->Unit){
        try{bridgeWorker.execute{val result=try{task()}catch(_:Exception){"UNCERTAIN"};main.post{safeCall{complete(result)}}}}
        catch(_:java.util.concurrent.RejectedExecutionException){complete("REFUSED")}
    }
    private data class Bypass(val engine:Any,val url:String,val until:Long)
    private var bypass:Bypass?=null
    private val dispatched=linkedMapOf<String,Long>()
    private val lock=Any()
    @Synchronized fun attach(app:Application){if(application==null){application=app;app.registerActivityLifecycleCallbacks(this)}}
    fun hasPrompt()=dialog?.isShowing==true
    fun disable(feature:Feature){main.post{if(promptFeature==feature){closePrompt?.invoke();dialog?.dismiss();dialog=null;promptFeature=null;closePrompt=null}}}
    fun close(){disable(Feature.DOWNLOADS);disable(Feature.URL_ROUTING);application?.unregisterActivityLifecycleCallbacks(this);application=null;resumed.clear();bridgeWorker.shutdown()}
    override fun onActivityResumed(activity:Activity){if(activity.javaClass.name=="org.mozilla.fenix.HomeActivity")resumed=WeakReference(activity)}
    override fun onActivityPaused(activity:Activity){if(resumed.get()===activity){resumed.clear();dialog?.dismiss();dialog=null;promptFeature=null;closePrompt=null}}
    override fun onActivityDestroyed(activity:Activity){if(resumed.get()===activity)onActivityPaused(activity)}
    override fun onActivityCreated(a:Activity,b:Bundle?){}
    override fun onActivityStarted(a:Activity){}
    override fun onActivityStopped(a:Activity){}
    override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
    private fun activity()=resumed.get()?.takeIf{!it.isFinishing&&!it.isDestroyed&&it.hasWindowFocus()}
    private fun toast(text:String){application?.let{Toast.makeText(it,text,Toast.LENGTH_LONG).show()}}
    private fun safeCall(block:()->Unit){try{block()}catch(_:Exception){event("B03_ACTION_REFUSED");toast("IceravenX could not complete the action.")}catch(_:LinkageError){event("B03_SURFACE_UNAVAILABLE")}}
    private fun mark(id:String):Boolean=synchronized(lock){
        val now=SystemClock.elapsedRealtime();dispatched.entries.removeAll{now-it.value>600000};if(id in dispatched)false else {if(dispatched.size>=256)dispatched.remove(dispatched.keys.first());dispatched[id]=now;true}
    }
    private fun unmark(id:String){synchronized(lock){dispatched.remove(id)}}
    private fun bridge(c:Config,source:String,id:String,request:DownloadRequest,rule:String,method:String):Bundle? {
        val app=application ?: return null
        return app.contentResolver.call(Uri.parse("content://io.github.mikeyphw.iceravenx.diagnostics"),method,null,Bundle().apply{
            putLong("revision",c.revision);putString("source",source);putString("id",id);putString("url",request.url);putString("name",request.filename);putString("mime",PublicTransfer.mime(request.mime).orEmpty());putLong("bytes",request.bytes ?: -1);putString("rule",rule)
        })
    }
    private fun queue(c:Config,source:String,id:String,r:DownloadRequest,rule:String):String = try{bridge(c,source,id,r,rule,"download-admit-v1")?.getString("status") ?: "UNCERTAIN"}catch(_:Exception){"UNCERTAIN"}
    private fun termux(c:Config,id:String,d:B03Surfaces.Download,rule:DownloadRule,a:Activity,valid:()->Boolean,complete:(Boolean)->Unit) {
        if(rule.app==null||AndroidLinkHandlers.identity(a.packageManager,rule.app.pkg)!=rule.app){complete(false);return}
        asyncBridge({
        val result=try{bridge(c,"download",id,d.request,rule.id,"termux-review-v1")}catch(_:Exception){null} ?: return@asyncBridge "REFUSED"
        if(result.getString("status")!="ACCEPTED")return@asyncBridge "REFUSED"
        result.getString("ticket") ?: "REFUSED"
        }){ticket->complete(if(ticket in setOf("REFUSED","UNCERTAIN")||!valid())false else try{a.startActivity(Intent().setComponent(ComponentName("io.github.mikeyphw.iceravenx","io.github.mikeyphw.iceravenx.settings.TermuxReviewActivity")).putExtra("ticket",ticket));true}catch(_:Exception){false})}
    }
    private fun native(d:B03Surfaces.Download){synchronized(lock){val now=SystemClock.elapsedRealtime();nativePass.entries.removeAll{now-it.value>600000};if(nativePass.size>=256)nativePass.remove(nativePass.keys.first());nativePass[TransferSpec.digest("browser\u0000${d.session.id}\u0000${d.id}")]=now};bypassDownload.set(true);try{surfaces.native(d)}finally{bypassDownload.remove()}}
    fun download(receiver:Any?,args:List<Any?>):LinkHookResult {
        if(bypassDownload.get()==true)return LinkHookResult(false)
        val c=config(Feature.DOWNLOADS) ?: return LinkHookResult(false)
        val d=surfaces.readDownload(receiver,args.getOrNull(0),args.getOrNull(1)) ?: return LinkHookResult(false)
        val decision=DownloadPolicy.decide(c.b03.current,d.request)
        val rule=decision.rule ?: return LinkHookResult(false)
        if(decision.destination==DownloadDestination.NATIVE)return LinkHookResult(false)
        val id=TransferSpec.digest("browser\u0000${d.session.id}\u0000${d.id}")
        synchronized(lock){if(nativePass[id]?.let{SystemClock.elapsedRealtime()-it<=600000}==true)return LinkHookResult(false)}
        // Browser callbacks are never blocked waiting for the companion or a user action.
        if(Looper.myLooper()!=Looper.getMainLooper())return LinkHookResult(false)
        val a=activity() ?: return LinkHookResult(false)
        if(!surfaces.isPending(d))return LinkHookResult(false)
        if(!mark(id))return LinkHookResult(true)
        if(hasPrompt()||otherPrompt()){unmark(id);return LinkHookResult(false)}
        val done=AtomicBoolean(false)
        fun valid()=config(Feature.DOWNLOADS)==c&&resumed.get()===a&&surfaces.isPending(d)
        fun finishNative(){if(done.compareAndSet(false,true)&&surfaces.isPending(d))native(d)}
        fun cancel(){if(done.compareAndSet(false,true)&&surfaces.isPending(d))surfaces.cancel(d)}
        val handlers=if(rule.destination in setOf(DownloadDestination.EXTERNAL,DownloadDestination.XDM)||rule.destination==DownloadDestination.ASK&&rule.maxBytes==0L&&!rule.wifiOnly&&rule.delayMinutes==0){
            ExternalRoutes.discover(a,d.request.url,d.request.mime,true).filter{rule.app==null||it.app==rule.app}
        }else emptyList()
        val labels=mutableListOf("Use Iceraven's original downloader")
        val actions=mutableListOf<()->Unit>({finishNative()})
        if(rule.destination in setOf(DownloadDestination.ASK,DownloadDestination.MANAGED)){
            labels+="Queue in IceravenX · ${rule.directory}\n${if(rule.wifiOnly)"Wi-Fi only" else "Any network"} · ${if(rule.maxBytes>0)"Max ${rule.maxBytes} bytes" else "No byte limit"} · ${rule.delayMinutes} min delay"
            actions+={if(valid()&&done.compareAndSet(false,true)){
                asyncBridge({queue(c,"download",id,d.request,rule.id)}){status->when(status){
                    "ACCEPTED"->{surfaces.consume(d);toast("Added to IceravenX queue.")}
                    "REFUSED"->{if(surfaces.isPending(d))native(d)}
                    "DUPLICATE"->{surfaces.cancel(d);toast("Duplicate transfer already recorded.")}
                    else->{toast("Queue acceptance could not be verified; inspect the companion before retrying.");event("QUEUE_ACCEPTANCE_UNCERTAIN")}
                }}
            }}
        }
        for(h in handlers){labels+="${h.label} · ${h.app.pkg}";actions+={if(valid()&&done.compareAndSet(false,true)){
            if(ExternalRoutes.launch(a,d.request.url,d.request.mime,true,h))surfaces.consume(d) else if(surfaces.isPending(d))native(d)
        }}}
        if(rule.destination==DownloadDestination.TERMUX){labels+="Review Termux curl handoff";actions+={if(valid()&&done.compareAndSet(false,true)){
            termux(c,id,d,rule,a,::valid){ok->if(ok)surfaces.consume(d) else if(surfaces.isPending(d))native(d)}
        }}}
        if(labels.size==1){unmark(id);return LinkHookResult(false)}
        return try{
            var selected=-1
            val picker=AlertDialog.Builder(a).setTitle("Download · ${d.request.filename}\n${WebTarget.parse(d.request.url)?.host.orEmpty()}")
                .setSingleChoiceItems(labels.toTypedArray(),selected){dialog,which->
                    selected=which;(dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=RoutingPresentation.selectedIndex(selected,actions.size)!=null
                }
                .setNegativeButton("Cancel request"){_,_->safeCall{cancel()}}
                .setPositiveButton("Continue"){dlg,_->safeCall{
                    val which=RoutingPresentation.selectedIndex((dlg as AlertDialog).listView.checkedItemPosition,actions.size)
                    if(valid()&&which!=null)actions[which]() else if(surfaces.isPending(d))finishNative()
                }}.create()
            picker.setOnCancelListener{safeCall{cancel()}}
            picker.setOnDismissListener{if(dialog===picker){dialog=null;promptFeature=null;closePrompt=null};if(!done.get())safeCall{cancel()}}
            promptFeature=Feature.DOWNLOADS;closePrompt={safeCall{finishNative()}};dialog=picker
            picker.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);picker.show()
            picker.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=false;LinkHookResult(true)
        }catch(_:Exception){unmark(id);dialog=null;promptFeature=null;closePrompt=null;LinkHookResult(false)}
    }
    private fun loadOnce(engine:Any,url:String){
        synchronized(lock){bypass=Bypass(engine,url,SystemClock.elapsedRealtime()+10000)}
        try{surfaces.load(engine,url)}catch(e:Exception){synchronized(lock){bypass=null};throw e}
    }
    fun navigate(receiver:Any?,args:List<Any?>):LinkHookResult {
        val engine=args.getOrNull(0) ?: return LinkHookResult(false);val url=args.getOrNull(1) as? String ?: return LinkHookResult(false)
        val c=config(Feature.URL_ROUTING) ?: return LinkHookResult(false)
        synchronized(lock){val b=bypass;if(b!=null){if(b.until<SystemClock.elapsedRealtime())bypass=null else if(b.engine===engine&&b.url==url){bypass=null;return LinkHookResult(true)}}}
        val store=receiver?.let(surfaces.links::store) ?: return LinkHookResult(false)
        val session=surfaces.links.forEngine(store,engine) ?: return LinkHookResult(false)
        val request=NavigationRequest(url,args.getOrNull(2) as? String,session.regular,session.private,args.getOrNull(3)==true,args.getOrNull(6)==true,args.getOrNull(5)==true,args.getOrNull(7)==true)
        val d=NavigationPolicy.decide(c.b03.current,request,workspaces()?.available(store)==true);val rule=d.rule ?: return LinkHookResult(false)
        val target=d.target ?: url
        if(d.action==NavigationAction.NATIVE)return LinkHookResult(false)
        if(d.action==NavigationAction.WORKSPACE&&workspaces()?.hasGroup(store,rule.argument)!=true)return LinkHookResult(true)
        if(d.action==NavigationAction.EXTERNAL&&c.allows(Feature.APP_LINKS)&&!NavigationPolicy.externalAllowed(c.links.current,rule.app!!,request))return LinkHookResult(true)
        if(d.action==NavigationAction.DOWNLOAD&&config(Feature.DOWNLOADS)!=c)return LinkHookResult(false)
        if(!rule.confirm){when(d.action){
            NavigationAction.BROWSER->return LinkHookResult(true)
            NavigationAction.BLOCK->return LinkHookResult(true,surfaces.links.deny)
            NavigationAction.REWRITE,NavigationAction.STRIP_TRACKING->{val result=surfaces.rewrite(target);synchronized(lock){bypass=Bypass(engine,target,SystemClock.elapsedRealtime()+10000)};return LinkHookResult(true,result)}
            else->{}
        }}
        val active=resumed.get() ?: return LinkHookResult(false)
        if(hasPrompt()||otherPrompt())return LinkHookResult(false)
        val started=SystemClock.elapsedRealtime()
        val key=TransferSpec.digest("nav\u0000${session.id}\u0000$url\u0000${rule.id}")
        // Coalesce a duplicate in-flight route, but not a later user gesture after dismissal.
        if(!mark(key))return LinkHookResult(true,surfaces.links.deny)
        fun valid()=config(Feature.URL_ROUTING)==c&&resumed.get()===active&&surfaces.links.selected(store)==session&&SystemClock.elapsedRealtime()-started<=60000L
        fun fallback(){if(valid()&&WebTarget.parse(url)!=null)loadOnce(engine,url)}
        main.post{
            try{
                if(!valid()||activity()==null){unmark(key);return@post}
                if(hasPrompt()||otherPrompt()){unmark(key);fallback();return@post}
                val handlers=if(d.action==NavigationAction.EXTERNAL)ExternalRoutes.discover(active,target).filter{it.app==rule.app}else emptyList()
                if(d.action==NavigationAction.EXTERNAL&&handlers.isEmpty()){unmark(key);fallback();toast("Configured destination is unavailable.");return@post}
                val done=AtomicBoolean(false)
                fun action(index:Int){
                    if(!valid()||!done.compareAndSet(false,true))return
                    when(d.action){
                        NavigationAction.BLOCK->{}
                        NavigationAction.BROWSER,NavigationAction.REWRITE,NavigationAction.STRIP_TRACKING->loadOnce(engine,target)
                        NavigationAction.DESKTOP->{surfaces.desktop(engine);loadOnce(engine,target)}
                        NavigationAction.PRIVATE_TAB->surfaces.privateTab(store,target)
                        NavigationAction.WORKSPACE->when(workspaces()?.route(store,rule.argument,target) ?: WorkspaceRuntime.OpenResult.REFUSED){
                            WorkspaceRuntime.OpenResult.OPENED->toast("Opened in ${rule.argument} workspace.")
                            WorkspaceRuntime.OpenResult.REFUSED->fallback()
                            WorkspaceRuntime.OpenResult.UNCERTAIN->toast("Workspace dispatch uncertain. Inspect native tabs before retry.")
                        }
                        NavigationAction.EXTERNAL->{if(!ExternalRoutes.launch(active,target,null,false,handlers[index]))fallback()}
                        NavigationAction.DOWNLOAD->{
                            val r=DownloadRequest(target,null,PublicTransfer.inferredName(target),null,false,true,false)
                            asyncBridge({queue(c,"navigation",TransferSpec.digest("route\u0000${session.id}\u0000$target\u0000$started"),r,rule.id)}){status->
                            when(status){"ACCEPTED"->toast("Added to IceravenX queue.");"REFUSED"->fallback();"DUPLICATE"->toast("Transfer already recorded.");else->toast("Queue acceptance unknown. Inspect the companion.")}}
                        }
                        else->{}
                    }
                }
                if(!rule.confirm&&d.action in setOf(NavigationAction.DESKTOP,NavigationAction.WORKSPACE)){try{action(0)}finally{unmark(key)};return@post}
                val message="${d.action.name.replace('_',' ')}\n${target.take(1000)}\nNo browser credentials or headers are shared."
                val builder=AlertDialog.Builder(active).setTitle("Route · ${RoutingPresentation.words(d.action)}")
                if(handlers.isNotEmpty())builder.setTitle("Choose destination · ${target.take(160)}").setSingleChoiceItems(handlers.map{"${it.label} · ${it.app.pkg}"}.toTypedArray(),-1){dialog,which->(dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled=RoutingPresentation.selectedIndex(which,handlers.size)!=null} else builder.setMessage(message)
                val picker=builder.setNegativeButton("Open original"){_,_->safeCall{if(done.compareAndSet(false,true))fallback()}}
                    .setPositiveButton("Confirm"){dlg,_->safeCall{if(handlers.isEmpty())action(0)else RoutingPresentation.selectedIndex((dlg as AlertDialog).listView.checkedItemPosition,handlers.size)?.let{action(it)}}}.create()
                picker.setOnDismissListener{unmark(key);if(dialog===picker){dialog=null;promptFeature=null;closePrompt=null}}
                promptFeature=Feature.URL_ROUTING;closePrompt={safeCall{if(done.compareAndSet(false,true))fallback()}};dialog=picker
                picker.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);picker.show()
                if(handlers.isNotEmpty())picker.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=false
            }catch(_:Exception){unmark(key);safeCall{fallback()}}
        }
        return LinkHookResult(true,surfaces.links.deny)
    }
}
