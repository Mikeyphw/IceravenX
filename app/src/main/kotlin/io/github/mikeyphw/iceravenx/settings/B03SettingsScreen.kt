package io.github.mikeyphw.iceravenx.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*
import io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.TransferPage
import io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.RuleFilter
import io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.QueueFilter
import io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.QueueAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable private fun B03Flag(label:String,value:Boolean,change:(Boolean)->Unit)=IcxToggleRow(label,"",value,true,change)
@Composable private fun B03Field(value:String,change:(String)->Unit,label:String,limit:Int=512){
    OutlinedTextField(value,{change(it.take(limit))},label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth())
}
private fun readWebHandoff(context:Context,kind:WebHandoffKind):WebHandoff {
    val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip=clipboard.primaryClip ?: error("Clipboard unavailable")
    require(clip.itemCount==1 && clip.description.hasMimeType("text/plain"))
    val text=clip.getItemAt(0).text ?: error("Plain text required")
    require(text.length<=32000)
    return WebHandoff.decode(text.toString(),kind)
}
private data class B03Review(val base:Config,val next:B03Settings,val title:String,val description:String,val clear:Boolean=false,val safeMode:Boolean=false,val bound:LinkApp?=null)
private data class BatchReview(val base:Config,val request:BatchTransferRequest)
private data class QueueReview(val record:TransferRecord,val action:QueueAction)

@Composable internal fun B03SettingsScreen(controller:SettingsController,c:Config,visible:Boolean){
    val ctx=LocalContext.current;val focus=LocalFocusManager.current;val profile=c.b03.current
    var page by remember{mutableStateOf(TransferPage.PROFILES)}
    var notice by remember{mutableStateOf("")}
    var newProfile by remember{mutableStateOf("")}
    var editorOpen by remember{mutableStateOf(false)}
    var editingRoute by remember{mutableStateOf<NavigationRule?>(null)}
    var editingDownload by remember{mutableStateOf<DownloadRule?>(null)}
    var downloadMode by remember{mutableStateOf(false)}
    var routeQuery by remember{mutableStateOf("")};var downloadQuery by remember{mutableStateOf("")}
    var routeFilter by remember{mutableStateOf(RuleFilter.ALL)};var downloadFilter by remember{mutableStateOf(RuleFilter.ALL)}
    var scheme by remember{mutableStateOf("https")};var host by remember{mutableStateOf("")};var path by remember{mutableStateOf("")};var port by remember{mutableStateOf("")};var subdomains by remember{mutableStateOf(false)}
    var priority by remember{mutableStateOf("0")};var navigation by remember{mutableStateOf(NavigationAction.BROWSER)};var destination by remember{mutableStateOf(DownloadDestination.ASK)}
    var argument by remember{mutableStateOf("")};var confirm by remember{mutableStateOf(true)}
    var mime by remember{mutableStateOf("")};var extension by remember{mutableStateOf("")};var directory by remember{mutableStateOf("IceravenX")};var max by remember{mutableStateOf("0")};var delay by remember{mutableStateOf("0")};var wifi by remember{mutableStateOf(false)}
    var app by remember{mutableStateOf<LinkApp?>(null)};var sample by remember{mutableStateOf("")};var found by remember{mutableStateOf<List<ExternalRouteHandler>>(emptyList())};var packageInput by remember{mutableStateOf("")};var handlerQuery by remember{mutableStateOf("")}
    var backup by remember{mutableStateOf("")};var pending by remember{mutableStateOf<B03Review?>(null)};var restore by remember{mutableStateOf<Config?>(null)}
    var simUrl by remember{mutableStateOf("")};var simMime by remember{mutableStateOf("")};var simName by remember{mutableStateOf("")}
    var simPrivate by remember{mutableStateOf(false)};var simRedirect by remember{mutableStateOf(false)};var simGesture by remember{mutableStateOf(true)};var simBytes by remember{mutableStateOf("")}
    var simResult by remember(c,simUrl,simMime,simName,simPrivate,simRedirect,simGesture,simBytes){mutableStateOf<Pair<NavigationDecision,DownloadDecision>?>(null)}
    fun select(s:UrlSelector){scheme=s.scheme;host=s.host.orEmpty();subdomains=s.subdomains;port=s.port?.toString().orEmpty();path=s.path.orEmpty()}
    fun selector()=UrlSelector(scheme,host.ifEmpty{null},subdomains,port.ifEmpty{null}?.toInt(),path.ifEmpty{null})
    fun clear(){editingRoute=null;editingDownload=null;scheme="https";host="";path="";port="";subdomains=false;priority="0";navigation=NavigationAction.BROWSER;destination=DownloadDestination.ASK;argument="";confirm=true;app=null;mime="";extension="";directory="IceravenX";max="0";delay="0";wifi=false;found=emptyList();sample="";packageInput="";handlerQuery=""}
    fun move(target:TransferPage){focus.clearFocus(force=true);page=target;pending=null;restore=null}
    fun write(change:(B03Settings)->B03Settings):Boolean{
        val ok=visible&&controller.update{old->require(old==c);old.edit(b03=change(old.b03))};notice=if(ok)"Settings updated." else "Settings changed or write refused. Review again.";return ok
    }
    fun review(next:B03Settings,title:String,description:String,clear:Boolean=false,safe:Boolean=false,bound:LinkApp?=null){pending=B03Review(c,next,title,description,clear,safe,bound)}
    fun editRoute(r:NavigationRule){clear();downloadMode=false;editingRoute=r;select(r.selector);priority=r.priority.toString();navigation=r.action;argument=r.argument;app=r.app;confirm=r.confirm;editorOpen=true}
    fun editDownload(r:DownloadRule){clear();downloadMode=true;editingDownload=r;select(r.selector);priority=r.priority.toString();destination=r.destination;mime=r.mimePrefix;extension=r.extension;directory=r.directory;max=r.maxBytes.toString();delay=r.delayMinutes.toString();wifi=r.wifiOnly;app=r.app;editorOpen=true}
    LaunchedEffect(c.b03.selected){clear();editorOpen=false}
    LaunchedEffect(c.revision,visible){pending=null;restore=null;simResult=null}
    BackHandler(enabled=visible&&page!=TransferPage.PROFILES){
        move(TransferPage.PROFILES)
    }
    val routes=RoutingPresentation.routeRows(profile);val downloads=RoutingPresentation.downloadRows(profile)
    IcxHeading("Downloads & URL routing")
    IcxNotice(c.b03.selected,"${routes.size} navigation rules · ${downloads.size} download rules · ${routes.count{it.conflict}+downloads.count{it.conflict}} conflicts. Rules are independent of feature activation.")
    IcxEditorTabs(TransferPage.entries,page,{it.label},::move)
    if(notice.isNotEmpty())Text(notice,style=MaterialTheme.typography.bodyMedium)
    when(page){
        TransferPage.PROFILES->{
            IcxHeading("Profiles")
            Text("Downloads containing a browser response, private links and obvious signed/query URLs remain native. External handoff never copies browser credentials.")
            IcxEditorTabs(c.b03.profiles.keys.sorted(),c.b03.selected,{it}){name->if(write{it.copy(selected=name)}){clear();editorOpen=false}}
            B03Field(newProfile,{newProfile=it},"Copy profile as",32)
            OutlinedButton(onClick={try{require(newProfile !in c.b03.profiles);if(write{B03Settings(newProfile,it.profiles+(newProfile to it.current))})newProfile=""}catch(_:Exception){notice="Invalid or duplicate profile name."}},enabled=newProfile.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Copy profile")}
            OutlinedButton(onClick={try{val remaining=c.b03.profiles-c.b03.selected;review(B03Settings(remaining.keys.sorted().first(),remaining),"Delete profile?","Removes only ${c.b03.selected}; queued files remain.",clear=true)}catch(_:Exception){notice="Profile deletion refused."}},enabled=c.b03.profiles.size>1,modifier=Modifier.fillMaxWidth()){Text("Delete profile")}
            IcxDestinationCard("Routing rules","${routes.size} navigation rules") { move(TransferPage.ROUTES) }
            IcxDestinationCard("Download rules","${downloads.size} download rules") { move(TransferPage.DOWNLOADS) }
            IcxDestinationCard("Managed downloads","Inspect progress, review batch requests and manage owned files") { move(TransferPage.QUEUE) }
        }
        TransferPage.ROUTES,TransferPage.DOWNLOADS->{
            val isDownload=page==TransferPage.DOWNLOADS
            val currentRows=if(isDownload)downloads else routes
            val editingHere=editorOpen&&downloadMode==isDownload
            if(!editingHere){
                IcxHeading(if(isDownload)"Download rules" else "Routing rules")
                if(editorOpen)IcxNotice("Another editor has a draft","Return to its rule page to review or discard before starting another rule.")
                Button(onClick={clear();downloadMode=isDownload;editorOpen=true},enabled=!editorOpen,modifier=Modifier.fillMaxWidth()){Text("New ${if(isDownload)"download" else "routing"} rule")}
                IcxSearch(if(isDownload)downloadQuery else routeQuery,{if(isDownload)downloadQuery=it else routeQuery=it},"Search rules")
                IcxEditorTabs(listOf(RuleFilter.ALL,RuleFilter.CONFLICTS),if(isDownload)downloadFilter else routeFilter,{it.label}){if(isDownload)downloadFilter=it else routeFilter=it}
                val shown=RoutingPresentation.filter(currentRows,if(isDownload)downloadQuery else routeQuery,if(isDownload)downloadFilter else routeFilter)
                Text("${shown.size} of ${currentRows.size} rules")
                if(shown.isEmpty())IcxNotice("No matching rules","Create a rule or change the filters.")
                shown.forEach{row->IcxRuleCard(row,onEdit={if(!editorOpen){if(isDownload)editDownload(profile.downloads.first{it.id==row.id})else editRoute(profile.routes.first{it.id==row.id})}else notice="Discard or finish the other draft first."},onRemove={
                    val next=if(isDownload)profile.copy(downloads=profile.downloads.filterNot{it.id==row.id})else profile.copy(routes=profile.routes.filterNot{it.id==row.id})
                    review(c.b03.edit(next),"Remove rule?",row.scope+"\n"+row.title)
                })}
            }else{
                IcxHeading(if(editingRoute!=null||editingDownload!=null)"Edit rule" else "New rule")
                Text("1 · URL match",style=MaterialTheme.typography.titleMedium)
                B03Field(scheme,{scheme=it},"Scheme (https, http or explicit custom scheme)",32)
                B03Field(host,{host=it},"Exact host (empty for custom scheme)",253);B03Flag("Include subdomains",subdomains){subdomains=it}
                B03Field(path,{path=it},"Path prefix (segment boundary)");B03Field(port,{port=it},"Port (optional)",5);B03Field(priority,{priority=it},"Priority −10000 to 10000",6)
                Text("2 · Action & constraints",style=MaterialTheme.typography.titleMedium)
                if(downloadMode){
                    IcxEditorTabs(DownloadDestination.entries,destination,RoutingPresentation::words){destination=it;app=null;found=emptyList()}
                    B03Field(mime,{mime=it;found=emptyList()},"MIME (e.g. video/*)",120);B03Field(extension,{extension=it},"Extension without dot",16)
                    B03Field(directory,{directory=it},"Managed directory",120);B03Field(max,{max=it},"Maximum bytes (0 = unlimited)",16);B03Field(delay,{delay=it},"Delay minutes",5);B03Flag("Wi-Fi only",wifi){wifi=it}
                    if(destination !in setOf(DownloadDestination.MANAGED,DownloadDestination.ASK))Text("External and stock destinations cannot enforce queue size, delay or Wi-Fi limits; incompatible rules will be refused.",style=MaterialTheme.typography.bodySmall)
                }else{
                    IcxEditorTabs(NavigationAction.entries,navigation,RoutingPresentation::words){navigation=it;app=null;argument="";found=emptyList();if(it in setOf(NavigationAction.EXTERNAL,NavigationAction.DOWNLOAD,NavigationAction.PRIVATE_TAB))confirm=true}
                    if(navigation in setOf(NavigationAction.REWRITE,NavigationAction.WORKSPACE))B03Field(argument,{argument=it},if(navigation==NavigationAction.REWRITE)"Exact HTTPS replacement" else "Exact native workspace name",8192)
                    val mandatory=navigation in setOf(NavigationAction.EXTERNAL,NavigationAction.DOWNLOAD,NavigationAction.PRIVATE_TAB)
                    IcxToggleRow("Require confirmation",if(mandatory)"Required by this action" else "Review before applying the route",confirm,!mandatory){confirm=it}
                }
                val needsApp=if(downloadMode)destination in setOf(DownloadDestination.EXTERNAL,DownloadDestination.XDM,DownloadDestination.TERMUX) else navigation==NavigationAction.EXTERNAL
                if(needsApp){
                    Text("3 · Signed destination",style=MaterialTheme.typography.titleMedium)
                    B03Field(sample,{sample=it;found=emptyList();handlerQuery=""},"Representative URL for handler discovery",8192)
                    OutlinedButton(onClick={try{found=ExternalRoutes.discover(ctx,sample,mime.ifEmpty{null},downloadMode);notice="${found.size} eligible components"}catch(_:Exception){found=emptyList();notice="Handler discovery refused."}},modifier=Modifier.fillMaxWidth()){Text("Discover handlers")}
                    if(found.isNotEmpty())IcxSearch(handlerQuery,{handlerQuery=it},"Filter handlers")
                    val handlers=found.distinctBy{it.app}.filter{RoutingPresentation.matches(handlerQuery,it.label,it.app.pkg)}
                    if(found.isNotEmpty()&&handlers.isEmpty())Text("No matching handler")
                    handlers.forEach{h->FilterChip(selected=app==h.app,onClick={app=h.app},label={Text("${h.label} · ${h.app.pkg}")},modifier=Modifier.fillMaxWidth().heightIn(min=UiMetrics.TOUCH.dp))}
                    B03Field(packageInput,{packageInput=it},"Visible package name",255)
                    OutlinedButton(onClick={val pkg=when{downloadMode&&destination==DownloadDestination.XDM->packageInput.ifEmpty{"com.mikeyphw.xdm.android"};downloadMode&&destination==DownloadDestination.TERMUX->"com.termux";else->packageInput};app=AndroidLinkHandlers.identity(ctx.packageManager,pkg);notice=if(app==null)"Package unavailable or not visible." else "Current signer bound."},modifier=Modifier.fillMaxWidth()){Text("Bind current installed signer")}
                    Text(app?.let{"${it.pkg}\n${it.signer.take(16)}…"} ?: "No destination bound")
                }
                Button(onClick={try{
                    val originalRoute=editingRoute;val originalDownload=editingDownload
                    require(originalRoute==null||profile.routes.any{it==originalRoute});require(originalDownload==null||profile.downloads.any{it==originalDownload})
                    val id=originalRoute?.id?:originalDownload?.id?:UUID.randomUUID().toString()
                    val next=if(downloadMode){val r=DownloadRule(id,selector(),destination,mime,extension,priority.toInt(),directory,max.toLong(),wifi,delay.toInt(),app);profile.copy(downloads=profile.downloads.filterNot{it.id==id}+r)}else{val r=NavigationRule(id,selector(),navigation,priority.toInt(),argument,app,confirm);profile.copy(routes=profile.routes.filterNot{it.id==id}+r)}
                    val row=(if(downloadMode)RoutingPresentation.downloadRows(next)else RoutingPresentation.routeRows(next)).single{it.id==id}
                    val constraints=if(downloadMode)"\nDirectory: $directory · limit $max bytes · delay $delay minutes · ${if(wifi)"Wi-Fi only" else "Any network"}" else if(argument.isNotEmpty())"\nTarget: $argument" else ""
                    review(c.b03.edit(next),"Save rule?",row.title+"\n"+row.scope+"\n"+row.detail+constraints+(if(row.conflict)"\nCONFLICT: policy will resolve or refuse this overlap." else ""),clear=true,bound=app)
                }catch(_:Exception){notice="Invalid rule, changed source, unavailable destination or incompatible constraints."}},modifier=Modifier.fillMaxWidth()){Text("Review rule")}
                OutlinedButton(onClick={clear();editorOpen=false},modifier=Modifier.fillMaxWidth()){Text("Discard editor")}
            }
        }
        TransferPage.SIMULATOR->{
            IcxHeading("Rule simulator")
            Text("Read-only simulation of stored rules, not a live navigation, download or installed-destination check.")
            OutlinedButton(onClick={try{simUrl=readWebHandoff(ctx,WebHandoffKind.ROUTE).urls.single();notice="Imported untrusted W01 URL for review. No navigation started."}catch(_:Exception){notice="W01 route refused. Copy one eligible URL from the extension."}},modifier=Modifier.fillMaxWidth()){Text("Import W01 route")}
            B03Field(simUrl,{simUrl=it},"Test URL",8192);B03Field(simMime,{simMime=it},"Observed MIME (optional)",120);B03Field(simName,{simName=it},"Filename (optional)",160);B03Field(simBytes,{simBytes=it},"Known download bytes (optional)",16)
            B03Flag("Private tab",simPrivate){simPrivate=it};B03Flag("Redirect",simRedirect){simRedirect=it};B03Flag("User gesture",simGesture){simGesture=it}
            Button(onClick={simResult=null;try{
                val n=NavigationPolicy.decide(profile,NavigationRequest(simUrl,null,true,simPrivate,simGesture,false,simRedirect,false),c.allows(Feature.WORKSPACES))
                val d=DownloadPolicy.decide(profile,DownloadRequest(simUrl,simMime.ifEmpty{null},simName.ifEmpty{PublicTransfer.inferredName(simUrl)},simBytes.ifEmpty{null}?.toLong(),simPrivate,true,false))
                simResult=n to d
            }catch(_:Exception){notice="Invalid simulator input."}},modifier=Modifier.fillMaxWidth()){Text("Simulate")}
            simResult?.let{(n,d)->
                IcxNotice("Navigation · ${RoutingPresentation.words(n.action)}","${n.reason}\nRule: ${n.rule?.id?:"None"}${if(n.action==NavigationAction.WORKSPACE)"\nLive workspace existence is checked in Iceraven." else ""}")
                IcxNotice("Download · ${RoutingPresentation.words(d.destination)}","${d.reason}\nRule: ${d.rule?.id?:"None"}")
            }
        }
        TransferPage.BACKUP->{
            IcxHeading("Profile backup")
            OutlinedButton(onClick={try{backup=B03Codec.encode(c.b03);(ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("IceravenX B03 profiles",backup));notice="Profiles copied. No transfer history exported."}catch(_:Exception){notice="Export unavailable."}},modifier=Modifier.fillMaxWidth()){Text("Export / copy profiles")}
            OutlinedTextField(backup,{backup=it.take(B03Codec.MAX)},label={Text("Canonical profile backup")},modifier=Modifier.fillMaxWidth(),maxLines=4)
            OutlinedButton(onClick={try{review(B03Codec.decode(backup),"Import profiles?","Replaces B03 profiles and enters safe mode. Existing transfer files remain.",clear=true,safe=true)}catch(_:Exception){notice="Invalid backup; no change."}},enabled=backup.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Review import")}
            OutlinedButton(onClick={restore=c},modifier=Modifier.fillMaxWidth()){Text("Restore previous")}
        }
        TransferPage.QUEUE->Unit // Compose the queue owner below even when hidden, preserving its in-memory draft and SAF callback.
    }
    TransferQueueScreen(controller,c,visible&&page==TransferPage.QUEUE,page==TransferPage.QUEUE)
    pending?.takeIf{visible&&it.base==c}?.let{r->IcxEditorReview(r.title,r.description,onConfirm={
        pending=null;val ok=visible&&controller.update{old->require(old==r.base);require(r.bound==null||AndroidLinkHandlers.identity(ctx.packageManager,r.bound.pkg)==r.bound);old.edit(safeMode=old.safeMode||r.safeMode,b03=r.next)}
        notice=if(ok)"Settings updated." else "Configuration changed or write refused. Review again.";if(ok&&r.clear){clear();editorOpen=false}
    },onDismiss={pending=null})}
    restore?.takeIf{visible&&it==c}?.let{r->IcxEditorReview("Restore previous profiles?","Restores previous valid download and routing settings in safe mode.",onConfirm={restore=null;val ok=controller.restorePreviousB03(r);notice=if(ok)"Previous profiles restored in safe mode." else "Restore refused; current settings retained.";if(ok){clear();editorOpen=false}},onDismiss={restore=null})}
}

@Composable private fun TransferQueueScreen(controller:SettingsController,c:Config,visible:Boolean,show:Boolean){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var generation by remember{mutableIntStateOf(0)}
    var status by remember{mutableStateOf("")};var lines by remember{mutableStateOf("")};var directory by remember{mutableStateOf("IceravenX")};var max by remember{mutableStateOf("0")};var delay by remember{mutableStateOf("0")};var wifi by remember{mutableStateOf(false)}
    var query by remember{mutableStateOf("")};var filter by remember{mutableStateOf(QueueFilter.ALL)};var batchOpen by remember{mutableStateOf(false)}
    var batchReview by remember{mutableStateOf<BatchReview?>(null)};var uncertain by remember{mutableStateOf<BatchTransferRequest?>(null)}
    var pendingExport by remember{mutableStateOf<TransferRecord?>(null)};var actionReview by remember{mutableStateOf<QueueReview?>(null)}
    val prefs=remember{ctx.getSharedPreferences("download-queue-v1",Context.MODE_PRIVATE)}
    DisposableEffect(prefs){val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->generation++};prefs.registerOnSharedPreferenceChangeListener(listener);onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}}
    val records=remember(generation){runCatching{TransferQueue.list(ctx)}}
    LaunchedEffect(c.revision,visible){batchReview=null;actionReview=null}
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        val r=pendingExport;pendingExport=null
        if(uri!=null&&r!=null)scope.launch{
            status=withContext(Dispatchers.IO){try{
                val file=TransferQueue.completedFile(ctx,r.spec.id) ?: error("missing file")
                require(r.commitHash!=null&&sha256(file)==r.commitHash)
                val bytes=ctx.contentResolver.openOutputStream(uri,"w")?.use{out->file.inputStream().use{it.copyTo(out)}} ?: error("unavailable output")
                require(bytes==r.received);"Exported $bytes bytes to selected destination."
            }catch(_:Exception){"Export failed; original completed file retained."}}
        }
    }
    fun control(row:TransferRecord,action:QueueAction){status=try{if(visible&&TransferQueue.controlReviewed(ctx,row,action))"Queue updated." else "Transfer changed or action unavailable; review current row."}catch(_:Exception){"Queue operation failed."};generation++}
    if(show){
        val all=records.getOrNull().orEmpty();val shown=RoutingPresentation.queue(all,query,filter)
        IcxHeading("Managed downloads")
        Text("Owned files use an app-private directory. Export completed files using Android's file picker. Queued work is independent of browser hook activation.",style=MaterialTheme.typography.bodyMedium)
        if(records.isFailure)IcxNotice("Queue recovery required","Existing records retained. Refresh or reconcile before changing the queue.") else IcxNotice("${all.size} transfers","${all.count{it.phase in setOf(TransferPhase.QUEUED,TransferPhase.RUNNING)}} active · ${all.count{it.phase==TransferPhase.COMPLETE}} completed · ${all.count{it.phase==TransferPhase.FAILED}} failed")
        if(status.isNotEmpty())Text(status,style=MaterialTheme.typography.bodyMedium)
        if(uncertain!=null)IcxNotice("Batch acceptance uncertain","Inspect the queue and reconcile before submitting another batch. No automatic retry is performed.")
        IcxSearch(query,{query=it},"Search filenames or directory")
        IcxEditorTabs(QueueFilter.entries,filter,{it.label}){filter=it}
        Text("${shown.size} of ${all.size} transfers")
        if(shown.isEmpty()&&records.isSuccess)IcxNotice("No matching transfers","Change the filter or add a reviewed public HTTPS batch.")
        shown.forEach{r->key(r.spec.id){
            OutlinedCard(Modifier.fillMaxWidth()){
                Column(Modifier.padding(UiMetrics.CONTENT.dp),verticalArrangement=Arrangement.spacedBy(UiMetrics.COMPACT.dp)){
                    Text(r.spec.filename,style=MaterialTheme.typography.titleMedium)
                    Text("${RoutingPresentation.words(r.phase)} · ${r.spec.directory}",style=MaterialTheme.typography.labelMedium)
                    Text("${r.received} / ${r.total?:"unknown"} bytes · ${r.attempts} attempts${if(r.reason.isEmpty())"" else " · ${r.reason}"}",style=MaterialTheme.typography.bodySmall)
                    val p=RoutingPresentation.progress(r)
                    if(p!=null){LinearProgressIndicator(progress={p},modifier=Modifier.fillMaxWidth());Text("${(p*100).toInt()}%",style=MaterialTheme.typography.bodySmall)}else if(r.phase==TransferPhase.RUNNING){LinearProgressIndicator(Modifier.fillMaxWidth());Text("Total size unknown",style=MaterialTheme.typography.bodySmall)}
                    if(r.phase==TransferPhase.QUEUED)Text("${if(r.spec.wifiOnly)"Wi-Fi only" else "Any network"} · ${if(r.spec.earliest>System.currentTimeMillis())"Scheduled ${java.util.Date(r.spec.earliest)}" else "Awaiting worker"}",style=MaterialTheme.typography.bodySmall)
                    for(action in RoutingPresentation.actions(r)){
                        OutlinedButton(onClick={if(action.review)actionReview=QueueReview(r,action)else control(r,action)},enabled=visible,modifier=Modifier.fillMaxWidth().heightIn(min=UiMetrics.TOUCH.dp)){Text(action.label)}
                    }
                    if(r.phase==TransferPhase.COMPLETE)Button(onClick={if(visible&&pendingExport==null){pendingExport=r;try{exporter.launch(r.spec.filename)}catch(_:Exception){pendingExport=null;status="File picker unavailable."}}},enabled=visible&&pendingExport==null,modifier=Modifier.fillMaxWidth()){Text("Export file")}
                }
            }
        }}
        OutlinedButton(onClick={status=try{if(TransferQueue.kick(ctx))"Scheduler accepted." else "Scheduler refused; queue retained."}catch(_:Exception){"Queue recovery required."};generation++},enabled=visible,modifier=Modifier.fillMaxWidth()){Text("Reconcile / schedule pending")}
        uncertain?.let{request->
            OutlinedButton(onClick={val ids=request.specs(0).map{it.id}.toSet();val observed=runCatching{TransferQueue.list(ctx)};if(observed.isSuccess&&observed.getOrNull().orEmpty().map{it.spec.id}.containsAll(ids)){uncertain=null;lines="";status="Reviewed batch found in durable queue."}else status="Full reviewed batch not confirmed. Inspect queue before deciding.";generation++},modifier=Modifier.fillMaxWidth()){Text("Check uncertain batch")}
            OutlinedButton(onClick={uncertain=null;lines="";status="Review cleared; existing queue was not modified."},modifier=Modifier.fillMaxWidth()){Text("Clear uncertain draft after inspection")}
        }
        OutlinedButton(onClick={batchOpen=!batchOpen},modifier=Modifier.fillMaxWidth()){Text(if(batchOpen)"Hide batch editor" else "Add public HTTPS batch")}
        if(batchOpen){
            IcxHeading("New batch")
            Text("Up to 32 distinct public HTTPS URLs, one per line. Query, fragment, user information and unsafe paths are refused by the existing transfer policy.")
            if(!c.allows(Feature.DOWNLOADS))IcxNotice("Downloads not active","Enable Downloads in Features before queueing new files.")
            OutlinedButton(onClick={try{val imported=readWebHandoff(ctx,WebHandoffKind.BATCH);lines=imported.urls.joinToString("\n");status="Imported ${imported.urls.size} untrusted W01 URLs. Review destination and limits before queueing."}catch(_:Exception){status="W01 batch refused. Existing form retained."}},enabled=uncertain==null,modifier=Modifier.fillMaxWidth()){Text("Import W01 batch")}
            OutlinedTextField(lines,{lines=it.take(32000)},label={Text("URLs")},minLines=3,maxLines=6,modifier=Modifier.fillMaxWidth(),enabled=uncertain==null)
            B03Field(directory,{directory=it},"Destination directory",120);B03Field(max,{max=it},"Maximum bytes per file (0 = unlimited)",16);B03Field(delay,{delay=it},"Delay minutes",5);B03Flag("Wi-Fi only",wifi){wifi=it}
            Button(enabled=visible&&c.allows(Feature.DOWNLOADS)&&lines.isNotBlank()&&uncertain==null,onClick={try{val request=RoutingPresentation.batch(lines,directory,max,wifi,delay);batchReview=BatchReview(c,request)}catch(_:Exception){status="Invalid, sensitive or duplicate batch. No batch added."}},modifier=Modifier.fillMaxWidth()){Text("Review batch")}
        }
    }
    batchReview?.takeIf{RoutingPresentation.reviewCurrent(it.base,c,visible)&&c.allows(Feature.DOWNLOADS)}?.let{review->
        val req=review.request
        IcxEditorReview("Queue ${req.urls.size} files?","Directory: ${req.directory}\nMaximum bytes per file: ${req.maxBytes}\nDelay: ${req.delayMinutes} minutes · ${if(req.wifiOnly)"Wi-Fi only" else "Any network"}\n\n${req.urls.joinToString("\n\n")}\n\nNo browser cookies or headers are transferred.",onConfirm={
            batchReview=null;try{require(visible&&controller.authorizedConfig(review.base.revision,Feature.DOWNLOADS)==review.base)
                val result=TransferQueue.enqueue(ctx,req.specs(System.currentTimeMillis()));status=when(result){TransferQueue.Admission.ACCEPTED->"Batch accepted into durable queue.";TransferQueue.Admission.DUPLICATE->"Duplicate batch refused; no partial batch added.";TransferQueue.Admission.REFUSED->"Batch refused; queue retained.";TransferQueue.Admission.UNCERTAIN->"Acceptance uncertain; inspect queue before retry."}
                if(result==TransferQueue.Admission.ACCEPTED){lines="";batchOpen=false};if(result==TransferQueue.Admission.UNCERTAIN)uncertain=req
            }catch(_:Exception){status="Batch refused or queue unavailable. Review current configuration and queue."};generation++
        },onDismiss={batchReview=null})
    }
    actionReview?.takeIf{visible}?.let{review->IcxEditorReview("${review.action.label}?",review.record.spec.filename+"\n"+when(review.action){QueueAction.RESTART->"Discards the partial file and restarts from zero.";QueueAction.CANCEL->"Cancels the transfer and removes its partial file.";QueueAction.FORGET->"Clears only this cancelled record.";QueueAction.DELETE->"Deletes this completed owned file and its record.";else->"Applies only to this reviewed transfer."},onConfirm={actionReview=null;control(review.record,review.action)},onDismiss={actionReview=null})}
}
