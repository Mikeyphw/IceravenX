package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Verified public GeckoView API on the admitted APK; never creates a runtime or session. */
internal class GeckoSurfaces(private val loader:ClassLoader) {
    private fun type(name:String)=Class.forName(name,false,loader)
    private val runtime=type("org.mozilla.geckoview.GeckoRuntime")
    private val session=type("org.mozilla.geckoview.GeckoSession")
    private val runtimeSettings=type("org.mozilla.geckoview.GeckoRuntimeSettings")
    private val sessionSettings=type("org.mozilla.geckoview.GeckoSessionSettings")
    private val engine=type("mozilla.components.browser.engine.gecko.GeckoEngineSession")
    private val engineSession=engine.getDeclaredField("geckoSession").apply{require(this.type==session&&!Modifier.isStatic(modifiers));isAccessible=true}
    private val bool=Boolean::class.javaPrimitiveType!!
    private val int=Int::class.javaPrimitiveType!!
    private val float=Float::class.javaPrimitiveType!!
    private fun method(owner:Class<*>,name:String,result:Class<*>,vararg args:Class<*>,static:Boolean=false):Method = owner.getDeclaredMethod(name,*args).apply {
        require(returnType==result&&Modifier.isPublic(modifiers)&&Modifier.isStatic(modifiers)==static&&!Modifier.isAbstract(modifiers)&&!Modifier.isNative(modifiers))
    }
    private val existing=method(runtime,"getInstance",runtime,static=true)
    private val runtimeGet=method(runtime,"getSettings",runtimeSettings)
    private val sessionGet=method(session,"getSettings",sessionSettings)
    private val open=method(session,"isOpen",bool)
    private val sessionPrivate=method(sessionSettings,"getUsePrivateMode",bool)
    private val workspace=WorkspaceSurfaces(loader)
    private data class Accessor(val read:(Any)->GeckoValue?,val write:(Any,GeckoValue)->Unit)
    private val accessors=mutableMapOf<GeckoKey,Accessor>()
    private fun optional(key:GeckoKey,create:()->Accessor) {try{accessors[key]=create()}catch(_:ReflectiveOperationException){}catch(_:IllegalArgumentException){}catch(_:LinkageError){}}
    private fun flags(key:GeckoKey,suffix:String,boxed:Boolean=false) {
        optional(key){
            val owner=if(key.scope==GeckoScope.RUNTIME)runtimeSettings else sessionSettings
            val get=method(owner,"get$suffix",if(boxed)Boolean::class.javaObjectType else bool)
            val set=method(owner,"set$suffix",if(key.scope==GeckoScope.RUNTIME)owner else Void.TYPE,bool)
            Accessor({obj->(get.invoke(obj) as? Boolean)?.let{GeckoValue.Flag(it)}},{obj,value->set.invoke(obj,(value as GeckoValue.Flag).enabled);Unit})
        }
    }
    private fun choices(key:GeckoKey,suffix:String,prefix:String) {
        optional(key){
            val owner=if(key.scope==GeckoScope.RUNTIME)runtimeSettings else sessionSettings
            val get=method(owner,"get$suffix",int)
            val set=method(owner,"set$suffix",if(key.scope==GeckoScope.RUNTIME)owner else Void.TYPE,int)
            val values=key.choices.associateWith{choice->owner.getDeclaredField(prefix+choice).let{f->require(f.type==int&&Modifier.isPublic(f.modifiers)&&Modifier.isStatic(f.modifiers)&&Modifier.isFinal(f.modifiers));f.getInt(null)}}
            require(values.values.distinct().size==values.size)
            Accessor({obj->val current=get.invoke(obj);values.entries.singleOrNull{it.value==current}?.let{GeckoValue.Choice(it.key)}},{obj,value->set.invoke(obj,values.getValue((value as GeckoValue.Choice).name));Unit})
        }
    }
    init {
        optional(GeckoKey.FONT_SCALE){
            val getAuto=method(runtimeSettings,"getAutomaticFontSizeAdjustment",bool)
            val getFactor=method(runtimeSettings,"getFontSizeFactor",float)
            val setAuto=method(runtimeSettings,"setAutomaticFontSizeAdjustment",runtimeSettings,bool)
            val setFactor=method(runtimeSettings,"setFontSizeFactor",runtimeSettings,float)
            Accessor({obj->GeckoValue.Font(getAuto.invoke(obj) as Boolean,getFactor.invoke(obj) as Float)}, {obj,value->
                val font=value as GeckoValue.Font
                // Manual scaling is disallowed by Gecko while automatic adjustment is on.
                if(getAuto.invoke(obj)==true)setAuto.invoke(obj,false)
                setFactor.invoke(obj,font.factor)
                if(font.automatic)setAuto.invoke(obj,true)
            })
        }
        flags(GeckoKey.FONT_INFLATION,"FontInflationEnabled")
        choices(GeckoKey.COLOR_SCHEME,"PreferredColorScheme","COLOR_SCHEME_")
        flags(GeckoKey.ACCESSIBILITY,"ForceEnableAccessibility")
        flags(GeckoKey.FORCE_ZOOM,"ForceUserScalableEnabled")
        flags(GeckoKey.DOUBLE_TAP_ZOOM,"DoubleTapZoomingEnabled")
        flags(GeckoKey.INPUT_AUTO_ZOOM,"InputAutoZoomEnabled")
        flags(GeckoKey.EXTENSION_PROCESS,"ExtensionsProcessEnabled",true)
        flags(GeckoKey.REMOTE_DEBUG,"RemoteDebuggingEnabled")
        choices(GeckoKey.VIEWPORT,"ViewportMode","VIEWPORT_MODE_")
        choices(GeckoKey.USER_AGENT,"UserAgentMode","USER_AGENT_MODE_")
        flags(GeckoKey.INACTIVE_MEDIA,"SuspendMediaWhenInactive")
        flags(GeckoKey.FULL_ACCESSIBILITY,"FullAccessibilityTree")
    }
    private fun port(settings:Any,portScope:GeckoScope,stillAlive:()->Boolean):GeckoPort = object:GeckoPort {
        override val identity=settings
        override val scope=portScope
        override fun alive()=stillAlive()
        override fun read(key:GeckoKey):GeckoValue? {require(key.scope==scope);return accessors[key]?.read?.invoke(settings)}
        override fun write(key:GeckoKey,value:GeckoValue) {require(key.scope==scope&&key.admits(value,false)&&alive());accessors.getValue(key).write(settings,value)}
    }
    fun global():GeckoPort? {
        val current=existing.invoke(null)?:return null
        val settings=runtimeGet.invoke(current)?:return null
        return port(settings,GeckoScope.RUNTIME){existing.invoke(null)===current&&runtimeGet.invoke(current)===settings}
    }
    data class Selected(val port:GeckoPort,val writable:Boolean)
    fun selected(activity:Activity):Selected? {
        val candidate=workspace.selectedEngine(activity)?:return null
        if(!engine.isInstance(candidate.engine))return null
        val live=engineSession.get(candidate.engine)?:return null
        if(open.invoke(live)!=true)return null
        val settings=sessionGet.invoke(live)?:return null
        if(sessionPrivate.invoke(settings)!=false)return null
        return Selected(port(settings,GeckoScope.SESSION){open.invoke(live)==true&&sessionGet.invoke(live)===settings&&sessionPrivate.invoke(settings)==false},candidate.writable)
    }
}
