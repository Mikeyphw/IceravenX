package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityManager
import java.lang.ref.WeakReference

/** A foreground, regular-browser-only system-bar lease. The browser retains ownership of native fullscreen. */
internal class ImmersiveAppearance(loader:ClassLoader, private val admitted:()->Boolean) {
    private val fragment=Class.forName("androidx.fragment.app.Fragment",false,loader)
    private val activity=fragment.getDeclaredMethod("getActivity")
    private val view=fragment.getDeclaredField("mView")
    private val surfaces=WorkspaceSurfaces(loader)
    private val main=Handler(Looper.getMainLooper())
    private var owner=WeakReference<Any>(null)
    private var root=WeakReference<View>(null)
    private var focus:ViewTreeObserver.OnWindowFocusChangeListener?=null
    private var controller:WindowInsetsController?=null
    @Volatile private var appStore:Any?=null
    private var activityOwner=WeakReference<Activity>(null)
    private var behavior=0
    @Volatile private var enabled=true
    fun resume(f:Any?) {
        if(Build.VERSION.SDK_INT<30||Looper.myLooper()!=Looper.getMainLooper()||!enabled||!admitted())return
        if(f?.javaClass?.name!="org.mozilla.fenix.browser.BrowserFragment")return
        release()
        val a=activity.invoke(f) as? Activity ?: return
        val v=view.get(f) as? View ?: return
        if(a.javaClass.name!="org.mozilla.fenix.HomeActivity")return
        owner=WeakReference(f);root=WeakReference(v);activityOwner=WeakReference(a);appStore=surfaces.appStoreOf(a.application)
        val listener=ViewTreeObserver.OnWindowFocusChangeListener{focused->
            if(focused)try{acquire(f,a,v)}catch(_:Exception){release()}catch(_:LinkageError){release()}
            else releaseBars()
        }
        focus=listener;v.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        v.post{try{acquire(f,a,v)}catch(_:Exception){release()}catch(_:LinkageError){release()}}
    }
    private fun acquire(f:Any,a:Activity,v:View) {
        // Posted and focus callbacks are separate lint/runtime entry points.
        if(Build.VERSION.SDK_INT<30)return
        if(!enabled||!admitted()||owner.get()!==f||controller!=null||!v.isAttachedToWindow||!a.hasWindowFocus())return
        val access=surfaces.access(a) ?: return
        if(access.privateMode||access.locked||access.tray)return
        val state=surfaces.view(surfaces.store(a.application))
        val selected=state.tabs.singleOrNull{it.selected} ?: return
        if(selected.privateTab||!selected.regular||selected.busy)return
        val manager=a.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return
        if(manager.isTouchExplorationEnabled)return
        val insets=v.rootWindowInsets ?: return
        if(!insets.isVisible(WindowInsets.Type.statusBars())||!insets.isVisible(WindowInsets.Type.navigationBars())||insets.isVisible(WindowInsets.Type.ime()))return
        val c=a.window.insetsController ?: return
        behavior=c.systemBarsBehavior
        controller=c
        try {
            c.systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsets.Type.systemBars())
        } catch(e:Exception){releaseBars();throw e}
    }
    private fun releaseBars() {
        // This can also be called from disable, dispatch, and loss of focus.
        if(Build.VERSION.SDK_INT<30)return
        val c=controller ?: return
        controller=null
        // Do not override a controller whose behavior was taken over by the native browser.
        if(c.systemBarsBehavior==WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE){
            c.systemBarsBehavior=behavior;c.show(WindowInsets.Type.systemBars())
        }
    }
    fun afterDispatch(store:Any?) {
        if(store==null||store!==appStore)return
        val check=Runnable {try {
            if(store!==appStore)return@Runnable
            val a=activityOwner.get();val access=a?.let(surfaces::access)
            if(access==null||access.privateMode||access.locked||access.tray)release()
        }catch(_:Exception){release()}catch(_:LinkageError){release()}}
        if(Looper.myLooper()==Looper.getMainLooper())check.run()else main.post(check)
    }
    fun leave(f:Any?) {if(owner.get()===f)release()}
    private fun release(){
        try{releaseBars()}finally{
            val observer=root.get()?.viewTreeObserver;val listener=focus
            if(observer?.isAlive==true&&listener!=null)observer.removeOnWindowFocusChangeListener(listener)
            focus=null;owner.clear();root.clear();activityOwner.clear();appStore=null
        }
    }
    fun disable(){enabled=false;if(Looper.myLooper()==Looper.getMainLooper())release()else main.post{release()}}
}
