package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.Application
import android.view.Menu
import android.view.View
import android.os.Handler
import android.os.Looper
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.reflect.Proxy
import java.lang.reflect.Field
import java.util.concurrent.ConcurrentHashMap

/** The supplied APK is admitted before construction. Exact named fields/methods only. */
internal class ExtensionSurfaces(private val loader:ClassLoader) {
    private fun type(n:String)=Class.forName(n,false,loader)
    private fun f(c:Class<*>,n:String,t:Class<*>):Field=c.getDeclaredField(n).apply{require(type==t);isAccessible=true}
    private fun m(c:Class<*>,n:String,t:Class<*>,vararg args:Class<*>)=c.getDeclaredMethod(n,*args).apply{require(returnType==t);isAccessible=true}
    private val str=String::class.java;private val bool=Boolean::class.javaPrimitiveType!!;private val int=Int::class.javaPrimitiveType!!
    private val fragment=type("androidx.fragment.app.Fragment")
    private val addonsFragment=type("org.mozilla.fenix.addons.AddonsManagementFragment")
    private val home=type("org.mozilla.fenix.HomeActivity")
    private val fragmentActivity=m(fragment,"getActivity",type("androidx.fragment.app.FragmentActivity"))
    private val fragmentState=f(fragment,"mState",int);private val fragmentView=f(fragment,"mView",View::class.java);private val fragmentAdded=f(fragment,"mAdded",bool)
    private val toolbarType=type("androidx.appcompat.widget.Toolbar");private val toolbar=f(home,"navigationToolbar",toolbarType);private val toolbarMenu=m(toolbarType,"getMenu",Menu::class.java)
    private val componentsType=type("org.mozilla.fenix.components.Components")
    private val components=m(type("org.mozilla.fenix.FenixApplication"),"getComponents",componentsType)
    private val coreType=type("org.mozilla.fenix.components.Core");private val core=m(componentsType,"getCore",coreType)
    private val storeType=type("mozilla.components.browser.state.store.BrowserStore")
    private val store=m(coreType,"getStore",storeType)
    private val appStore=m(componentsType,"getAppStore",type("org.mozilla.fenix.components.AppStore"))
    private val readState=m(type("mozilla.components.lib.state.Store"),"getState",type("mozilla.components.lib.state.State"))
    private val appState=type("org.mozilla.fenix.components.appstate.AppState");private val modeType=type("org.mozilla.fenix.browser.browsingmode.BrowsingMode")
    private val locked=f(appState,"isPrivateScreenLocked",bool);private val mode=f(appState,"mode",modeType);private val privateMode=m(modeType,"isPrivate",bool)
    private val browsing=m(home,"getBrowsingModeManager",type("org.mozilla.fenix.browser.browsingmode.BrowsingModeManager"));private val currentMode=m(browsing.returnType,"getMode",modeType)
    private val engine=m(coreType,"getEngine",type("mozilla.components.concept.engine.Engine"))
    private val runtimeType=type("org.mozilla.geckoview.GeckoRuntime");private val runtime=f(type("mozilla.components.browser.engine.gecko.GeckoEngine"),"runtime",runtimeType)
    private val controllerType=type("org.mozilla.geckoview.WebExtensionController")
    private val controller=m(runtimeType,"getWebExtensionController",controllerType)
    private val result=type("org.mozilla.geckoview.GeckoResult");private val consumer=type("org.mozilla.geckoview.GeckoResult\$Consumer")
    private val accept=m(result,"accept",result,consumer,consumer)
    private val native=type("org.mozilla.geckoview.WebExtension");private val metadata=type("org.mozilla.geckoview.WebExtension\$MetaData")
    private val list=m(controllerType,"list",result);private val enable=m(controllerType,"enable",result,native,int);private val disable=m(controllerType,"disable",result,native,int)
    private val id=f(native,"id",str);private val builtIn=f(native,"isBuiltIn",bool);private val meta=f(native,"metaData",metadata)
    private val name=f(metadata,"name",str);private val version=f(metadata,"version",str);private val signed=f(metadata,"signedState",int)
    private val enabled=f(metadata,"enabled",bool);private val allowed=f(metadata,"allowedInPrivateBrowsing",bool);private val temporary=f(metadata,"temporary",bool)
    private val flags=f(metadata,"disabledFlags",int);private val blocklist=f(metadata,"blocklistState",int);private val updated=f(metadata,"updateDate",str)
    private val permissionFields=listOf("requiredPermissions","requiredOrigins","optionalPermissions","optionalOrigins","grantedOptionalPermissions","grantedOptionalOrigins","requiredDataCollectionPermissions","optionalDataCollectionPermissions","grantedOptionalDataCollectionPermissions").associateWith{f(metadata,it,Array<String>::class.java)}
    val userFlag=f(type("org.mozilla.geckoview.WebExtension\$DisabledFlags"),"USER",int).getInt(null).also{require(it>0&&it and (it-1)==0)}
    private val source=type("mozilla.components.concept.engine.webextension.EnableSource");private val userSource=f(source,"id",Byte::class.javaPrimitiveType!!).getByte(f(source,"USER",source).get(null)).toInt()
    private val state=type("mozilla.components.browser.state.state.BrowserState");private val extensions=f(state,"extensions",Map::class.java)
    private val prompt=f(state,"webExtensionPromptRequest",type("mozilla.components.browser.state.state.extension.WebExtensionPromptRequest"))
    private val processDisabled=f(state,"extensionsProcessDisabled",bool)
    private val extensionState=type("mozilla.components.browser.state.state.WebExtensionState");private val stateId=f(extensionState,"id",str);private val stateEnabled=f(extensionState,"enabled",bool);private val stateAllowed=f(extensionState,"allowedInPrivateBrowsing",bool)
    private val support=type("mozilla.components.support.webextensions.WebExtensionSupport");private val installed=f(support,"installedExtensions",ConcurrentHashMap::class.java)
    private val geckoExtension=type("mozilla.components.browser.engine.gecko.webextension.GeckoWebExtension");private val nativeObject=f(geckoExtension,"nativeExtension",native)
    private val adapterType=type("mozilla.components.feature.addons.ui.AddonsManagerAdapter")
    private val adapter=f(addonsFragment,"adapter",adapterType);private val addonMap=f(adapterType,"addonsMap",LinkedHashMap::class.java)
    private val delegate=f(adapterType,"addonsManagerDelegate",type("mozilla.components.feature.addons.ui.AddonsManagerAdapterDelegate"))
    private val management=type("org.mozilla.fenix.addons.AddonsManagementView");private val addon=type("mozilla.components.feature.addons.Addon")
    private val addonId=f(addon,"id",str);private val addonState=f(addon,"installedState",type("mozilla.components.feature.addons.Addon\$InstalledState"))
    private val addonVersion=f(addonState.type,"version",str);private val addonEnabled=f(addonState.type,"enabled",bool);private val addonAllowed=f(addonState.type,"allowedInPrivateBrowsing",bool)
    private val addonClick=m(management,"onAddonItemClicked",Void.TYPE,addon)
    private val managerType=type("mozilla.components.feature.addons.AddonManager")
    private val manager=m(componentsType,"getAddonManager",managerType)
    private val pending=f(managerType,"pendingAddonActions",Set::class.java)
    private val toInstalled=m(managerType,"toInstalledState",addonState.type,type("mozilla.components.concept.engine.webextension.WebExtension"))
    private val addonMaps=listOf("translatableName","translatableDescription","translatableSummary").map{f(addon,it,Map::class.java)}
    private val bitmap=android.graphics.Bitmap::class.java;private val icon=f(addon,"icon",bitmap)
    private val copyAddon=m(addon,"copy\$default",addon,addon,LinkedHashMap::class.java,LinkedHashMap::class.java,LinkedHashMap::class.java,bitmap,addonState.type,int)
    private val updateAddon=m(adapterType,"updateAddon",Void.TYPE,addon)
    private val originalAddons=f(addonsFragment,"addons",List::class.java)
    private val handler=Handler(Looper.getMainLooper())
    data class Live(val info:ExtensionInfo,val native:Any)
    fun isFragment(value:Any?)=addonsFragment.isInstance(value)
    fun activity(value:Any):Activity? {
        if(!isFragment(value)||!fragmentAdded.getBoolean(value)||fragmentState.getInt(value)!=7||fragmentView.get(value)==null)return null
        return (fragmentActivity.invoke(value) as? Activity)?.takeIf{normal(it)}
    }
    fun menu(a:Activity)=toolbarMenu.invoke(toolbar.get(a)) as Menu
    private fun components(a:Application)=components.invoke(a) ?: error("components")
    private fun browserState(a:Activity)=readState.invoke(store.invoke(core.invoke(components(a.application)))) ?: error("state")
    private fun normal(a:Activity):Boolean {
        if(!home.isInstance(a)||a.isFinishing||a.isDestroyed)return false
        val st=readState.invoke(appStore.invoke(components(a.application))) ?: return false
        return !locked.getBoolean(st)&&privateMode.invoke(mode.get(st))==false&&privateMode.invoke(currentMode.invoke(browsing.invoke(a)))==false
    }
    fun ready(a:Activity):Boolean { if(!normal(a))return false;val s=browserState(a);return prompt.get(s)==null&&!processDisabled.getBoolean(s)&&(pending.get(manager.invoke(components(a.application))) as Set<*>).isEmpty() }
    private fun controller(a:Activity)=controller.invoke(runtime.get(engine.invoke(core.invoke(components(a.application))))) ?: error("controller")
    private fun record(value:Any):ExtensionInfo {
        require(native.isInstance(value));val data=meta.get(value) ?: error("metadata");val key=ExtensionKey(id.get(value) as String,version.get(data) as String,signed.getInt(data))
        val perms=permissionFields.mapNotNull{(k,field)->(field.get(data) as? Array<*>)?.let{v->require(v.size<=1024);k to v.map{it as String}.sorted()}}.toMap()
        fun clean(value:String,limit:Int)=value.filterNot{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()}.take(limit)
        return ExtensionInfo(key,(name.get(data) as? String)?.let{clean(it,512)}?.takeIf{it.isNotBlank()} ?: key.id,enabled.getBoolean(data),allowed.getBoolean(data),builtIn.getBoolean(value),temporary.getBoolean(data),flags.getInt(data),blocklist.getInt(data),clean((updated.get(data) as? String).orEmpty(),256),perms)
    }
    private fun observe(value:Any?,done:(Any?)->Unit,failed:()->Unit) {
        require(result.isInstance(value))
        val once=ExtensionCallbackLatch()
        fun callback(block:(Any?)->Unit):Any {
            return Proxy.newProxyInstance(loader,arrayOf(consumer)){p,method,args->
                when(method.name){
                    "accept"->{val arg=args?.getOrNull(0);if(once.accept())handler.post{block(arg)};null}
                    "hashCode"->System.identityHashCode(p)
                    "equals"->p===args?.getOrNull(0)
                    "toString"->"IceravenX extension callback"
                    else->error("callback")
                }
            }
        }
        accept.invoke(value,callback(done),callback{failed()})
    }
    fun inventory(a:Activity,done:(List<Live>)->Unit,failed:()->Unit) {
        require(ready(a));observe(list.invoke(controller(a)),{raw->
            val data=try{val values=raw as List<*>;require(values.size<=1024);var units=0L;values.map{v->requireNotNull(v);val info=record(v);units+=info.permissions.values.sumOf{a->a.sumOf{it.length.toLong()}};require(units<=2_000_000);Live(info,v)}.also{require(it.map{x->x.info.key.id}.distinct().size==it.size)}}catch(_:Exception){failed();return@observe}catch(_:LinkageError){failed();return@observe};done(data)
        },failed)
    }
    fun mirrored(a:Activity,info:ExtensionInfo):Boolean {
        if(!ready(a))return false
        val browser=(extensions.get(browserState(a)) as Map<*,*>)[info.key.id] ?: return false
        val wrapper=(installed.get(null) as Map<*,*>)[info.key.id] ?: return false
        if(!extensionState.isInstance(browser)||!geckoExtension.isInstance(wrapper))return false
        val current=record(nativeObject.get(wrapper) ?: return false)
        return stateId.get(browser)==info.key.id&&stateEnabled.getBoolean(browser)==info.enabled&&stateAllowed.getBoolean(browser)==info.privateAllowed&&current==info
    }
    fun change(a:Activity,live:Live,desired:Boolean,done:(ExtensionInfo)->Unit,failed:()->Unit) {
        require(ready(a)&&live.info.enabled!=desired&&live.info.canChange(desired,userFlag)&&mirrored(a,live.info))
        val method=if(desired)enable else disable
        observe(method.invoke(controller(a),live.native,userSource),{raw->
            val fresh=try{record(requireNotNull(raw))}catch(_:Exception){failed();return@observe}catch(_:LinkageError){failed();return@observe};done(fresh)
        },failed)
    }
    private fun stockRows(fragment:Any,info:ExtensionInfo):Pair<Any,List<*>>? {
        val currentAdapter=adapter.get(fragment) ?: return null
        val original=originalAddons.get(fragment) as? List<*> ?: return null
        val originals=original.filter{addon.isInstance(it)&&addonId.get(it)==info.key.id}
        if(originals.size!=1)return null
        val visible=(addonMap.get(currentAdapter) as Map<*,*>).values.filter{addon.isInstance(it)&&addonId.get(it)==info.key.id}
        if(visible.size>1)return null
        return currentAdapter to (originals+visible)
    }
    private fun matchesStock(item:Any?,info:ExtensionInfo):Boolean {
        val s=addonState.get(item) ?: return false
        return addonVersion.get(s)==info.key.version&&addonEnabled.getBoolean(s)==info.enabled&&addonAllowed.getBoolean(s)==info.privateAllowed
    }
    fun stockMatches(fragment:Any,info:ExtensionInfo):Boolean = stockRows(fragment,info)?.second?.all{matchesStock(it,info)}==true
    /** Reuse only the exact installed stock row's already-loaded bitmap; never fetch an icon. */
    fun stockIcon(fragment:Any,info:ExtensionInfo):android.graphics.Bitmap? {
        if(activity(fragment)==null||!stockMatches(fragment,info))return null
        val row=stockRows(fragment,info)?.second?.firstOrNull() ?: return null
        return (icon.get(row) as? android.graphics.Bitmap)?.takeIf{!it.isRecycled&&it.width in 1..512&&it.height in 1..512}
    }
    /** Use the embedder's own InstalledState conversion and adapter update. Do not mutate its Gecko caches. */
    fun syncStock(fragment:Any,info:ExtensionInfo):Boolean {
        val a=activity(fragment) ?: return false;if(!mirrored(a,info))return false
        val (currentAdapter,rows)=stockRows(fragment,info) ?: return false
        val original=(originalAddons.get(fragment) as List<*>)
        val wrapper=(installed.get(null) as Map<*,*>)[info.key.id] ?: return false
        val converted=toInstalled.invoke(manager.invoke(components(a.application)),wrapper) ?: return false
        if(addonVersion.get(converted)!=info.key.version||addonEnabled.getBoolean(converted)!=info.enabled||addonAllowed.getBoolean(converted)!=info.privateAllowed)return false
        fun copy(item:Any):Any {
            val maps=addonMaps.map{LinkedHashMap(it.get(item) as Map<*,*>)}
            return copyAddon.invoke(null,item,maps[0],maps[1],maps[2],icon.get(item),converted,0) ?: error("copy")
        }
        val refreshed=original.map{if(addon.isInstance(it)&&addonId.get(it)==info.key.id)copy(it!!)else it}
        // updateAddon would insert an absent filtered row, so only refresh it if already visible.
        if(rows.size==2)updateAddon.invoke(currentAdapter,copy(requireNotNull(rows[1])))
        originalAddons.set(fragment,refreshed)
        return stockMatches(fragment,info)
    }
    /** Existing add-on adapter delegate preserves native navigation, prompts and private controls. */
    fun openDetails(fragment:Any,info:ExtensionInfo):Boolean {
        val a=activity(fragment) ?: return false;if(!info.manageable||!mirrored(a,info))return false
        val currentAdapter=adapter.get(fragment) ?: return false;val nativeDelegate=delegate.get(currentAdapter) ?: return false
        if(!management.isInstance(nativeDelegate))return false
        val item=stockRows(fragment,info)?.second?.firstOrNull() ?: return false
        if(!stockMatches(fragment,info))return false
        addonClick.invoke(nativeDelegate,item);return true
    }
}
