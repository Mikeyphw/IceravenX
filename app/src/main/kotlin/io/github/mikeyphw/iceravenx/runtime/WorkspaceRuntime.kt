package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import android.os.SystemClock
import android.util.AtomicFile
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast
import io.github.mikeyphw.iceravenx.foundation.*
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/** Browser-owned metadata. No exported workspace provider, private disk state or native engine replacement. */
internal class WorkspaceRuntime(private val surfaces:WorkspaceSurfaces,private val config:()->Config?,private val otherPrompt:()->Boolean,private val event:(String)->Unit):Application.ActivityLifecycleCallbacks {
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var application:Application?=null
    @Volatile private var ready=false
    @Volatile private var storageError=false
    @Volatile private var normal=WorkspaceBook()
    private var privateBook=WorkspaceBook.privateSession()
    @Volatile private var store:Any?=null
    @Volatile private var appStore:Any?=null
    @Volatile private var trayStateStore:Any?=null
    private var file:AtomicFile?=null
    private var activity=WeakReference<Activity>(null)
    private var tray=WeakReference<Any>(null)
    private var button:Button?=null
    private var panel:WorkspacePanel?=null
    private val dialogs=mutableSetOf<AlertDialog>()
    private var lastExpire=0L
    private val refreshScheduled=AtomicBoolean(false)
    private data class Creation(val store:Any,val url:String,val group:String,val pin:Boolean,val privateMode:Boolean,var key:TabKey?=null)
    private val creating=ThreadLocal<Creation>()
    private val bypass=WorkspaceRouteGate()
    private val tick=object:Runnable{override fun run(){
        if(config()==null||application==null){removeUi();return}
        try{pulse()}catch(_:Exception){event("WORKSPACE_REFRESH_REFUSED");removeUi()}catch(_:LinkageError){event("WORKSPACE_SURFACE_UNAVAILABLE");removeUi()}
        if(activity.get()!=null)main.postDelayed(this,750)
    }}
    fun observesAccess(s:Any?)=s!=null&&(s===appStore||s===trayStateStore)&&config()!=null
    fun accessChanged(){
        val check=Runnable{try{val a=activity.get();val mode=a?.let(surfaces::access);val admitted=access();if(mode==null||mode.locked&&mode.privateMode){privateBook=WorkspaceBook.privateSession();removeUi()}else if(admitted==null||panel?.privateMode?.let{it!=admitted.privateMode}==true)removeUi()}catch(_:Exception){privateBook=WorkspaceBook.privateSession();removeUi()}}
        if(Looper.myLooper()==Looper.getMainLooper())check.run() else main.postAtFrontOfQueue(check)
    }
    fun activeStore(s:Any?)=ready&&s!=null&&s===store&&surfaces.isStore(s)&&config()!=null
    @Volatile private var promptCount=0
    fun hasPrompt()=promptCount>0
    private fun <T> disk(block:()->T):T {val policy=StrictMode.allowThreadDiskWrites();return try{block()}finally{StrictMode.setThreadPolicy(policy)}}
    @Synchronized fun attach(app:Application){
        if(application!=null)return
        application=app;app.registerActivityLifecycleCallbacks(this)
        main.post{try{
            store=surfaces.store(app);appStore=surfaces.appStoreOf(app)
            val path=File(app.noBackupFilesDir,"iceravenx-workspaces-v1")
            require(!java.nio.file.Files.isSymbolicLink(path.toPath()))
            file=AtomicFile(path)
            normal=disk{val f=file!!;if(f.baseFile.exists()||File(path.path+".bak").exists())f.openRead().use{input->val bytes=input.readNBytesCompat(WorkspaceCodec.MAX+1);require(bytes.size<=WorkspaceCodec.MAX);WorkspaceCodec.decode(bytes.toString(Charsets.UTF_8))}else WorkspaceBook()}
            ready=true;storageError=false;refresh()
        }catch(_:Exception){ready=false;storageError=file!=null&&store!=null;event("WORKSPACE_STORAGE_UNAVAILABLE")}catch(_:LinkageError){ready=false;event("WORKSPACE_SURFACE_UNAVAILABLE")}}
    }
    private fun java.io.InputStream.readNBytesCompat(limit:Int):ByteArray {val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);while(out.size()<limit){val n=read(buffer,0,minOf(buffer.size,limit-out.size()));if(n<0)break;out.write(buffer,0,n)};return out.toByteArray()}
    private fun save(next:WorkspaceBook){
        require(Looper.myLooper()==Looper.getMainLooper()&&!next.privateBook)
        if(next==normal)return
        val raw=WorkspaceCodec.encode(next).toByteArray(Charsets.UTF_8);require(raw.size<=WorkspaceCodec.MAX)
        val f=file ?: error("workspace storage missing")
        disk{val output=f.startWrite();try{output.write(raw);f.finishWrite(output)}catch(e:Throwable){f.failWrite(output);throw e}}
        normal=next
    }
    fun admit(){main.post{if(activity.get()!=null){main.removeCallbacks(tick);main.post(tick)}}}
    fun disable(){main.post{main.removeCallbacks(tick);removeUi();privateBook=WorkspaceBook.privateSession();bypass.clear()}}
    fun close(){disable();application?.unregisterActivityLifecycleCallbacks(this);application=null;store=null;appStore=null;trayStateStore=null;ready=false;activity.clear();tray.clear()}
    override fun onActivityResumed(a:Activity){if(a.javaClass.name=="org.mozilla.fenix.HomeActivity"){activity=WeakReference(a);main.removeCallbacks(tick);main.post(tick)}}
    override fun onActivityPaused(a:Activity){if(activity.get()===a){activity.clear();main.removeCallbacks(tick);removeUi();privateBook=WorkspaceBook.privateSession()}}
    override fun onActivityDestroyed(a:Activity){if(activity.get()===a)onActivityPaused(a)}
    override fun onActivityCreated(a:Activity,b:Bundle?){}
    override fun onActivityStarted(a:Activity){}
    override fun onActivityStopped(a:Activity){}
    override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
    fun trayResumed(fragment:Any){main.post{tray=WeakReference(fragment);trayStateStore=surfaces.trayStoreOf(fragment);if(activity.get()!=null){main.removeCallbacks(tick);main.post(tick)}}}
    fun trayDestroyed(fragment:Any){main.post{if(tray.get()===fragment){tray.clear();trayStateStore=null;removeUi()}}}
    private fun access():WorkspaceSurfaces.Access? {val a=activity.get() ?: return null;val t=tray.get() ?: return null;return surfaces.trayAccess(a,t)}
    private fun refresh():WorkspaceSurfaces.View? {
        val s=store ?: return null;if(!activeStore(s))return null
        val privateAccess=access()?.privateMode==true
        val v=surfaces.view(s,privateAccess)
        if(v.restored){save(normal.reconcile(v.tabs,true));if(privateAccess)privateBook=privateBook.reconcile(v.tabs,true) else if(v.tabs.none{it.privateTab})privateBook=WorkspaceBook.privateSession()}
        return v
    }
    private fun scheduleRefresh(){if(refreshScheduled.compareAndSet(false,true))main.post{refreshScheduled.set(false);try{refresh()}catch(_:Exception){event("WORKSPACE_REFRESH_REFUSED")}catch(_:LinkageError){event("WORKSPACE_SURFACE_UNAVAILABLE")}}}
    /** Called under the exact native Store monitor, only for the admitted BrowserStore instance. */
    fun before(s:Any,action:Any):Boolean {
        if(!activeStore(s))return true
        val creation=creating.get()
        if(creation!=null&&creation.store===s){
            val t=surfaces.created(action,creation.privateMode)
            if(t!=null){
                require(creation.key==null&&t.regular&&t.privateTab==creation.privateMode&&t.url==creation.url)
                val member=TabMembership(t.key,creation.group,creation.pin,true)
                val book=if(creation.privateMode)privateBook else normal
                require(book.members.size<512&&book.group(creation.group)!=null)
                // Persist the exact native identity before dispatch; startup reconciliation adopts only a real matching tab.
                if(creation.privateMode)privateBook=book.copy(members=book.members+member) else save(book.copy(members=book.members+member))
                creation.key=t.key;bypass.arm(t.key,s,creation.url,SystemClock.elapsedRealtime())
            }
        }
        if(!surfaces.relevant(action))return true
        val v=surfaces.view(s)
        val closing=surfaces.closingIds(action,v) ?: return true
        if(v.tabs.any{it.regular&&!it.privateTab&&it.key.id in closing&&normal.protected(it.key)}){main.post{toast("Protected tab: unpin it in Workspaces before closing.")};return false}
        return true
    }
    fun managedCreation()=creating.get()!=null
    fun needsObservation(action:Any)=surfaces.relevant(action)||surfaces.historyPurge(action)
    fun beforeView(s:Any,action:Any):WorkspaceSurfaces.View?=if(activeStore(s)&&surfaces.relevant(action))surfaces.view(s)else null
    fun after(s:Any,action:Any,previous:WorkspaceSurfaces.View?){
        if(!activeStore(s))return
        val clear=surfaces.privacyPurge(action)||surfaces.historyPurge(action)
        if(previous!=null&&previous.restored){
            val current=surfaces.view(s);val existing=current.tabs.map{it.key}.toSet()
            val closing=surfaces.closingIds(action,previous)
            val closed=if(clear||closing==null)emptyList()else previous.tabs.filter{t->t.key.id in closing&&t.regular&&!t.privateTab&&t.key !in existing&&PublicTransfer.web(t.url)!=null}.map{t->ClosedWorkspaceTab(t.url,normal.member(t.key)?.group ?: normal.groupFor(t),System.currentTimeMillis())}
            if(clear||closed.isNotEmpty())main.post{try{if(activeStore(s)){val next=if(clear)emptyList()else(closed.filter{normal.group(it.group)!=null}+normal.closed).take(32);save(normal.copy(closed=next));refresh()}}catch(_:Exception){event("WORKSPACE_HISTORY_REFUSED")}}
        }else if(clear)main.post{try{if(activeStore(s))save(normal.copy(closed=emptyList()))}catch(_:Exception){event("WORKSPACE_HISTORY_REFUSED")}}
        if(needsObservation(action))scheduleRefresh()
    }
    fun consumeBypass(receiver:Any?,args:List<Any?>):Boolean {
        if(!ready||config()==null||receiver==null)return false
        val engine=args.getOrNull(0) ?: return false;val url=args.getOrNull(1) as? String ?: return false
        val s=surfaces.links.store(receiver) ?: return false;if(!activeStore(s))return false
        val key=surfaces.keyForEngine(s,engine) ?: return false
        return bypass.consume(key,s,url,SystemClock.elapsedRealtime())
    }
    fun available(s:Any)=activeStore(s)&&surfaces.isRestored(s)
    fun hasGroup(s:Any,name:String)=available(s)&&normal.group(name)!=null
    enum class OpenResult { OPENED, REFUSED, UNCERTAIN }
    fun route(s:Any,name:String,url:String):OpenResult {
        val a=activity.get() ?: return OpenResult.REFUSED
        val mode=surfaces.access(a) ?: return OpenResult.REFUSED
        if(mode.privateMode||!available(s)||PublicTransfer.target(url)==null)return OpenResult.REFUSED
        val g=normal.group(name) ?: return OpenResult.REFUSED
        return open(s,url,g.id,false,false,true)
    }
    private fun open(s:Any,url:String,group:String,pin:Boolean,privateMode:Boolean,select:Boolean):OpenResult {
        if(!activeStore(s)||Looper.myLooper()!=Looper.getMainLooper()||PublicTransfer.web(url)==null||creating.get()!=null)return OpenResult.REFUSED
        val book=if(privateMode)privateBook else normal
        if(book.group(group)==null||book.members.size>=512)return OpenResult.REFUSED
        val token=Creation(s,url,group,pin,privateMode);creating.set(token)
        return try{
            val id=surfaces.open(s,url,privateMode,select)
            val key=token.key
            if(key==null||key.id!=id||surfaces.view(s).tabs.none{it.key==key&&it.privateTab==privateMode})OpenResult.UNCERTAIN else OpenResult.OPENED
        }catch(_:Exception){OpenResult.UNCERTAIN}catch(_:LinkageError){OpenResult.UNCERTAIN}finally{creating.remove();scheduleRefresh()}
    }
    private fun pulse(){
        bypass.expire(SystemClock.elapsedRealtime())
        val a=activity.get() ?: return;val mode=surfaces.access(a)
        val v=refresh()
        if(mode==null||mode.privateMode&&mode.locked){privateBook=WorkspaceBook.privateSession();removeUi();return}
        val admitted=access()
        if(admitted==null||v?.restored!=true&&!(storageError&&!admitted.privateMode)){removeUi()}else{
            if(panel?.privateMode!=null&&panel?.privateMode!=admitted.privateMode)removeUi()
            if(button==null){val decor=a.window.decorView as? FrameLayout ?: return
                button=Button(a).apply{text="Workspaces";contentDescription="Open IceravenX workspaces";setAllCaps(false);setOnClickListener{try{if(storageError)showStorageRecovery() else showPanel()}catch(_:Exception){toast("Workspace unavailable.")}}}
                val p=FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM or Gravity.START)
                p.marginStart=dp(a,16);p.bottomMargin=dp(a,84);decor.addView(button,p)
            }
        }
        if(!mode.privateMode&&v!=null&&v.restored&&SystemClock.elapsedRealtime()-lastExpire>=60000&&!hasPrompt()&&!otherPrompt()){
            lastExpire=SystemClock.elapsedRealtime();val s=store ?: return
            synchronized(s){val fresh=surfaces.view(s);val keys=fresh.tabs.filter{normal.expired(it,System.currentTimeMillis())}.take(8).map{it.key};if(keys.isNotEmpty())surfaces.close(s,keys)}
        }
    }
    private fun dp(a:Activity,n:Int)=(n*a.resources.displayMetrics.density).toInt()
    private fun toast(message:String){application?.let{Toast.makeText(it,message,Toast.LENGTH_SHORT).show()}}
    private fun removeUi(){dialogs.toList().forEach{it.dismiss()};dialogs.clear();promptCount=0;panel=null;button?.let{(it.parent as? ViewGroup)?.removeView(it)};button=null}
    private fun showStorageRecovery(){
        val a=activity.get() ?: return; if(access()?.privateMode!=false||!storageError||otherPrompt()||hasPrompt())return
        val d=AlertDialog.Builder(a).setTitle("Workspace storage unavailable").setMessage("The saved workspace data could not be read. Reset only workspace metadata and snapshots? Live native tabs will not be closed. The unreadable metadata will be replaced only if the write succeeds.").setNegativeButton("Cancel",null).setPositiveButton("Reset"){_,_->try{
            require(access()?.privateMode==false&&storageError&&config()!=null);val f=file ?: error("storage");val raw=WorkspaceCodec.encode(WorkspaceBook()).toByteArray(Charsets.UTF_8)
            disk{val output=f.startWrite();try{output.write(raw);f.finishWrite(output)}catch(e:Throwable){f.failWrite(output);throw e}}
            normal=WorkspaceBook();storageError=false;ready=true;refresh();toast("Workspace metadata reset.")
        }catch(_:Exception){toast("Reset refused; inspect saved metadata before retry.")}}.create();showDialog(d)
    }
    private fun showPanel(){val a=activity.get() ?: return;val m=access() ?: return;if(otherPrompt()||hasPrompt())return;val p=WorkspacePanel(a,this,m.privateMode);panel=p;p.show()}
    fun state(privateMode:Boolean):Pair<WorkspaceBook,List<WorkspaceTab>> {
        require(config()!=null&&access()?.privateMode==privateMode)
        val v=refresh() ?: error("workspace unavailable");require(v.restored)
        return (if(privateMode)privateBook else normal) to v.tabs.filter{it.regular&&it.privateTab==privateMode}
    }
    fun edit(privateMode:Boolean,operation:(WorkspaceBook,List<WorkspaceTab>)->WorkspaceBook){
        val s=store ?: error("store missing");synchronized(s){val (book,tabs)=state(privateMode);val next=operation(book,tabs);require(next.privateBook==privateMode);if(privateMode)privateBook=next else save(next)}
    }
    fun act(privateMode:Boolean,keys:Set<TabKey>,operation:String):String {
        val s=store ?: error("store missing");require(keys.isNotEmpty()&&keys.size<=64)
        synchronized(s){val (book,tabs)=state(privateMode);val picked=tabs.filter{it.key in keys};require(picked.size==keys.size)
            return when(operation){
                "select"->{require(picked.size==1);surfaces.select(s,picked.single().key);if(surfaces.view(s).selected==picked.single().key.id){val a=activity.get() ?: error("activity");require(access()?.privateMode==privateMode);surfaces.showBrowser(a);removeUi();"Tab selected"}else "Native selection not confirmed"}
                "close"->{val admitted=picked.filter{book.canClose(it)};surfaces.close(s,admitted.map{it.key});val left=surfaces.view(s).tabs.map{it.key}.toSet();"Closed ${admitted.count{it.key !in left}}; ${picked.size-admitted.size} protected or busy"}
                "suspend"->{val admitted=picked.filter{book.suspendable(it)};admitted.forEach{t->val latest=surfaces.view(s).tabs.singleOrNull{it.key==t.key};if(latest!=null&&book.suspendable(latest))surfaces.suspend(s,t.key)};val after=surfaces.view(s);"Suspended ${after.tabs.count{t->t.key in admitted.map{it.key}&&t.suspended}}; ${admitted.size} eligible requests"}
                else->error("action")
            }
        }
    }
    /** Pressure requests share the real workspace book, not an inferred pin roster. Main thread only. */
    fun pressureStatus(a:Activity,settings:PerformanceSettings,request:Boolean,now:Long):PressureResult {
        if(Looper.myLooper()!=Looper.getMainLooper()||!ready||config()==null||hasPrompt()||otherPrompt())return PressureResult(-1,false,false)
        val access=surfaces.access(a)?:return PressureResult(-1,false,false)
        if(access.privateMode||access.locked||access.tray)return PressureResult(-1,false,false)
        val s=store?:return PressureResult(-1,false,false)
        synchronized(s){
            if(!activeStore(s))return PressureResult(-1,false,false)
            val view=surfaces.view(s);if(!view.restored)return PressureResult(-1,false,false)
            // Unknown membership is not evidence that a tab is unprotected.
            val tabs=view.tabs.filter{!it.privateTab&&it.regular&&normal.member(it.key)!=null}
            val eligible=tabs.filter{normal.suspendable(it)&&it.lastAccess in 1..now&&now-it.lastAccess>=settings.inactiveMinutes*60000L}
            if(!request)return PressureResult(eligible.size,false,false)
            val next=PressurePolicy.candidate(normal,eligible,now,settings.inactiveMinutes)?:return PressureResult(0,false,false)
            val current=surfaces.access(a)?:return PressureResult(-1,false,false)
            if(current.privateMode||current.locked||current.tray||config()==null||hasPrompt()||otherPrompt())return PressureResult(-1,false,false)
            val latest=surfaces.view(s).tabs.singleOrNull{it.key==next.key}?:return PressureResult(eligible.size,false,false)
            if(normal.member(latest.key)==null||PressurePolicy.candidate(normal,listOf(latest),now,settings.inactiveMinutes)==null)return PressureResult(eligible.size,false,false)
            surfaces.suspend(s,latest.key)
            return PressureResult(eligible.size,true,surfaces.view(s).tabs.singleOrNull{it.key==latest.key}?.suspended==true)
        }
    }
    fun restore(snapshot:WorkspaceSnapshot):String {
        val s=store ?: error("store missing");val (book,tabs)=state(false);require(snapshot in book.snapshots)
        val existing=tabs.filter{book.member(it.key)?.group==snapshot.group}.groupBy{it.url}.mapValues{it.value.toMutableList()}
        var opened=0;var skipped=0;var uncertain=false
        for(t in snapshot.tabs){if(access()?.privateMode!=false)break;val matching=existing[t.url];if(!matching.isNullOrEmpty()){val tab=matching.removeAt(0);if(t.pinned&&!book.protected(tab.key))edit(false){b,_->b.pin(setOf(tab.key),true)};skipped++;continue}
            when(open(s,t.url,snapshot.group,t.pinned,false,false)){OpenResult.OPENED->opened++;OpenResult.REFUSED->break;OpenResult.UNCERTAIN->{uncertain=true;break}}}
        return "Opened $opened, skipped $skipped; ${snapshot.tabs.size-opened-skipped} not confirmed${if(uncertain)" (inspect native tabs before retry)" else ""}"
    }
    fun reopen(closed:ClosedWorkspaceTab):String {
        val s=store ?: error("store missing");val (book,_)=state(false);require(closed in book.closed)
        return when(open(s,closed.url,closed.group,false,false,true)){OpenResult.OPENED->{edit(false){b,_->b.copy(closed=b.closed.filterNot{it==closed})};"Reopened"};OpenResult.REFUSED->"Refused";OpenResult.UNCERTAIN->"Native effect uncertain; inspect tabs before retry"}
    }
    fun showDialog(d:AlertDialog){dialogs.add(d);promptCount=dialogs.size;d.setOnDismissListener{dialogs.remove(d);promptCount=dialogs.size;if(panel?.dialog===d)panel=null};d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)}
    fun clipboard(a:Activity):ClipboardManager=a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    fun export(a:Activity):String {val (book,_)=state(false);val raw=WorkspaceCodec.encode(book,true);require(raw.length<=200000);clipboard(a).setPrimaryClip(ClipData.newPlainText("IceravenX workspace export",raw));return "Copied regular groups and saved URL snapshots. Review before sharing."}
    fun importLayout(a:Activity):String {state(false);val clip=clipboard(a).primaryClip ?: error("clipboard empty");require(clip.itemCount==1);val raw=clip.getItemAt(0).text?.toString() ?: error("text required");require(raw.length<=200000);edit(false){b,_->WorkspaceCodec.importLayout(b,raw)};return "Imported regular groups and snapshots. No tab opened."}
}
