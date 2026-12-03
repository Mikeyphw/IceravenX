package io.github.mikeyphw.iceravenx.settings

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import io.github.mikeyphw.iceravenx.foundation.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Private, durable queue. The part and final file are owned by this application, never arbitrary paths. */
object TransferQueue {
    private const val STORE="download-queue-v1"
    private const val JOB=73101
    private const val LIMIT=128
    private var worker=false
    private var activeId:String?=null
    private fun prefs(ctx:Context)=ctx.getSharedPreferences(STORE,Context.MODE_PRIVATE)
    private fun encode(r:TransferRecord)=JSONObject().apply {
        put("v",1);put("id",r.spec.id);put("url",r.spec.url);put("name",r.spec.filename);put("dir",r.spec.directory)
        put("mime",r.spec.mime ?: JSONObject.NULL);put("max",r.spec.maxBytes);put("wifi",r.spec.wifiOnly);put("earliest",r.spec.earliest)
        put("phase",r.phase.name);put("received",r.received);put("total",r.total ?: JSONObject.NULL);put("etag",r.etag ?: JSONObject.NULL)
        put("reason",r.reason);put("attempts",r.attempts);put("hash",r.commitHash ?: JSONObject.NULL)
    }.toString()
    private fun decode(raw:String):TransferRecord {
        require(raw.length<=14000)
        val j=JSONObject(raw);require(j.getInt("v")==1)
        fun optional(k:String)=if(j.isNull(k))null else j.getString(k)
        val spec=TransferSpec(j.getString("id"),j.getString("url"),j.getString("name"),j.getString("dir"),optional("mime"),j.getLong("max"),j.getBoolean("wifi"),j.getLong("earliest"))
        return TransferRecord(spec,TransferPhase.valueOf(j.getString("phase")),j.getLong("received"),if(j.isNull("total"))null else j.getLong("total"),optional("etag"),j.getString("reason"),j.getInt("attempts"),optional("hash"))
    }
    @Synchronized fun list(ctx:Context):List<TransferRecord> = prefs(ctx).all.map { (id,raw)->
        require(raw is String);decode(raw).also { require(it.spec.id==id) }
    }.also { require(it.size<=LIMIT) }.sortedWith(compareBy<TransferRecord>{it.spec.earliest}.thenBy {it.spec.id})
    private fun get(ctx:Context,id:String)=prefs(ctx).getString(id,null)?.let(::decode)
    private fun save(ctx:Context,r:TransferRecord){check(prefs(ctx).edit().putString(r.spec.id,encode(r)).commit()){"QUEUE_WRITE"}}
    private fun root(ctx:Context,s:TransferSpec):File {
        val base=File(ctx.filesDir,"transfers").absoluteFile
        require(base.canonicalFile==base)
        val dir=File(base,s.directory+"/"+s.id).absoluteFile
        require(dir.path.startsWith(base.path+File.separator) && dir.canonicalFile==dir)
        if(!dir.isDirectory)check(dir.mkdirs()){"DIRECTORY_CREATE"}
        require(dir.canonicalFile==dir && !java.nio.file.Files.isSymbolicLink(dir.toPath()))
        return dir
    }
    private fun part(ctx:Context,s:TransferSpec)=File(root(ctx,s),".partial")
    private fun final(ctx:Context,s:TransferSpec)=File(root(ctx,s),s.filename)
    private fun cleanup(ctx:Context,s:TransferSpec){val p=part(ctx,s);if(p.exists()&&!p.delete())throw IllegalStateException("PART_DELETE")}
    @Synchronized fun completedFile(ctx:Context,id:String):File? {
        val r=get(ctx,id)?.takeIf { it.phase==TransferPhase.COMPLETE } ?: return null
        return final(ctx,r.spec).takeIf { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) && it.length()==r.received && r.commitHash!=null && sha256(it)==r.commitHash }
    }
    enum class Admission { ACCEPTED, DUPLICATE, REFUSED, UNCERTAIN }
    /** All-or-nothing batch; a repeated request ID never creates another transfer. */
    @Synchronized fun enqueue(ctx:Context,specs:List<TransferSpec>):Admission {
        if(specs.isEmpty()||specs.size>32||specs.map{it.id}.distinct().size!=specs.size||specs.map{it.duplicateKey}.distinct().size!=specs.size)return Admission.REFUSED
        val rows=list(ctx)
        if(specs.size==1 && rows.any { it.spec.id==specs[0].id && it.spec.copy(earliest=specs[0].earliest)==specs[0] && it.phase!=TransferPhase.CANCELLED }) return Admission.ACCEPTED
        if(specs.any { s->rows.any { it.spec.id==s.id || it.phase!=TransferPhase.CANCELLED && it.spec.duplicateKey==s.duplicateKey } })return Admission.DUPLICATE
        if(rows.size+specs.size>LIMIT)return Admission.REFUSED
        val edit=prefs(ctx).edit();specs.forEach {edit.putString(it.id,encode(TransferRecord(it)))}
        if(!edit.commit())return Admission.UNCERTAIN
        // Durable queue is authoritative even if the OS refuses scheduling; owner can retry scheduling.
        try { kick(ctx) } catch (_:Exception) { }
        return Admission.ACCEPTED
    }
    private fun wifi(ctx:Context):Boolean {
        val cm=ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val n=cm.activeNetwork ?: return false
        return cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true
    }
    @Synchronized fun kick(ctx:Context):Boolean {
        if(worker)return true
        val pending=list(ctx).filter{it.phase==TransferPhase.QUEUED || it.phase==TransferPhase.RUNNING}
        val scheduler=ctx.getSystemService(JobScheduler::class.java) ?: return false
        if(pending.isEmpty()){scheduler.cancel(JOB);return true}
        val now=System.currentTimeMillis()
        val hasWifi=wifi(ctx)
        val eligible=pending.filter{!it.spec.wifiOnly||hasWifi}
        val candidates=eligible.ifEmpty{pending}
        val delay=candidates.minOf { (it.spec.earliest-now).coerceAtLeast(0) }
        val wifiRequired=candidates.all { it.spec.wifiOnly }
        // Wi-Fi-only uses unmetered OS admission plus actual transport validation in the worker.
        val wait=if(wifiRequired && !wifi(ctx))maxOf(delay,30000L) else delay
        val info=JobInfo.Builder(JOB,ComponentName(ctx,TransferJob::class.java))
            .setRequiredNetworkType(if(wifiRequired)JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true).setMinimumLatency(wait).build()
        return scheduler.schedule(info)==JobScheduler.RESULT_SUCCESS
    }
    @Synchronized internal fun controlReviewed(ctx:Context,reviewed:TransferRecord,action:RoutingPresentation.QueueAction):Boolean {
        val current=get(ctx,reviewed.spec.id) ?: return false
        if(!RoutingPresentation.sameTransfer(reviewed,current)||action !in RoutingPresentation.actions(current))return false
        return control(ctx,reviewed.spec.id,action.verb)
    }
    @Synchronized fun control(ctx:Context,id:String,action:String):Boolean {
        val r=get(ctx,id) ?: return false
        val next=when(action){
            "pause"->if(r.phase in setOf(TransferPhase.QUEUED,TransferPhase.RUNNING)) TransferPhase.PAUSED else return false
            "restart"->{if(r.phase!=TransferPhase.FAILED||activeId==id||r.attempts>=100)return false;cleanup(ctx,r.spec);save(ctx,r.copy(received=0,total=null,etag=null,commitHash=null).transition(TransferPhase.QUEUED));kick(ctx);return true}
            "resume"->if(r.phase in setOf(TransferPhase.PAUSED,TransferPhase.FAILED)&&r.attempts<100)TransferPhase.QUEUED else return false
            "cancel"->if(r.phase in setOf(TransferPhase.QUEUED,TransferPhase.RUNNING,TransferPhase.PAUSED,TransferPhase.FAILED))TransferPhase.CANCELLED else return false
            "forget"->{if(r.phase!=TransferPhase.CANCELLED||activeId==id)return false;cleanup(ctx,r.spec);return prefs(ctx).edit().remove(id).commit()}
            "delete-complete"->{if(r.phase!=TransferPhase.COMPLETE||activeId==id)return false;val f=final(ctx,r.spec);if(f.exists()&&!f.delete())return false;return prefs(ctx).edit().remove(id).commit()}
            else->return false
        }
        // Do not resume while the previous owner is still closing its connection/file.
        if(next==TransferPhase.QUEUED&&activeId==id)return false
        save(ctx,r.transition(next))
        if(next==TransferPhase.CANCELLED&&activeId!=id)cleanup(ctx,r.spec)
        kick(ctx);return true
    }
    @Synchronized private fun reconcile(ctx:Context) {
        for(r in list(ctx)){
            val s=r.spec
            if(r.phase==TransferPhase.RUNNING){
                val f=final(ctx,s);val p=part(ctx,s)
                if(r.commitHash!=null&&f.isFile&&!p.exists()&&f.length()==r.received&&sha256(f)==r.commitHash)save(ctx,r.transition(TransferPhase.COMPLETE))
                else if(f.exists())save(ctx,r.transition(TransferPhase.FAILED).copy(reason="PUBLICATION_UNCERTAIN"))
                else save(ctx,r.transition(TransferPhase.QUEUED))
            }else if(r.phase==TransferPhase.CANCELLED)cleanup(ctx,s)
        }
    }
    @Synchronized private fun claim(ctx:Context):TransferRecord? {
        val now=System.currentTimeMillis();val isWifi=wifi(ctx)
        val row=list(ctx).firstOrNull{it.phase==TransferPhase.QUEUED&&it.spec.earliest<=now&&(!it.spec.wifiOnly||isWifi)} ?: return null
        if(row.attempts>=100){save(ctx,row.copy(phase=TransferPhase.FAILED,reason="ATTEMPT_LIMIT"));return null}
        val next=row.transition(TransferPhase.RUNNING);save(ctx,next);activeId=next.spec.id;return next
    }
    @Synchronized private fun current(ctx:Context,id:String)=get(ctx,id)?.phase==TransferPhase.RUNNING && activeId==id
    @Synchronized private fun checkpoint(ctx:Context,id:String,p:TransferProgress){
        val r=get(ctx,id) ?: throw TransferInterrupted()
        if(r.phase!=TransferPhase.RUNNING||activeId!=id)throw TransferInterrupted()
        save(ctx,r.copy(received=p.received,total=p.total,etag=p.etag,commitHash=null))
    }
    @Synchronized private fun publish(ctx:Context,r:TransferRecord,p:TransferProgress,hash:String){
        val current=get(ctx,r.spec.id) ?: throw TransferInterrupted()
        if(current.phase!=TransferPhase.RUNNING||activeId!=r.spec.id)throw TransferInterrupted()
        val committed=current.copy(received=p.received,total=p.total,etag=p.etag,commitHash=hash)
        save(ctx,committed)
        val src=part(ctx,r.spec);val dest=final(ctx,r.spec)
        if(dest.exists()||!src.renameTo(dest))throw TransferRefused("PUBLICATION_FAILED")
        save(ctx,committed.transition(TransferPhase.COMPLETE))
    }
    @Synchronized private fun settle(ctx:Context,r:TransferRecord,reason:String,interrupted:Boolean){
        val current=get(ctx,r.spec.id) ?: return
        if(current.phase==TransferPhase.CANCELLED){cleanup(ctx,r.spec);return}
        if(current.phase!=TransferPhase.RUNNING)return
        if(current.commitHash!=null){val f=final(ctx,r.spec);if(f.isFile&&!part(ctx,r.spec).exists()&&f.length()==current.received&&sha256(f)==current.commitHash){save(ctx,current.transition(TransferPhase.COMPLETE));return}}
        save(ctx,current.transition(if(interrupted)TransferPhase.QUEUED else TransferPhase.FAILED).copy(reason=reason))
    }
    fun run(ctx:Context,valid:()->Boolean){
        synchronized(this){if(worker)return;worker=true;try{reconcile(ctx)}catch(e:Exception){worker=false;throw e}}
        try{
            while(valid()){
                val r=claim(ctx) ?: break
                try{
                    val file=part(ctx,r.spec)
                    val cm=ctx.getSystemService(ConnectivityManager::class.java) ?: throw TransferInterrupted()
                    val network=cm.activeNetwork ?: throw TransferInterrupted()
                    fun networkValid()=cm.getNetworkCapabilities(network)?.let { !r.spec.wifiOnly||it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }==true
                    val result=TransferEngine.execute(r.spec,file,r,{valid()&&current(ctx,r.spec.id)&&networkValid()},{checkpoint(ctx,r.spec.id,it)}) { raw ->
                        if(java.net.CookieHandler.getDefault()!=null)throw TransferRefused("AMBIENT_AUTH")
                        network.openConnection(java.net.URI(raw).toURL(),java.net.Proxy.NO_PROXY) as javax.net.ssl.HttpsURLConnection
                    }
                    val hash=sha256(file)
                    if(!valid()||!current(ctx,r.spec.id))throw TransferInterrupted()
                    publish(ctx,r,result,hash)
                }catch(e:TransferInterrupted){settle(ctx,r,"INTERRUPTED",true);break}
                 catch(e:TransferRefused){settle(ctx,r,e.reasonCode,false)}
                 catch(_:Exception){settle(ctx,r,"IO_FAILURE",false)}
                finally{synchronized(this){activeId=null}}
            }
        }finally{synchronized(this){worker=false;activeId=null}}
    }
}

class TransferJob:JobService(){
    private val main=Handler(Looper.getMainLooper())
    private val executor=Executors.newSingleThreadExecutor()
    private var token:AtomicBoolean?=null
    override fun onStartJob(params:JobParameters):Boolean{
        val own=AtomicBoolean(true);token?.set(false);token=own
        executor.execute {
            try {TransferQueue.run(applicationContext){own.get()}}catch(_:Exception) {android.util.Log.w("IceravenX","QUEUE_RECOVERY_REQUIRED")}
            main.post { if(token===own){token=null;if(own.get())jobFinished(params,false);try{TransferQueue.kick(applicationContext)}catch(_:Exception){}} }
        };return true
    }
    override fun onStopJob(params:JobParameters):Boolean{token?.set(false);return true}
    override fun onDestroy(){token?.set(false);executor.shutdown();super.onDestroy()}
}
