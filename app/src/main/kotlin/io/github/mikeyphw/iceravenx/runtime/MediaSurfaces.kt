package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.os.Bundle
import android.view.View
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.reflect.Field

/** All reflective types come from the admitted APK; no browser/engine replacement or network access. */
internal class MediaSurfaces(private val loader:ClassLoader) {
    private fun type(n:String)=Class.forName(n,false,loader)
    private fun field(c:Class<*>,n:String,t:Class<*>):Field=c.getDeclaredField(n).apply{require(type==t);isAccessible=true}
    private val str=String::class.java;private val bool=Boolean::class.javaPrimitiveType!!;private val int=Int::class.javaPrimitiveType!!;private val long=Long::class.javaPrimitiveType!!;private val double=Double::class.javaPrimitiveType!!
    private val fragment=type("androidx.fragment.app.Fragment");private val browser=type("org.mozilla.fenix.browser.BrowserFragment");private val base=type("org.mozilla.fenix.browser.BaseBrowserFragment")
    private val fragmentActivity=fragment.getDeclaredMethod("getActivity");private val fragmentState=field(fragment,"mState",int);private val fragmentView=field(fragment,"mView",View::class.java);private val added=field(fragment,"mAdded",bool)
    private val home=type("org.mozilla.fenix.HomeActivity");private val app=type("org.mozilla.fenix.FenixApplication");private val components=app.getDeclaredMethod("getComponents");private val core=type("org.mozilla.fenix.components.Components").getDeclaredMethod("getCore");private val store=core.returnType.getDeclaredMethod("getStore");private val appStore=components.returnType.getDeclaredMethod("getAppStore")
    private val read=type("mozilla.components.lib.state.Store").getDeclaredMethod("getState");private val appState=type("org.mozilla.fenix.components.appstate.AppState");private val modeType=type("org.mozilla.fenix.browser.browsingmode.BrowsingMode")
    private val locked=field(appState,"isPrivateScreenLocked",bool);private val tray=field(appState,"isTabsTrayVisible",bool);private val mode=field(appState,"mode",modeType);private val isPrivate=modeType.getDeclaredMethod("isPrivate");private val browsing=home.getDeclaredMethod("getBrowsingModeManager");private val currentMode=browsing.returnType.getDeclaredMethod("getMode")
    private val menuFragment=type("org.mozilla.fenix.components.menu.MenuFragment")
    private val menuArguments=field(fragment,"mArguments",Bundle::class.java)
    private val menuArgs=type("org.mozilla.fenix.components.menu.MenuFragmentArgs")
    private val fromBundle=menuArgs.getDeclaredMethod("fromBundle",Bundle::class.java).apply{require(returnType==menuArgs)}
    private val menuPoint=type("org.mozilla.fenix.components.menu.MenuAccessPoint")
    private val accessPoint=field(menuArgs,"accessPoint",menuPoint)
    private val browserPoint=field(menuPoint,"Browser",menuPoint).get(null)
    private val dismissMenu=type("androidx.fragment.app.DialogFragment").getDeclaredMethod("dismiss").apply{require(returnType==Void.TYPE)}
    fun menuActivity(f:Any?,root:View?=null):Activity? {
        if(f==null||f.javaClass!==menuFragment||!added.getBoolean(f))return null
        if(root!=null&&(fragmentView.get(f)!==root||fragmentState.getInt(f)!=7||!root.isAttachedToWindow||!root.hasWindowFocus()))return null
        val args=menuArguments.get(f) as? Bundle ?: return null
        if(accessPoint.get(fromBundle.invoke(null,args))!==browserPoint)return null
        return (fragmentActivity.invoke(f) as? Activity)?.takeIf{home.isInstance(it)&&!it.isFinishing&&!it.isDestroyed}
    }
    fun dismiss(f:Any){require(f.javaClass===menuFragment);dismissMenu.invoke(f)}
    private val state=type("mozilla.components.browser.state.state.BrowserState");private val tabs=field(state,"tabs",List::class.java);private val selected=field(state,"selectedTabId",str)
    private val session=type("mozilla.components.browser.state.state.SessionState");private val tab=type("mozilla.components.browser.state.state.TabSessionState");private val getId=session.getDeclaredMethod("getId");private val getContent=session.getDeclaredMethod("getContent");private val getSource=session.getDeclaredMethod("getSource");private val external=type("mozilla.components.browser.state.state.SessionState\$Source\$External");private val created=field(tab,"createdAt",long)
    private val content=type("mozilla.components.browser.state.state.ContentState");private val secret=field(content,"private",bool);private val pageUrl=field(content,"url",str);private val loading=field(content,"loading",bool);private val form=field(content,"hasFormData",bool);private val fullscreen=field(content,"fullScreen",bool);private val inPip=field(content,"pictureInPictureEnabled",bool);private val busy=listOf("promptRequests","permissionRequestsList","appPermissionRequestsList","recordingDevices").map{field(content,it,List::class.java)}
    private val media=field(tab,"mediaSessionState",type("mozilla.components.browser.state.state.MediaSessionState"));private val ms=media.type;private val stamp=field(ms,"timestamp",long)
    private val controller=field(ms,"controller",type("mozilla.components.concept.engine.mediasession.MediaSession\$Controller"));private val playback=field(ms,"playbackState",type("mozilla.components.concept.engine.mediasession.MediaSession\$PlaybackState"));private val features=field(ms,"features",type("mozilla.components.concept.engine.mediasession.MediaSession\$Feature"));private val flags=field(features.type,"flags",long)
    private val elem=field(ms,"elementMetadata",type("mozilla.components.concept.engine.mediasession.MediaSession\$ElementMetadata"));private val source=field(elem.type,"source",str);private val duration=field(elem.type,"duration",double);private val width=field(elem.type,"width",long);private val height=field(elem.type,"height",long);private val audio=field(elem.type,"audioTrackCount",int);private val video=field(elem.type,"videoTrackCount",int)
    private val position=field(ms,"positionState",type("mozilla.components.concept.engine.mediasession.MediaSession\$PositionState"));private val seconds=field(position.type,"position",double);private val total=field(position.type,"duration",double);private val rate=field(position.type,"playbackRate",double)
    private val meta=field(ms,"metadata",type("mozilla.components.concept.engine.mediasession.MediaSession\$Metadata"));private val title=field(meta.type,"title",str);private val artist=field(meta.type,"artist",str)
    private val pipHome=base.getDeclaredMethod("onHomePressed").apply{require(returnType==bool)}
    private val actions=mapOf(MediaAction.PLAY to "play",MediaAction.PAUSE to "pause",MediaAction.STOP to "stop",MediaAction.NEXT to "nextTrack",MediaAction.PREVIOUS to "previousTrack").mapValues{controller.type.getDeclaredMethod(it.value).apply{require(returnType==Void.TYPE)}}+mapOf(MediaAction.SEEK to controller.type.getDeclaredMethod("seekTo",double).apply{require(returnType==Void.TYPE)})
    data class Live(val tab:String,val created:Long,val controller:Any,val source:String?,val page:String,val timestamp:Long,val playback:MediaPlayback,val flags:Long,val duration:Double?,val position:Double?,val rate:Double?,val width:Long?,val height:Long?,val audio:Int?,val video:Int?,val fullscreen:Boolean,val pip:Boolean,val label:String) {
        fun observation(generation:Long)=MediaObservation(MediaIdentity(tab,created,generation),playback,flags,duration,position,rate,width,height,audio,video,fullscreen,pip)
        fun same(other:Live)=tab==other.tab&&created==other.created&&controller===other.controller&&source==other.source&&page==other.page&&timestamp==other.timestamp
    }
    fun isBrowser(f:Any?)=browser.isInstance(f)
    fun activity(f:Any):Activity? {if(!isBrowser(f)||!added.getBoolean(f)||fragmentState.getInt(f)!=7||fragmentView.get(f)==null)return null;return (fragmentActivity.invoke(f) as? Activity)?.takeIf{home.isInstance(it)&&!it.isFinishing&&!it.isDestroyed}}
    private fun finite(n:Double)=n.takeIf{it.isFinite()&&it>=0}
    private fun label(value:Any?)=(value as? String).orEmpty().filterNot{it.isISOControl()||it.code in 0x202a..0x202e||it.code in 0x2066..0x2069}.take(160)
    fun current(a:Activity):Live? {
        val comps=components.invoke(a.application)?:return null;val asState=read.invoke(appStore.invoke(comps))?:return null
        if(locked.getBoolean(asState)||tray.getBoolean(asState)||isPrivate.invoke(mode.get(asState))!=false||isPrivate.invoke(currentMode.invoke(browsing.invoke(a)))!=false)return null
        val s=read.invoke(store.invoke(core.invoke(comps)))?:return null;val id=selected.get(s) as? String?:return null
        val rows=tabs.get(s) as List<*>;if(rows.size>4096)return null
        val t=rows.singleOrNull{it!=null&&tab.isInstance(it)&&getId.invoke(it)==id}?:return null
        if(external.isInstance(getSource.invoke(t)))return null
        val c=getContent.invoke(t)?:return null;if(secret.getBoolean(c)||loading.getBoolean(c)||form.getBoolean(c)||busy.any{(it.get(c) as List<*>).isNotEmpty()})return null
        val m=media.get(t)?:return null;val ctl=controller.get(m)?.takeIf{controller.type.isInstance(it)}?:return null
        val e=elem.get(m);val p=position.get(m);val md=meta.get(m);val name=(playback.get(m) as? Enum<*>)?.name?:"UNKNOWN"
        val titleText=if(md==null)"" else listOf(label(title.get(md)),label(artist.get(md))).filter{it.isNotEmpty()}.joinToString(" — ")
        return Live(id,created.getLong(t),ctl,e?.let{source.get(it) as? String},pageUrl.get(c) as String,stamp.getLong(m),MediaPlayback.entries.firstOrNull{it.name==name}?:MediaPlayback.UNKNOWN,features.get(m)?.let{flags.getLong(it)}?:0L,p?.let{finite(total.getDouble(it))}?:e?.let{finite(duration.getDouble(it))},p?.let{finite(seconds.getDouble(it))},p?.let{finite(rate.getDouble(it))},e?.let{width.getLong(it).takeIf{v->v in 1..65536}},e?.let{height.getLong(it).takeIf{v->v in 1..65536}},e?.let{audio.getInt(it).takeIf{v->v in 0..1024}},e?.let{video.getInt(it).takeIf{v->v in 0..1024}},fullscreen.getBoolean(c),inPip.getBoolean(c),titleText)
    }
    fun request(live:Live,action:MediaAction,seconds:Double?){val method=actions.getValue(action);if(action==MediaAction.SEEK)method.invoke(live.controller,requireNotNull(seconds))else method.invoke(live.controller)}
    fun pip(f:Any):Boolean { if(!isBrowser(f))return false;return pipHome.invoke(f)==true }
}
