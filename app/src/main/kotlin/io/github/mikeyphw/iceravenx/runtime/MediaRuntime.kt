package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference

/** Foreground-only native dashboard. No playback interception, autoplay override or hidden stream access. */
internal class MediaRuntime(private val surfaces:MediaSurfaces,private val active:()->Boolean,private val event:(String)->Unit,private val verified:()->Unit,private val fault:()->Unit) {
    private val main=Handler(Looper.getMainLooper())
    private var owner=WeakReference<Any>(null);private var button:Button?=null;private var dialog:AlertDialog?=null
    private var previous:MediaSurfaces.Live?=null;private var generation=0L;private var lease:MediaOrientationLease?=null;private var orientationOwner=WeakReference<Activity>(null)
    @Volatile private var admitted=false
    fun admit(){admitted=true}
    private fun guarded(block:()->Unit){try{block()}catch(_:Exception){event("MEDIA_RUNTIME_REFUSED");fault();clear()}catch(_:LinkageError){event("MEDIA_RUNTIME_REFUSED");fault();clear()}}
    private fun activity():Activity?=if(admitted&&active())owner.get()?.let(surfaces::activity)else null
    private fun current(a:Activity):MediaObservation? {
        if(activity()!==a)return null
        val live=surfaces.current(a)
        if(live==null){previous=null;return null}
        if(previous?.same(live)!=true){generation=Math.addExact(generation,1);previous=live}else previous=live
        return live.observation(generation)
    }
    private val monitor=object:Runnable{override fun run(){guarded{
        val a=activity()?:run{clear();return@guarded};val obs=current(a)
        if(lease?.belongs(obs)!=true)restoreOrientation()
        if(obs==null){removeButton();closeDialog()}else if(!obs.pip&&!a.isInPictureInPictureMode){attach(a)}else{removeButton();closeDialog()}
        main.postDelayed(this,750)
    }}}
    fun resume(f:Any){if(!surfaces.isBrowser(f))return;main.post{guarded{if(!admitted||!active()||surfaces.activity(f)==null)return@guarded;clear();owner=WeakReference(f);monitor.run()}}}
    fun leave(f:Any){if(owner.get()!==f)return;if(Looper.myLooper()==Looper.getMainLooper())clear()else main.post{if(owner.get()===f)clear()}}
    fun disable(){admitted=false;main.post{clear()}}
    private fun restoreOrientation(){val l=lease;lease=null;val a=orientationOwner.get();orientationOwner.clear();if(l!=null&&a!=null&&!a.isDestroyed)try{l.restore(a.requestedOrientation)?.let{a.requestedOrientation=it}}catch(_:Exception){event("MEDIA_ORIENTATION_RESTORE_REFUSED")}}
    private fun removeButton(){val old=button?:return;button=null;(old.parent as? ViewGroup)?.removeView(old)}
    private fun closeDialog(){val old=dialog;dialog=null;old?.dismiss()}
    private fun clear(){main.removeCallbacks(monitor);closeDialog();removeButton();restoreOrientation();owner.clear();previous=null}
    private fun attach(a:Activity){
        if(button?.isAttachedToWindow==true)return
        removeButton();val root=(a.findViewById<View>(android.R.id.content) as? FrameLayout)?:return
        val dp=a.resources.displayMetrics.density
        val b=Button(a).apply{text="Media";contentDescription="IceravenX media controls";minWidth=(72*dp).toInt();minHeight=(48*dp).toInt();setOnClickListener{guarded{if(activity()===a&&a.hasWindowFocus())open(a)}}}
        val params=FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM or Gravity.START).apply{marginStart=(12*dp).toInt();bottomMargin=(72*dp).toInt()}
        root.addView(b,params);button=b
    }
    private fun toast(a:Activity,result:String){Toast.makeText(a,result,Toast.LENGTH_SHORT).show()}
    private fun open(a:Activity){
        closeDialog();val reviewed=current(a)?:return;val live=previous?:return
        val layout=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(24,16,24,16)}
        fun row(text:String){layout.addView(TextView(a).apply{this.text=text})}
        fun option(text:String,callback:()->Unit){layout.addView(Button(a).apply{this.text=text;setOnClickListener{guarded{callback()}}})}
        fun number(v:Double?)=v?.let{String.format(java.util.Locale.ROOT,"%.1f",it)}?:"Unknown"
        if(live.label.isNotEmpty())row(live.label)
        row("${reviewed.playback} · ${number(reviewed.position)} / ${number(reviewed.duration)} s · ${number(reviewed.rate)}×")
        row("Video ${reviewed.width?:"?"} × ${reviewed.height?:"?"} · audio tracks ${reviewed.audioTracks?:"?"}, video tracks ${reviewed.videoTracks?:"?"}")
        row(if(reviewed.audioOnly())"Audio-only session; browser owns background playback." else "Browser owns background playback and audio focus. No forced background or DRM export.")
        fun request(action:MediaAction,seek:Double?=null){val now=current(a);val r=MediaGate.request(reviewed,now,action,seek);if(r!=MediaResult.REQUESTED){event("MEDIA_${r.name}");toast(a,r.name);closeDialog();return};val exact=previous?:return;try{surfaces.request(exact,action,seek);event("MEDIA_REQUESTED");verified();toast(a,"Requested; browser controls playback")}catch(_:Exception){event("MEDIA_UNKNOWN");toast(a,"Result unknown; refresh before retrying")};closeDialog()}
        for(action in MediaAction.entries.filter{it!=MediaAction.SEEK&&reviewed.supports(it)})option(action.name.lowercase().replaceFirstChar{it.uppercase()}){request(action)}
        if(reviewed.supports(MediaAction.SEEK)&&reviewed.duration!=null){val input=EditText(a).apply{hint="Seek in seconds";inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL};layout.addView(input);option("Seek"){val value=input.text.toString().toDoubleOrNull();if(value==null)toast(a,"Invalid position")else request(MediaAction.SEEK,value)}}
        val platform=Build.VERSION.SDK_INT>=26&&a.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if(reviewed.canPip(platform))option("Picture-in-picture"){val f=owner.get();if(f==null||!MediaGate.pip(reviewed,current(a),platform)){toast(a,"PiP unavailable");closeDialog()}else{closeDialog();val accepted=surfaces.pip(f);event(if(accepted)"MEDIA_PIP_REQUESTED" else "MEDIA_PIP_REFUSED");toast(a,if(accepted)"PiP requested" else "Browser refused PiP")}}
        if(reviewed.fullscreen&&!reviewed.pip){
            fun orient(wanted:Int){val now=current(a);if(now==null||now.identity!=reviewed.identity||!now.fullscreen||now.pip||a.isInMultiWindowMode||(Build.VERSION.SDK_INT>=36&&a.resources.configuration.smallestScreenWidthDp>600)){toast(a,"Orientation unavailable");return};restoreOrientation();val original=a.requestedOrientation;lease=MediaOrientationLease(reviewed.identity,original,wanted);orientationOwner=WeakReference(a);a.requestedOrientation=wanted;closeDialog();event("MEDIA_ORIENTATION_REQUESTED")}
            option("Fullscreen landscape"){orient(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)};option("Fullscreen portrait"){orient(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT)};option("Restore browser orientation"){restoreOrientation();closeDialog()}
        }
        row("External playback: use the companion’s reviewed W03 handoff. Native media metadata does not establish that a stream is unprotected.")
        option("Refresh"){open(a)}
        val scroll=ScrollView(a).apply{addView(layout)}
        val d=AlertDialog.Builder(a).setTitle("IceravenX media").setView(scroll).setNegativeButton("Close",null).create();dialog=d;d.setOnDismissListener{if(dialog===d)dialog=null};d.show()
    }
}
