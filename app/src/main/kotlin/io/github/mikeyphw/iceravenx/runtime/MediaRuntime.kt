package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference

/** Foreground-only native dashboard. No playback interception, autoplay override or hidden stream access. */
internal class MediaRuntime(private val surfaces:MediaSurfaces,private val active:()->Boolean,private val event:(String)->Unit,private val verified:()->Unit,private val fault:()->Unit) {
    private val main=Handler(Looper.getMainLooper())
    private var owner=WeakReference<Any>(null);private var button:Button?=null;private var dialog:AlertDialog?=null
    private var previous:MediaSurfaces.Live?=null;private var generation=0L;private var lease:MediaOrientationLease?=null;private var orientationOwner=WeakReference<Activity>(null)
    private var reviewedIdentity:MediaIdentity?=null
    private data class MenuRequest(val activity:WeakReference<Activity>,val live:MediaSurfaces.Live,val started:Long)
    private var pending:MenuRequest?=null
    private val menuButtons=mutableListOf<WeakReference<Button>>()
    @Volatile private var admitted=false
    fun admit(){admitted=true}
    private fun guarded(block:()->Unit){try{block()}catch(_:Exception){runtimeRefused()}catch(_:LinkageError){runtimeRefused()}}
    private fun runtimeRefused(){pending=null;main.removeCallbacks(menuOpen);event("MEDIA_RUNTIME_REFUSED");fault();clear()}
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
        if(reviewedIdentity!=null&&reviewedIdentity!=obs?.identity)closeDialog()
        if(obs==null){removeButton();closeDialog()}else if(!obs.pip&&!a.isInPictureInPictureMode){attach(a)}else{removeButton();closeDialog()}
        main.postDelayed(this,750)
    }}}
    fun resume(f:Any){if(!surfaces.isBrowser(f))return;main.post{guarded{if(!admitted||!active()||surfaces.activity(f)==null)return@guarded;clear();owner=WeakReference(f);monitor.run()}}}
    fun leave(f:Any){if(owner.get()!==f)return;if(Looper.myLooper()==Looper.getMainLooper())clear()else main.post{if(owner.get()===f)clear()}}
    fun disable(){admitted=false;main.post{pending=null;main.removeCallbacks(menuOpen);menuButtons.forEach{ref->ref.get()?.let{b->(b.parent as? ViewGroup)?.removeView(b)}};menuButtons.clear();clear()}}
    private fun restoreOrientation(){val l=lease;lease=null;val a=orientationOwner.get();orientationOwner.clear();if(l!=null&&a!=null&&!a.isDestroyed)try{l.restore(a.requestedOrientation)?.let{a.requestedOrientation=it}}catch(_:Exception){event("MEDIA_ORIENTATION_RESTORE_REFUSED")}}
    private fun removeButton(){val old=button?:return;button=null;(old.parent as? ViewGroup)?.removeView(old)}
    private fun closeDialog(){val old=dialog;dialog=null;reviewedIdentity=null;old?.dismiss()}
    private fun clear(){main.removeCallbacks(monitor);closeDialog();removeButton();restoreOrientation();owner.clear();previous=null}
    private fun attach(a:Activity){
        if(button?.isAttachedToWindow==true){button?.text=if(previous?.playback==MediaPlayback.PLAYING)"Media · Playing" else "Media";return}
        removeButton();val root=(a.findViewById<View>(android.R.id.content) as? FrameLayout)?:return
        val dp=a.resources.displayMetrics.density
        val b=Button(a).apply{text=if(previous?.playback==MediaPlayback.PLAYING)"Media · Playing" else "Media";setAllCaps(false);contentDescription="IceravenX media controls";minWidth=(72*dp).toInt();minHeight=(48*dp).toInt();setOnClickListener{guarded{if(activity()===a&&a.hasWindowFocus())open(a)}}}
        val params=FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.BOTTOM or Gravity.START).apply{marginStart=(12*dp).toInt();bottomMargin=(72*dp).toInt()}
        root.addView(b,params);button=b
    }
    /** The native menu owns its original Compose view. We only add one platform row. */
    fun menuView(f:Any?,original:Any?):Any? {
        if(!admitted||!active()||Looper.myLooper()!=Looper.getMainLooper()||original !is View||original.parent!=null)return original
        val a=surfaces.menuActivity(f)?:return original
        val initial=surfaces.current(a)?:return original
        if(initial.pip||a.isInPictureInPictureMode)return original
        val originalParams=original.layoutParams
        val root=LinearLayout(original.context).apply{orientation=LinearLayout.VERTICAL;if(originalParams!=null)layoutParams=originalParams}
        val ref=WeakReference(requireNotNull(f))
        val entry=NativeUiComponents.button(original.context,"IceravenX media controls"){
            guarded {
                val fragment=ref.get()?:return@guarded
                if(!admitted||!active()||surfaces.menuActivity(fragment,root)!==a)return@guarded
                val now=surfaces.current(a)
                if(now==null||!initial.same(now)||now.pip||a.isInPictureInPictureMode){toast(a,"Media changed; reopen the browser menu");return@guarded}
                // Stock dismissal first; bounded, one-shot handoff only after browser resumes.
                main.removeCallbacks(menuOpen);pending=null
                surfaces.dismiss(fragment)
                pending=MenuRequest(WeakReference(a),now,SystemClock.elapsedRealtime())
                main.post(menuOpen)
            }
        }
        root.addView(entry,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT))
        try {
            root.addView(original,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
            menuButtons.removeAll{it.get()==null||it.get()?.isAttachedToWindow==false}
            menuButtons.add(WeakReference(entry))
            return root
        } catch(e:Exception) {
            if(original.parent===root){root.removeView(original);original.layoutParams=originalParams}
            throw e
        } catch(e:LinkageError) {
            if(original.parent===root){root.removeView(original);original.layoutParams=originalParams}
            throw e
        }
    }
    private val menuOpen=object:Runnable{override fun run(){guarded{
        val request=pending?:return@guarded;val a=request.activity.get()
        val now=SystemClock.elapsedRealtime()
        if(!admitted||!active()||a==null||a.isFinishing||a.isDestroyed||now<request.started||now-request.started>MediaPresentation.MENU_WINDOW_MS){pending=null;return@guarded}
        if(activity()!==a||!a.hasWindowFocus()){main.postDelayed(this,50);return@guarded}
        pending=null
        val live=surfaces.current(a)
        if(MediaPresentation.pendingMenuValid(request.started,now,live?.same(request.live)==true,live?.pip==false&&!a.isInPictureInPictureMode))open(a)
        else toast(a,"Media changed; reopen the controls")
    }}}
    private fun toast(a:Activity,result:String){Toast.makeText(a,result,Toast.LENGTH_SHORT).show()}
    private fun open(a:Activity){
        closeDialog();val reviewed=current(a)?:return;val live=previous?:return
        if(reviewed.pip||a.isInPictureInPictureMode)return
        val layout=NativeUiComponents.panel(a)
        fun row(text:String){layout.addView(NativeUiComponents.label(a,text))}
        fun option(text:String,callback:()->Unit){layout.addView(NativeUiComponents.button(a,text){guarded{callback()}})}
        val status=NativeUiComponents.chip(a,reviewed.playback.name.lowercase().replaceFirstChar{it.uppercase()})
        if(live.label.isNotEmpty())row(live.label)
        layout.addView(status)
        val timeline=MediaPresentation.timeline(reviewed)
        row("${MediaPresentation.clock(timeline.position)} / ${MediaPresentation.clock(timeline.duration)}")
        val actions=mutableListOf<View>()
        var sent=false
        fun lockActions(){sent=true;actions.forEach{it.isEnabled=false}}
        fun request(action:MediaAction,seek:Double?=null){
            if(sent||dialog?.isShowing!=true)return
            val now=current(a);val r=MediaGate.request(reviewed,now,action,seek)
            if(r!=MediaResult.REQUESTED){event("MEDIA_${r.name}");toast(a,r.name);closeDialog();return}
            val exact=previous?:return;lockActions()
            try{surfaces.request(exact,action,seek);event("MEDIA_REQUESTED");verified();status.text="Requested · Refresh to review browser state"}
            catch(_:Exception){event("MEDIA_UNKNOWN");status.text="Result unknown · Refresh before retrying"}
            catch(_:LinkageError){event("MEDIA_UNKNOWN");status.text="Result unknown · Refresh before retrying"}
        }
        if(timeline.progress!=null){
            val slider=SeekBar(a).apply{max=MediaPresentation.TICKS;progress=timeline.progress;isEnabled=timeline.seekable;contentDescription="Playback position"}
            NativeUiComponents.touchTarget(slider);layout.addView(slider);actions.add(slider)
            if(timeline.seekable){
                val preview=NativeUiComponents.label(a,"Selected ${MediaPresentation.clock(timeline.position)}")
                layout.addView(preview)
                slider.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                    override fun onStartTrackingTouch(bar:SeekBar){}
                    override fun onStopTrackingTouch(bar:SeekBar){}
                    override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){if(fromUser)preview.text="Selected ${MediaPresentation.clock(requireNotNull(timeline.duration)*(value.toDouble()/MediaPresentation.TICKS))}"}
                })
                // Touch, keyboard and TalkBack all stage a value; only this explicit action seeks.
                val seek=NativeUiComponents.button(a,"Seek to selected position"){
                    guarded{if(!sent){val seconds=MediaPresentation.seek(reviewed,current(a),slider.progress);if(seconds==null){toast(a,"Timeline changed; refresh before seeking");closeDialog()}else request(MediaAction.SEEK,seconds)}}
                };layout.addView(seek);actions.add(seek)
            }
        }else row("Timeline unavailable from the browser")
        val transport=MediaPresentation.transport(reviewed)
        val cfg=a.resources.configuration
        val columns=MediaPresentation.columns(cfg.screenWidthDp,cfg.fontScale)
        for(group in transport.chunked(columns)){
            val line=LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL}
            for(action in group){val b=NativeUiComponents.button(a,action.name.lowercase().replaceFirstChar{it.uppercase()}){guarded{request(action)}};actions.add(b);line.addView(b,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f))}
            layout.addView(line)
        }
        val platform=Build.VERSION.SDK_INT>=26&&a.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val options=mutableListOf<Pair<String,()->Unit>>()
        if(reviewed.canPip(platform))options.add("Picture-in-picture" to {
            val f=owner.get();if(f==null||!MediaGate.pip(reviewed,current(a),platform)){toast(a,"PiP unavailable");closeDialog()}else{closeDialog();val accepted=surfaces.pip(f);event(if(accepted)"MEDIA_PIP_REQUESTED" else "MEDIA_PIP_REFUSED");toast(a,if(accepted)"PiP requested" else "Browser refused PiP")}
        })
        if(reviewed.fullscreen&&!reviewed.pip){
            fun orient(wanted:Int){val now=current(a);if(now==null||now.identity!=reviewed.identity||!now.fullscreen||now.pip||a.isInMultiWindowMode||(Build.VERSION.SDK_INT>=36&&a.resources.configuration.smallestScreenWidthDp>600)){toast(a,"Orientation unavailable");return};restoreOrientation();val original=a.requestedOrientation;lease=MediaOrientationLease(reviewed.identity,original,wanted);orientationOwner=WeakReference(a);a.requestedOrientation=wanted;closeDialog();event("MEDIA_ORIENTATION_REQUESTED")}
            options.add("Fullscreen landscape" to {orient(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)})
            options.add("Fullscreen portrait" to {orient(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT)})
            options.add("Restore browser orientation" to {restoreOrientation();closeDialog()})
        }
        // No URL, metadata, clipboard read or unverified stream export crosses this boundary.
        options.add("Choose external player (reviewed handoff)" to {
            if(current(a)?.identity==reviewed.identity){closeDialog();try{a.startActivity(Intent(MediaPresentationRoute.ACTION).setClassName(NativeSettingsProtocol.COMPANION,"io.github.mikeyphw.iceravenx.settings.MainActivity"))}catch(_:Exception){toast(a,"Open the companion Media page from your launcher")}}
        })
        val details=NativeUiComponents.label(a,"Video ${reviewed.width?:"?"} × ${reviewed.height?:"?"} · audio tracks ${reviewed.audioTracks?:"?"}, video tracks ${reviewed.videoTracks?:"?"} · speed ${reviewed.rate?:"?"}×").apply{visibility=View.GONE}
        val actionList=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
        val contextActions=NativeUiComponents.button(a,"Media actions"){
            guarded {
                if(sent||current(a)?.identity!=reviewed.identity){closeDialog();return@guarded}
                // Inline list keeps one lifecycle-owned dialog, not a second unmanaged overlay.
                val expand=details.visibility!=View.VISIBLE
                details.visibility=if(expand)View.VISIBLE else View.GONE
                actionList.visibility=if(expand)View.VISIBLE else View.GONE
            }
        }
        layout.addView(contextActions);actions.add(contextActions)
        layout.addView(details)
        for((name,callback) in options){val b=NativeUiComponents.button(a,name){guarded{if(!sent&&current(a)?.identity==reviewed.identity)callback()else closeDialog()}};actionList.addView(b);actions.add(b)}
        layout.addView(actionList)
        row(if(reviewed.audioOnly())"Audio-only session; browser owns background playback." else "Browser owns background playback and audio focus. No forced background or DRM export.")
        option("Refresh"){open(a)}
        val scroll=ScrollView(a).apply{isFillViewport=true;addView(layout)}
        val d=AlertDialog.Builder(a).setTitle("IceravenX media").setView(scroll).setNegativeButton("Close",null).create();dialog=d;reviewedIdentity=reviewed.identity;d.setOnDismissListener{if(dialog===d){dialog=null;reviewedIdentity=null}};d.show()
    }
}
