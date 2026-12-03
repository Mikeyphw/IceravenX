package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AtomicFile
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import io.github.mikeyphw.iceravenx.foundation.*
import java.io.File
import java.lang.ref.WeakReference

/** Only a resumed, unlocked normal add-ons screen can initiate an operation. */
internal class ExtensionRuntime(private val surfaces:ExtensionSurfaces,private val active:()->Boolean,private val event:(String)->Unit,private val verified:()->Unit,private val fault:()->Unit) {
    private val main=Handler(Looper.getMainLooper())
    private var fragment=WeakReference<Any>(null)
    private var menu:Menu?=null;private var item:MenuItem?=null
    private var panel:ExtensionPanel?=null;private var child:AlertDialog?=null;private var generation=0L
    private val gate=ExtensionOperationGate();private var reading=false;private var readSequence=0L;private var readUncertain=false
    private var snapshot:List<ExtensionInfo> = emptyList();private var inventoryAvailable=false
    private val updates=ExtensionUpdateTracker()
    private var book=ExtensionBook();private var file:AtomicFile?=null;private var loaded=false;private var storageHealthy=true
    private var status="Refresh installed extensions."
    private var refreshTimeout:Runnable?=null
    @Volatile private var admitted=false
    private val monitor=object:Runnable{override fun run(){
        val f=fragment.get() ?: return
        guarded({leave(f)}){
            val a=activity() ?: run{leave(f);return@guarded}
            if(surfaces.ready(a)){attachMenu(a)}else{removeMenu();closePanel()}
            main.postDelayed(this,1200)
        }
    }}
    private fun guarded(failed:()->Unit,block:()->Unit){try{block()}catch(_:Exception){failed()}catch(_:LinkageError){failed()}}
    fun admit(){admitted=true}
    private fun activity():Activity?=if(admitted&&active())fragment.get()?.let(surfaces::activity) else null
    private fun same(a:Activity)=activity()===a
    fun resume(f:Any){if(!surfaces.isFragment(f))return;main.post{guarded({event("EXTENSIONS_RESUME_REFUSED");fault();leave(f)}){if(!admitted||!active()||surfaces.activity(f)==null)return@guarded;fragment.get()?.let{if(it!==f)leave(it)};fragment=WeakReference(f);main.removeCallbacks(monitor);monitor.run()}}}
    fun leave(f:Any){if(!surfaces.isFragment(f)||fragment.get()!==f)return;main.removeCallbacks(monitor);removeMenu();closePanel();fragment.clear();snapshot=emptyList();inventoryAvailable=false}
    fun disable(){admitted=false;main.post{fragment.get()?.let(::leave);main.removeCallbacks(monitor);removeMenu();closePanel();updates.clear()}}
    private fun removeMenu(){val old=item;item=null;val owner=menu;menu=null;if(old!=null&&owner!=null&&owner.findItem(old.itemId)===old)owner.removeItem(old.itemId)}
    private fun attachMenu(a:Activity){
        val m=surfaces.menu(a);if(menu===m&&item?.let{m.findItem(it.itemId)===it}==true)return
        removeMenu();var id=View.generateViewId();while(m.findItem(id)!=null)id=View.generateViewId()
        val created=m.add(Menu.NONE,id,Menu.NONE,"IceravenX extension dashboard");created.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        created.setOnMenuItemClickListener{guarded({toast(a,"Extension dashboard unavailable")}){if(same(a)&&surfaces.ready(a))open(a)};true}
        item=created;menu=m
    }
    private fun toast(a:Activity,text:String){Toast.makeText(a,text,Toast.LENGTH_LONG).show()}
    private fun open(a:Activity){closePanel();loadBook(a);panel=ExtensionPanel(a,this).also{it.show()};refresh()}
    private fun invalidateView(){generation++;inventoryAvailable=false}
    private fun closePanel(){val old=panel;panel=null;if(old!=null)invalidateView();val d=child;child=null;d?.dismiss();old?.dismiss()}
    fun closed(p:ExtensionPanel){if(panel===p){panel=null;invalidateView();val d=child;child=null;d?.dismiss()}}
    fun showChild(d:AlertDialog){require(activity()!=null&&panel!=null);child?.dismiss();child=d;d.setOnDismissListener{if(child===d)child=null};d.show()}
    fun book()=book
    fun entries()=snapshot
    fun isUpdated(id:String)=updates.changed(id)
    fun iconFor(e:ExtensionInfo):android.graphics.Bitmap? {
        if(panel==null||!inventoryAvailable||activity()==null||snapshot.singleOrNull{it.key==e.key}!=e)return null
        val owner=fragment.get() ?: return null
        return try{surfaces.stockIcon(owner,e)}catch(_:Exception){null}catch(_:LinkageError){null}
    }
    fun canChange(e:ExtensionInfo,desired:Boolean)=writable()&&e.canChange(desired,surfaces.userFlag)
    fun available()=inventoryAvailable
    fun healthy()=storageHealthy
    fun writable()=panel!=null&&inventoryAvailable&&!reading&&!readUncertain&&gate.state==ExtensionOperationGate.State.READY
    private fun requireWritable(){require(writable()&&activity()?.let(surfaces::ready)==true)}
    fun summary()=when{gate.state==ExtensionOperationGate.State.UNCERTAIN->"Native outcome uncertain. No more managed changes until browser restart; inspect the stock add-ons manager.";readUncertain->"Inventory timed out. Restart the browser before further managed requests.";reading->"Reading live Gecko inventory…";gate.state==ExtensionOperationGate.State.RUNNING->status;else->status}
    private fun render(){guarded({closePanel();event("EXTENSIONS_DASHBOARD_REFUSED");fault()}){panel?.rebuild()}}
    private fun loadBook(a:Activity){
        if(loaded)return;loaded=true
        guarded({storageHealthy=false;event("EXTENSIONS_STORAGE_REFUSED")}){
            val path=File(a.noBackupFilesDir,"iceravenx-extensions-v1")
            for(p in listOf(path,File(path.path+".bak"),File(path.path+".new")))require(!java.nio.file.Files.isSymbolicLink(p.toPath()))
            val disk=AtomicFile(path);file=disk
            if(path.exists()||File(path.path+".bak").exists())book=disk.openRead().use{input->
                val bytes=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=input.read(buf);if(n<0)break;bytes.write(buf,0,n);require(bytes.size()<=ExtensionBookCodec.MAX)};ExtensionBookCodec.decode(bytes.toString("UTF-8"))
            }
        }
    }
    private fun save(next:ExtensionBook){
        requireWritable();require(storageHealthy);val raw=ExtensionBookCodec.encode(next).toByteArray(Charsets.UTF_8);val disk=file ?: error("storage");require(listOf(disk.baseFile,File(disk.baseFile.path+".new"),File(disk.baseFile.path+".bak")).none{java.nio.file.Files.isSymbolicLink(it.toPath())})
        val output=disk.startWrite();try{output.write(raw);disk.finishWrite(output)}catch(e:Exception){disk.failWrite(output);throw e};book=next;render()
    }
    fun favorite(id:String){requireWritable();require(snapshot.any{it.manageable&&it.key.id==id});save(book.favorite(id))}
    fun saveProfile(name:String,choices:List<ExtensionChoice>){requireWritable();ExtensionPlan.prepare(choices,snapshot,surfaces.userFlag);save(book.save(ExtensionProfile(name,choices.sortedBy{it.key.id})))}
    fun deleteProfile(name:String){requireWritable();save(book.remove(name))}
    private fun clipboard(a:Activity)=a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    fun exportProfiles(){val a=activity() ?: error("screen");require(storageHealthy);clipboard(a).setPrimaryClip(ClipData.newPlainText("IceravenX extension profiles",ExtensionBookCodec.encode(book)));toast(a,"Profiles and favorites copied; no browsing data included.")}
    fun importProfiles(){val a=activity() ?: error("screen");requireWritable();val clip=clipboard(a).primaryClip ?: error("clipboard");require(clip.itemCount==1);val imported=ExtensionBookCodec.decode(clip.getItemAt(0).text?.toString() ?: error("text required"));save(imported);toast(a,"Profiles imported. No extensions changed.")}
    fun exportInventory(){val a=activity() ?: error("screen");requireWritable();val text=buildString{append("IceravenX installed extensions\n");for(e in snapshot.sortedBy{it.key.id})append("${e.key.id}\t${e.key.version}\t${if(e.enabled)"enabled" else "disabled"}\t${if(e.privateAllowed)"private allowed" else "private denied"}\n")};require(text.length<=ExtensionBookCodec.MAX);clipboard(a).setPrimaryClip(ClipData.newPlainText("IceravenX extension inventory",text));toast(a,"Inventory copied. Review before sharing.")}
    private fun adopt(live:List<ExtensionSurfaces.Live>){snapshot=live.map{it.info};updates.observe(snapshot);inventoryAvailable=true}
    fun refresh(){
        val a=activity() ?: return;if(panel==null||reading||readUncertain||gate.state!=ExtensionOperationGate.State.READY)return
        require(surfaces.ready(a));reading=true;inventoryAvailable=false;val token=++readSequence;val epoch=generation;render()
        fun failure(timeout:Boolean){if(token!=readSequence||!reading)return;refreshTimeout?.let(main::removeCallbacks);refreshTimeout=null;reading=false;readUncertain=timeout;status="Inventory unavailable. No managed changes made.";event("EXTENSIONS_INVENTORY_UNAVAILABLE");if(timeout)fault();render()}
        refreshTimeout=Runnable{failure(true)}.also{main.postDelayed(it,12000)}
        guarded({failure(false)}){surfaces.inventory(a,{live->if(token==readSequence&&reading)guarded({failure(false)}){
            val current=same(a)&&generation==epoch&&panel!=null
            if(current){adopt(live);status="${snapshot.size} installed extensions. Native inventory read.";event("EXTENSIONS_INVENTORY_OK");verified()}else inventoryAvailable=false
            refreshTimeout?.let(main::removeCallbacks);refreshTimeout=null;reading=false;render()
            if(!current&&panel!=null&&activity()?.let(surfaces::ready)==true)refresh()
        }},{failure(false)})}
    }
    fun preview(choices:List<ExtensionChoice>):ExtensionReview?{requireWritable();return ExtensionReview.prepare(choices,snapshot,surfaces.userFlag)}
    fun quickDisable()=ExtensionPlan.disable(snapshot)
    fun nativeDetails(e:ExtensionInfo){val f=fragment.get() ?: error("screen");requireWritable();if(!surfaces.openDetails(f,e))error("native details unavailable; reopen Add-ons");closePanel()}
    /** Re-list before every dispatch, verify both browser cache and Gecko result, never replay uncertainty. */
    fun apply(review:ExtensionReview){
        val a=activity() ?: error("screen");requireWritable();val confirmed=review.steps;require(preview(confirmed)==review)
        val owner=fragment.get() ?: error("fragment");val view=panel ?: error("dashboard");val epoch=generation
        fun owns()=generation==epoch&&fragment.get()===owner&&panel===view&&same(a)
        val token=gate.begin();var completed=0;var dispatched=false;val deadline=SystemClock.elapsedRealtime()+120_000
        var timeout:Runnable?=null
        fun finish(verified:Boolean,message:String){if(!gate.complete(token,verified))return;timeout?.let(main::removeCallbacks);timeout=null;status="$message · $completed/${confirmed.size} verified";event(if(verified)"EXTENSIONS_OPERATION_FINISHED" else "EXTENSIONS_OUTCOME_UNCERTAIN");if(!verified){inventoryAvailable=false;fault()}else if(completed==confirmed.size)this@ExtensionRuntime.verified();render()}
        fun fail(){finish(!dispatched,if(dispatched)"Native outcome uncertain" else "Stopped before next native change")}
        timeout=Runnable{if(gate.current(token))fail()}.also{main.postDelayed(it,120_000)}
        fun alive()=gate.current(token)&&SystemClock.elapsedRealtime()<deadline
        fun step(){
            if(!alive()){fail();return};if(completed==confirmed.size){finish(true,"Changes completed");return}
            if(!owns()){fail();return};if(!surfaces.ready(a)){fail();return}
            val desired=confirmed[completed];status="Applying ${completed+1}/${confirmed.size}…";render()
            guarded(::fail){surfaces.inventory(a,{live->
                if(!alive())return@inventory
                guarded(::fail){
                    if(!owns()||!surfaces.ready(a)){fail();return@guarded};adopt(live)
                    val item=live.single{it.info.key==desired.key}
                    require(review.before(desired,item.info,surfaces.userFlag)&&surfaces.mirrored(a,item.info)&&surfaces.stockMatches(owner,item.info));dispatched=true
                    surfaces.change(a,item,desired.enabled,{observed->
                        if(!alive())return@change
                        if(!review.after(desired,observed,surfaces.userFlag)){fail();return@change}
                        val end=SystemClock.elapsedRealtime()+8000
                        fun verify(){
                            if(!alive())return
                            guarded(::fail){
                                if(!owns()||!surfaces.ready(a)){fail();return@guarded}
                                if(!surfaces.mirrored(a,observed)){if(SystemClock.elapsedRealtime()>=end)fail() else main.postDelayed(::verify,150);return@guarded}
                                surfaces.inventory(a,{after->if(alive())guarded(::fail){require(owns());val actual=after.single{it.info.key==desired.key}.info;require(review.after(desired,actual,surfaces.userFlag)&&surfaces.mirrored(a,actual));adopt(after);completed++;dispatched=false;if(!surfaces.syncStock(owner,actual)){finish(false,"Native state verified but stock UI refresh uncertain; reopen Add-ons after restart");return@guarded};main.post{guarded(::fail){step()}}}},::fail)
                            }
                        };verify()
                    },::fail)
                }
            },::fail)}
        };guarded(::fail){step()}
    }
}
