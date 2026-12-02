package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Main-thread setting leases; only numeric, revision-bound observations leave the browser. */
internal class AdvancedRuntime(private val config:(Feature)->Config?,private val currentConfig:()->Config?,private val workspace:()->WorkspaceRuntime?,
    private val meter:DiagnosticMeter,private val event:(String)->Unit,private val publish:(AdvancedReport)->Unit,private val successful:(Feature)->Unit,private val failed:(Feature)->Unit) : Application.ActivityLifecycleCallbacks,ComponentCallbacks2 {
    private val main=Handler(Looper.getMainLooper())
    private val worker=ThreadPoolExecutor(0,1,10L,TimeUnit.SECONDS,ArrayBlockingQueue(1),{task->Thread(task,"iceravenx-performance").apply{isDaemon=true}},ThreadPoolExecutor.DiscardPolicy())
    private val sampling=AtomicBoolean(false)
    @Volatile private var app:Application?=null
    @Volatile private var surfaces:GeckoSurfaces?=null
    private var foreground=WeakReference<Activity>(null)
    private var globalLease:GeckoLease?=null
    private var sessionLease:GeckoLease?=null
    private var sessionRevision=-1L
    private var lastRevision=0L
    private var lastSample=0L
    private var lastPublication=-10000L
    private var lastPublishedRevision=-1L
    private var lastPressure=-1L
    private var lastTrim=-1
    private var pressureEvents=0L
    private var suspensionRequests=0L
    private var observedSuspensions=0L
    @Volatile private var memory=Memory()
    private data class Memory(val available:Long=-1,val total:Long=-1,val low:Boolean=false,val crashes:Int=-1)
    private val tick=Runnable{pulse()}
    @Synchronized fun attach(application:Application){
        if(app!=null)return
        app=application;application.registerActivityLifecycleCallbacks(this);application.registerComponentCallbacks(this);refresh()
    }
    fun installGecko(resolved:GeckoSurfaces){surfaces=resolved;refresh()}
    fun refresh(){main.removeCallbacks(tick);main.post(tick)}
    private fun selected():Activity?=foreground.get()?.takeIf{!it.isFinishing&&!it.isDestroyed}
    private fun reportUnavailable(scope:GeckoScope,requests:Map<GeckoKey,GeckoValue>)=GeckoKey.entries.filter{it.scope==scope}.associateWith{GeckoReading(null,requests[it],null,GeckoState.UNAVAILABLE)}
    private fun release(lease:GeckoLease?,rev:Long):Boolean {
        if(lease==null)return true
        lease.reconcile(emptyMap(),rev)
        if(lease.pendingRestoration()){event("GECKO_RESTORE_FAILED");return false};return true
    }
    private fun reconcile(c:Config?,a:Activity?,rev:Long):Map<GeckoKey,GeckoReading> {
        if(c==null){
            val rows=linkedMapOf<GeckoKey,GeckoReading>()
            fun restore(lease:GeckoLease?):Boolean {
                if(lease==null)return true
                rows.putAll(lease.reconcile(emptyMap(),rev))
                if(lease.pendingRestoration()){event("GECKO_RESTORE_FAILED");return false};return true
            }
            if(restore(globalLease))globalLease=null
            if(restore(sessionLease))sessionLease=null
            return rows.filterValues{it.state==GeckoState.RESTORE_FAILED||it.state==GeckoState.CONFLICT}
        }
        val requests=c.gecko.requested(System.currentTimeMillis());val adapter=surfaces?:return GeckoScope.entries.flatMap{reportUnavailable(it,requests).entries}.associate{it.toPair()}
        val global=adapter.global()
        var globalRows=reportUnavailable(GeckoScope.RUNTIME,requests)
        if(global!=null){
            if(globalLease?.belongs(global)!=true&&release(globalLease,rev))globalLease=GeckoLease(global)
            if(globalLease?.belongs(global)==true)globalRows=globalLease!!.reconcile(requests.filterKeys{it.scope==GeckoScope.RUNTIME},rev)
        }else if(release(globalLease,rev))globalLease=null
        var sessionRows=reportUnavailable(GeckoScope.SESSION,requests)
        if(a!=null){
            val current=adapter.selected(a)
            if(current==null){if(release(sessionLease,rev))sessionLease=null}
            else {
                if(sessionLease?.belongs(current.port)!=true&&release(sessionLease,rev)){sessionLease=GeckoLease(current.port);sessionRevision=-1}
                if(sessionLease?.belongs(current.port)==true){
                    if(current.writable){sessionRows=sessionLease!!.reconcile(requests.filterKeys{it.scope==GeckoScope.SESSION},rev);sessionRevision=rev}
                    else if(sessionRevision!=rev){sessionLease!!.reconcile(emptyMap(),rev);sessionRevision=-1}
                    // Busy native sessions are not reconfigured. Existing ownership is retained until safe to restore.
                }
            }
        }else if(sessionRevision!=rev){if(release(sessionLease,rev))sessionLease=null;sessionRevision=-1}
        return globalRows+sessionRows
    }
    private fun sampleMemory(application:Application,elapsed:Long){
        if(elapsed-lastSample<10000&&lastSample!=0L||!sampling.compareAndSet(false,true))return
        lastSample=elapsed
        try{worker.execute{
            try{
                if(config(Feature.DIAGNOSTICS)==null)return@execute
                val manager=application.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager?:return@execute
                val info=ActivityManager.MemoryInfo();manager.getMemoryInfo(info)
                val crashes=if(Build.VERSION.SDK_INT>=30)try{
                    manager.getHistoricalProcessExitReasons(TargetProfile.PACKAGE,0,16).count{it.processName==TargetProfile.PACKAGE&&it.reason in setOf(android.app.ApplicationExitInfo.REASON_CRASH,android.app.ApplicationExitInfo.REASON_CRASH_NATIVE)}
                }catch(_:Exception){-1}else -1
                memory=Memory(info.availMem.takeIf{it>=0}?:-1,info.totalMem.takeIf{it>=info.availMem&&it>=0}?:-1,info.lowMemory,crashes)
            }catch(_:Exception){memory=Memory()}catch(_:LinkageError){memory=Memory()}finally{sampling.set(false)}
        }}catch(_:RuntimeException){sampling.set(false)}
    }
    private fun pulse(){
        val application=app?:return
        val gecko=config(Feature.GECKO);val diagnostics=config(Feature.DIAGNOSTICS)
        val current=currentConfig()
        val rev=maxOf(current?.revision?:0,lastRevision);lastRevision=rev
        val a=selected();val elapsed=SystemClock.elapsedRealtime()
        try{
            val began=System.nanoTime()
            val readings=try{reconcile(gecko,a,rev).also{if(gecko!=null&&it.values.any{r->r.effective!=null})successful(Feature.GECKO)}}catch(_:Exception){if(gecko!=null)failed(Feature.GECKO);event("GECKO_DIAGNOSTIC_REFUSED");emptyMap()}catch(_:LinkageError){if(gecko!=null)failed(Feature.GECKO);event("GECKO_SURFACE_UNAVAILABLE");emptyMap()}
            if(diagnostics!=null&&gecko!=null)meter.duration(DiagnosticArea.GECKO,System.nanoTime()-began)
            var performance:PerformanceSample?=null
            if(diagnostics!=null){
                sampleMemory(application,elapsed)
                val rt=Runtime.getRuntime();val heapMax=rt.maxMemory();val heapUsed=(rt.totalMemory()-rt.freeMemory()).coerceIn(0,heapMax)
                val pressureStarted=System.nanoTime()
                val eligible=if(a!=null)workspace()?.pressureStatus(a,diagnostics.performance,false,System.currentTimeMillis())?.eligible?:-1 else -1
                meter.duration(DiagnosticArea.WORKSPACES,System.nanoTime()-pressureStarted)
                val observed=memory
                performance=PerformanceSample(heapUsed,heapMax,observed.available,observed.total,observed.low,lastTrim,pressureEvents,observed.crashes,eligible,suspensionRequests,observedSuspensions)
                successful(Feature.DIAGNOSTICS)
            }
            if(current!=null&&(gecko!=null||diagnostics!=null||readings.isNotEmpty())&&(elapsed-lastPublication>=2000||lastPublishedRevision!=current.revision)){lastPublication=elapsed;lastPublishedRevision=current.revision;publish(AdvancedReport(current.revision,System.currentTimeMillis(),readings,performance,if(diagnostics!=null)meter.snapshot()else emptyMap()))}
        }catch(_:Exception){if(diagnostics!=null)failed(Feature.DIAGNOSTICS);event("ADVANCED_DIAGNOSTIC_REFUSED")}catch(_:LinkageError){if(diagnostics!=null)failed(Feature.DIAGNOSTICS);event("ADVANCED_SURFACE_UNAVAILABLE")}
        val now=System.currentTimeMillis()
        val debug=gecko?.gecko?.requested(now)?.containsKey(GeckoKey.REMOTE_DEBUG)==true
        val pending=gecko==null&&(globalLease?.pendingRestoration()==true||sessionLease?.pendingRestoration()==true)
        // Always schedule expiration even if HomeActivity has gone into the background.
        main.removeCallbacks(tick)
        if((gecko!=null||diagnostics!=null)&&a!=null||debug||pending||globalLease?.owns(GeckoKey.REMOTE_DEBUG)==true)main.postDelayed(tick,2000)
    }
    private fun pressure(level:Int){
        val c=config(Feature.DIAGNOSTICS)?:return
        lastTrim=level.coerceIn(0,100)
        if(!PressurePolicy.isPressure(level)){refresh();return}
        pressureEvents=(pressureEvents+1).coerceAtMost(1000000000)
        val now=SystemClock.elapsedRealtime()
        if(c.performance.suspendOnPressure&&PressurePolicy.canRequest(lastPressure,now)){
            val a=selected();if(a!=null){lastPressure=now
                try{
                    val result=workspace()?.pressureStatus(a,c.performance,true,System.currentTimeMillis())
                    if(result?.requested==true){suspensionRequests=(suspensionRequests+1).coerceAtMost(1000000000);if(result.observed)observedSuspensions=(observedSuspensions+1).coerceAtMost(suspensionRequests)}
                }catch(_:Exception){event("WORKSPACE_PRESSURE_REFUSED")}catch(_:LinkageError){event("WORKSPACE_PRESSURE_REFUSED")}
            }
        };refresh()
    }
    override fun onTrimMemory(level:Int){main.post{pressure(level)}}
    override fun onLowMemory(){main.post{pressure(80)}}
    override fun onConfigurationChanged(newConfig:Configuration){refresh()}
    override fun onActivityResumed(a:Activity){if(a.javaClass.name=="org.mozilla.fenix.HomeActivity"){foreground=WeakReference(a);refresh()}}
    override fun onActivityPaused(a:Activity){if(foreground.get()===a){foreground.clear();refresh()}}
    override fun onActivityDestroyed(a:Activity){if(foreground.get()===a)onActivityPaused(a)}
    override fun onActivityCreated(a:Activity,b:Bundle?){}
    override fun onActivityStarted(a:Activity){}
    override fun onActivityStopped(a:Activity){}
    override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
    fun close(){main.post{main.removeCallbacks(tick);try{release(globalLease,lastRevision);release(sessionLease,lastRevision)}catch(_:Exception){event("GECKO_RESTORE_FAILED")};app?.unregisterActivityLifecycleCallbacks(this);app?.unregisterComponentCallbacks(this);app=null;worker.shutdownNow();foreground.clear()}}
}
