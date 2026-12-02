package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.Application
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.reflect.Field

/** Exact reflection resolved atomically before the native Store hook is enabled. */
internal class WorkspaceSurfaces(private val loader: ClassLoader) {
    private fun type(name:String)=Class.forName(name,false,loader)
    private fun field(owner:Class<*>,name:String,expected:Class<*>):Field=owner.getDeclaredField(name).apply{require(type==expected);isAccessible=true}
    private val str=String::class.java;private val bool=Boolean::class.javaPrimitiveType!!;private val long=Long::class.javaPrimitiveType!!
    private val bs=type("mozilla.components.browser.state.store.BrowserStore")
    private val state=type("mozilla.components.browser.state.state.BrowserState")
    private val session=type("mozilla.components.browser.state.state.SessionState")
    private val tab=type("mozilla.components.browser.state.state.TabSessionState")
    private val content=type("mozilla.components.browser.state.state.ContentState")
    private val engineState=type("mozilla.components.browser.state.state.EngineState")
    private val engine=type("mozilla.components.concept.engine.EngineSession")
    private val action=type("mozilla.components.lib.state.Action")
    private val dispatch=type("mozilla.components.lib.state.Store").getDeclaredMethod("dispatch",action)
    private val readState=type("mozilla.components.lib.state.Store").getDeclaredMethod("getState")
    private val downloads=field(state,"downloads",Map::class.java)
    private val downloadState=type("mozilla.components.browser.state.state.content.DownloadState")
    private val downloadSession=field(downloadState,"sessionId",str);private val downloadStatus=field(downloadState,"status",type("mozilla.components.browser.state.state.content.DownloadState\$Status"))
    private val terminalDownloads=listOf("COMPLETED","FAILED","CANCELLED").map{downloadStatus.type.getDeclaredField(it).get(null)}
    private val tabs=field(state,"tabs",List::class.java);private val selected=field(state,"selectedTabId",str);private val restored=field(state,"restoreComplete",bool)
    private val getId=session.getDeclaredMethod("getId");private val getContent=session.getDeclaredMethod("getContent");private val getSource=session.getDeclaredMethod("getSource")
    private val external=type("mozilla.components.browser.state.state.SessionState\$Source\$External")
    private val created=field(tab,"createdAt",long);private val accessed=field(tab,"lastAccess",long)
    private val es=field(tab,"engineState",engineState);private val live=field(engineState,"engineSession",engine);private val initializing=field(engineState,"initializing",bool)
    private val media=field(tab,"mediaSessionState",type("mozilla.components.browser.state.state.MediaSessionState"));private val lastMedia=field(tab,"lastMediaAccessState",type("mozilla.components.browser.state.state.LastMediaAccessState"));private val mediaActive=field(lastMedia.type,"mediaSessionActive",bool)
    private val privateField=field(content,"private",bool);private val url=field(content,"url",str);private val title=field(content,"title",str)
    private val busyFlags=listOf("loading","hasFormData","fullScreen","pictureInPictureEnabled").map{field(content,it,bool)}
    private val busyLists=listOf("promptRequests","permissionRequestsList","appPermissionRequestsList","recordingDevices").map{field(content,it,List::class.java)}
    private val busyObjects=mapOf("download" to "mozilla.components.browser.state.state.content.DownloadState","windowRequest" to "mozilla.components.concept.engine.window.WindowRequest","appIntent" to "mozilla.components.browser.state.state.AppIntentState").map{(n,t)->field(content,n,type(t))}
    private val app=type("org.mozilla.fenix.FenixApplication");private val components=app.getDeclaredMethod("getComponents");private val core=type("org.mozilla.fenix.components.Components").getDeclaredMethod("getCore");private val getStore=type("org.mozilla.fenix.components.Core").getDeclaredMethod("getStore")
    private val appStore=type("org.mozilla.fenix.components.Components").getDeclaredMethod("getAppStore");private val appState=type("org.mozilla.fenix.components.appstate.AppState")
    private val locked=field(appState,"isPrivateScreenLocked",bool);private val tray=field(appState,"isTabsTrayVisible",bool);private val mode=field(appState,"mode",type("org.mozilla.fenix.browser.browsingmode.BrowsingMode"))
    private val home=type("org.mozilla.fenix.HomeActivity");private val browsing=home.getDeclaredMethod("getBrowsingModeManager");private val getMode=browsing.returnType.getDeclaredMethod("getMode");private val isPrivate=mode.type.getDeclaredMethod("isPrivate")
    private val trayFragment=type("org.mozilla.fenix.tabstray.ui.TabManagementFragment")
    private val trayStore=trayFragment.getDeclaredMethod("getTabsTrayStore\$app")
    private val pageState=type("org.mozilla.fenix.tabstray.redux.state.TabsTrayState")
    private val page=field(pageState,"selectedPage",type("org.mozilla.fenix.tabstray.redux.state.Page"))
    private val normalPage=page.type.getDeclaredField("NormalTabs").get(null)
    private val privatePage=page.type.getDeclaredField("PrivateTabs").get(null)
    private val browserDirection=type("org.mozilla.fenix.BrowserDirection")
    private val globalDirection=browserDirection.getDeclaredField("FromGlobal").get(null)
    private val openBrowser=home.getDeclaredMethod("openToBrowser",browserDirection,str)
    private val selectAction=type("mozilla.components.browser.state.action.TabListAction\$SelectTabAction").getDeclaredConstructor(str)
    private val removeAction=type("mozilla.components.browser.state.action.TabListAction\$RemoveTabAction");private val removeId=field(removeAction,"tabId",str)
    private val removeMany=type("mozilla.components.browser.state.action.TabListAction\$RemoveTabsAction");private val manyIds=field(removeMany,"tabIds",List::class.java);private val manyConstructor=removeMany.getDeclaredConstructor(List::class.java,Set::class.java)
    private val removeAll=type("mozilla.components.browser.state.action.TabListAction\$RemoveAllTabsAction");private val recoverable=field(removeAll,"recoverable",bool)
    private val removeNormal=type("mozilla.components.browser.state.action.TabListAction\$RemoveAllNormalTabsAction")
    private val removePrivate=type("mozilla.components.browser.state.action.TabListAction\$RemoveAllPrivateTabsAction")
    private val addAction=type("mozilla.components.browser.state.action.TabListAction\$AddTabAction");private val addedTab=field(addAction,"tab",tab)
    private val suspendAction=type("mozilla.components.browser.state.action.EngineAction\$SuspendEngineSessionAction").getDeclaredConstructor(str)
    private val addType=type("mozilla.components.feature.tabs.TabsUseCases\$AddNewTabUseCase");private val addConstructor=addType.getDeclaredConstructor(bs)
    private val add=addType.getDeclaredMethod("invoke\$default",addType,str,bool,bool,str,type("mozilla.components.concept.engine.EngineSession\$LoadUrlFlags"),str,str,engine,type("mozilla.components.browser.state.state.SessionState\$Source"),bool,str,Map::class.java,str,Int::class.javaPrimitiveType)
    val links=LinkSurfaces(loader)
    data class View(val tabs:List<WorkspaceTab>,val restored:Boolean,val selected:String?)
    data class Access(val privateMode:Boolean,val locked:Boolean,val tray:Boolean)
    fun store(a:Application):Any= getStore.invoke(core.invoke(components.invoke(a))) ?: error("store missing")
    fun appStoreOf(a:Application):Any=appStore.invoke(components.invoke(a)) ?: error("app store missing")
    fun trayStoreOf(fragment:Any):Any?=if(trayFragment.isInstance(fragment))trayStore.invoke(fragment)else null
    fun isStore(value:Any?)=bs.isInstance(value)
    fun access(a:Activity):Access? {
        if(!home.isInstance(a)||a.isFinishing||a.isDestroyed)return null
        val s=readState.invoke(appStore.invoke(components.invoke(a.application))) ?: return null
        val appMode=isPrivate.invoke(mode.get(s)) as Boolean;val activityMode=isPrivate.invoke(getMode.invoke(browsing.invoke(a))) as Boolean
        if(appMode!=activityMode)return null
        return Access(activityMode,locked.getBoolean(s),tray.getBoolean(s))
    }
    fun trayAccess(a:Activity,fragment:Any):Access? {
        val current=access(a) ?: return null
        if(!current.tray||!trayFragment.isInstance(fragment))return null
        val st=readState.invoke(trayStore.invoke(fragment)) ?: return null
        val currentPage=page.get(st)
        return current.takeIf{if(it.privateMode)currentPage===privatePage&&!it.locked else currentPage===normalPage}
    }
    private fun readTab(t:Any,selectedId:String?,privateContent:Boolean=false,transferring:Set<String> = emptySet()):WorkspaceTab {
        require(tab.isInstance(t));val c=getContent.invoke(t) ?: error("content")
        val e=es.get(t) ?: error("engine state")
        val busy=getId.invoke(t) in transferring||busyFlags.any{it.getBoolean(c)}||busyLists.any{(it.get(c) as List<*>).isNotEmpty()}||busyObjects.any{it.get(c)!=null}||media.get(t)!=null||mediaActive.getBoolean(lastMedia.get(t))||initializing.getBoolean(e)
        val secret=privateField.getBoolean(c)
        return WorkspaceTab(TabKey(getId.invoke(t) as String,created.getLong(t)),secret,!external.isInstance(getSource.invoke(t)),if(!secret||privateContent)url.get(c) as String else "",if(!secret||privateContent)title.get(c) as String else "",accessed.getLong(t),getId.invoke(t)==selectedId,busy,live.get(e)==null)
    }
    fun view(s:Any,privateContent:Boolean=false):View {
        require(isStore(s));val st=readState.invoke(s) ?: error("state missing");val id=selected.get(st) as? String
        val nativeTabs=tabs.get(st) as List<*>;require(nativeTabs.size<=4096)
        val transferring=(downloads.get(st) as Map<*,*>).values.mapNotNull{d->if(d!=null&&downloadState.isInstance(d)&&terminalDownloads.none{it===downloadStatus.get(d)})downloadSession.get(d) as? String else null}.toSet()
        return View(nativeTabs.map{readTab(requireNotNull(it),id,privateContent,transferring)},restored.getBoolean(st),id)
    }
    data class SelectedEngine(val engine:Any,val writable:Boolean)
    fun selectedEngine(a:Activity):SelectedEngine? {
        val access=access(a)?:return null
        if(access.privateMode||access.locked||access.tray)return null
        val st=readState.invoke(store(a.application))?:return null
        if(!restored.getBoolean(st))return null
        val id=selected.get(st) as? String?:return null
        val rows=tabs.get(st) as List<*>;if(rows.size>4096)return null
        val t=rows.singleOrNull{it!=null&&tab.isInstance(it)&&getId.invoke(it)==id}?:return null
        val c=getContent.invoke(t)?:return null
        if(privateField.getBoolean(c)||external.isInstance(getSource.invoke(t)))return null
        val e=es.get(t)?:return null;if(initializing.getBoolean(e))return null
        val native=live.get(e)?:return null
        val transferring=(downloads.get(st) as Map<*,*>).values.any{d->d!=null&&downloadState.isInstance(d)&&terminalDownloads.none{it===downloadStatus.get(d)}&&downloadSession.get(d)==id}
        val busy=transferring||busyFlags.any{it.getBoolean(c)}||busyLists.any{(it.get(c) as List<*>).isNotEmpty()}||busyObjects.any{it.get(c)!=null}||media.get(t)!=null||mediaActive.getBoolean(lastMedia.get(t))
        return SelectedEngine(native,!busy)
    }
    fun isRestored(s:Any):Boolean=restored.getBoolean(readState.invoke(s))
    fun created(action:Any,privateContent:Boolean=false):WorkspaceTab?=if(addAction.isInstance(action))readTab(addedTab.get(action),null,privateContent)else null
    fun keyForEngine(s:Any,e:Any):TabKey? {
        val st=readState.invoke(s) ?: return null
        val nativeTabs=tabs.get(st) as List<*>;if(nativeTabs.size>4096)return null
        val t=nativeTabs.singleOrNull{it!=null&&live.get(es.get(it))===e} ?: return null
        return TabKey(getId.invoke(t) as String,created.getLong(t))
    }
    fun showBrowser(a:Activity){openBrowser.invoke(a,globalDirection,null)}
    /** A destructive privacy purge is not defeated by module pin protection. */
    fun closingIds(action:Any,view:View):Set<String>?=when {
        removeAction.isInstance(action)->setOf(removeId.get(action) as String)
        removeMany.isInstance(action)->(manyIds.get(action) as List<*>).map{it as String}.toSet()
        removeNormal.isInstance(action)->view.tabs.filterNot{it.privateTab}.map{it.key.id}.toSet()
        removePrivate.isInstance(action)->emptySet()
        removeAll.isInstance(action)->if(recoverable.getBoolean(action))view.tabs.filterNot{it.privateTab}.map{it.key.id}.toSet()else emptySet()
        else->null
    }
    fun relevant(action:Any)=action.javaClass.name.startsWith("mozilla.components.browser.state.action.TabListAction\$")||action.javaClass.name=="mozilla.components.browser.state.action.RestoreCompleteAction"
    fun privacyPurge(action:Any)=removeAll.isInstance(action)&&!recoverable.getBoolean(action)
    fun historyPurge(action:Any)=action.javaClass.name.startsWith("mozilla.components.browser.state.action.RecentlyClosedAction\$Remove")
    fun select(s:Any,key:TabKey){dispatch.invoke(s,selectAction.newInstance(key.id))}
    fun close(s:Any,keys:List<TabKey>){if(keys.isNotEmpty())dispatch.invoke(s,manyConstructor.newInstance(keys.map{it.id},emptySet<String>()))}
    fun suspend(s:Any,key:TabKey){dispatch.invoke(s,suspendAction.newInstance(key.id))}
    /** DEX tests mask bit 0x2 for selectTab: clear it so snapshot restore stays in background. */
    fun open(s:Any,url:String,privateMode:Boolean,select:Boolean):String=add.invoke(null,addConstructor.newInstance(s),url,select,true,null,null,null,null,null,null,privateMode,null,null,null,130044) as String
}
