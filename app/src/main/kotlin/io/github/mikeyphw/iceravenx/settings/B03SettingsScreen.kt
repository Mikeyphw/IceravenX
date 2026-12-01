package io.github.mikeyphw.iceravenx.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable private fun <T> B03Choices(values:List<T>,selected:T,label:(T)->String,select:(T)->Unit){
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        values.forEach{v->FilterChip(selected=v==selected,onClick={select(v)},label={Text(label(v))})}
    }
}
@Composable private fun B03Flag(label:String,value:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Switch(checked=value,onCheckedChange=change)}
}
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
@Composable internal fun B03SettingsScreen(controller:SettingsController,c:Config){
    val ctx=LocalContext.current;val profile=c.b03.current
    var notice by remember{mutableStateOf("")}
    var newProfile by remember{mutableStateOf("")}
    var downloadMode by remember{mutableStateOf(false)}
    var ruleId by remember{mutableStateOf<String?>(null)}
    var scheme by remember{mutableStateOf("https")};var host by remember{mutableStateOf("")};var path by remember{mutableStateOf("")};var port by remember{mutableStateOf("")};var subdomains by remember{mutableStateOf(false)}
    var priority by remember{mutableStateOf("0")};var navigation by remember{mutableStateOf(NavigationAction.BROWSER)};var destination by remember{mutableStateOf(DownloadDestination.ASK)}
    var argument by remember{mutableStateOf("")};var confirm by remember{mutableStateOf(true)}
    var mime by remember{mutableStateOf("")};var extension by remember{mutableStateOf("")};var directory by remember{mutableStateOf("IceravenX")};var max by remember{mutableStateOf("0")};var delay by remember{mutableStateOf("0")};var wifi by remember{mutableStateOf(false)}
    var app by remember{mutableStateOf<LinkApp?>(null)};var sample by remember{mutableStateOf("")};var found by remember{mutableStateOf<List<ExternalRouteHandler>>(emptyList())};var packageInput by remember{mutableStateOf("")}
    var backup by remember{mutableStateOf("")};var confirmation by remember{mutableStateOf("")}
    var simPrivate by remember{mutableStateOf(false)};var simRedirect by remember{mutableStateOf(false)};var simGesture by remember{mutableStateOf(true)};var simBytes by remember{mutableStateOf("")};var simResult by remember{mutableStateOf("")}
    fun select(s:UrlSelector){scheme=s.scheme;host=s.host.orEmpty();subdomains=s.subdomains;port=s.port?.toString().orEmpty();path=s.path.orEmpty()}
    fun selector()=UrlSelector(scheme,host.ifEmpty{null},subdomains,port.ifEmpty{null}?.toInt(),path.ifEmpty{null})
    fun clear(){ruleId=null;select(UrlSelector("https","example.org"));host="";priority="0";argument="";confirm=true;app=null;mime="";extension="";directory="IceravenX";max="0";delay="0";wifi=false;found=emptyList()}
    fun modify(f:(B03Profile)->B03Profile)=controller.update{it.edit(b03=it.b03.edit(f(it.b03.current)))}
    fun editRoute(r:NavigationRule){downloadMode=false;ruleId=r.id;select(r.selector);priority=r.priority.toString();navigation=r.action;argument=r.argument;app=r.app;confirm=r.confirm}
    fun editDownload(r:DownloadRule){downloadMode=true;ruleId=r.id;select(r.selector);priority=r.priority.toString();destination=r.destination;mime=r.mimePrefix;extension=r.extension;directory=r.directory;max=r.maxBytes.toString();delay=r.delayMinutes.toString();wifi=r.wifiOnly;app=r.app}
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Text("Downloads & URL routing",style=MaterialTheme.typography.headlineSmall)
            Text("Rules apply only when their independent feature is active. Downloads containing a browser response, private links and obvious signed/query URLs remain native. External handoff never copies browser credentials.")
            Text("Profile: ${c.b03.selected}")
            B03Choices(c.b03.profiles.keys.sorted(),c.b03.selected,{it}){name->controller.update{it.edit(b03=it.b03.copy(selected=name))};clear()}
            B03Field(newProfile,{newProfile=it},"Copy profile as",32)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(onClick={try{require(newProfile !in c.b03.profiles);require(controller.update{it.edit(b03=B03Settings(newProfile,it.b03.profiles+(newProfile to it.b03.current)))});newProfile="";clear()}catch(_:Exception){notice="Invalid or duplicate profile name."}},enabled=newProfile.isNotBlank()){Text("Copy")}
                OutlinedButton(onClick={confirmation="delete-profile"},enabled=c.b03.profiles.size>1){Text("Delete profile")}
            }
            HorizontalDivider()
            Text("Routing rules · ${profile.routes.size}",style=MaterialTheme.typography.titleMedium)
            profile.routes.forEach{r->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("${r.action} · ${r.selector.scheme}://${r.selector.host.orEmpty()}${r.selector.path.orEmpty()} · priority ${r.priority}${if(r.id in profile.routeConflicts())" · CONFLICT" else ""}",Modifier.weight(1f))
                    TextButton(onClick={editRoute(r)}){Text("Edit")};TextButton(onClick={modify{it.copy(routes=it.routes.filterNot{x->x.id==r.id})};if(ruleId==r.id)clear()}){Text("Remove")}
                }
            }
            Text("Download rules · ${profile.downloads.size}",style=MaterialTheme.typography.titleMedium)
            profile.downloads.forEach{r->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("${r.destination} · ${r.selector.host.orEmpty()} · ${r.mimePrefix.ifEmpty{"any MIME"}} · ${r.extension.ifEmpty{"any extension"}}${if(r.id in profile.downloadConflicts())" · CONFLICT" else ""}",Modifier.weight(1f))
                    TextButton(onClick={editDownload(r)}){Text("Edit")};TextButton(onClick={modify{it.copy(downloads=it.downloads.filterNot{x->x.id==r.id})};if(ruleId==r.id)clear()}){Text("Remove")}
                }
            }
            HorizontalDivider()
            Text(if(ruleId==null)"New rule" else "Edit rule",style=MaterialTheme.typography.titleMedium)
            B03Choices(listOf(false,true),downloadMode,{if(it)"Download" else "Navigation"}){downloadMode=it;clear()}
            B03Field(scheme,{scheme=it},"Scheme (https, http or explicit custom scheme)",32)
            B03Field(host,{host=it},"Exact host (empty for custom scheme)",253)
            B03Flag("Include subdomains",subdomains){subdomains=it}
            B03Field(path,{path=it},"Path prefix (segment boundary)")
            B03Field(port,{port=it},"Port (optional)",5);B03Field(priority,{priority=it},"Priority −10000 to 10000",6)
            if(downloadMode){
                B03Choices(DownloadDestination.entries,destination,{it.name}){destination=it;app=null}
                B03Field(mime,{mime=it},"MIME (e.g. video/*)",120);B03Field(extension,{extension=it},"Extension without dot",16)
                B03Field(directory,{directory=it},"Managed directory",120);B03Field(max,{max=it},"Maximum bytes (0 = unlimited)",16);B03Field(delay,{delay=it},"Delay minutes",5);B03Flag("Wi-Fi only",wifi){wifi=it}
            }else{
                B03Choices(NavigationAction.entries,navigation,{if(it==NavigationAction.WORKSPACE)"WORKSPACE" else it.name}){navigation=it;app=null;argument=""}
                if(navigation in setOf(NavigationAction.REWRITE,NavigationAction.WORKSPACE))B03Field(argument,{argument=it},if(navigation==NavigationAction.REWRITE)"Exact HTTPS replacement" else "Exact native workspace name",8192)
                B03Flag("Require confirmation",confirm){confirm=it}
            }
            val needsApp=if(downloadMode)destination in setOf(DownloadDestination.EXTERNAL,DownloadDestination.XDM,DownloadDestination.TERMUX) else navigation==NavigationAction.EXTERNAL
            if(needsApp){
                B03Field(sample,{sample=it},"Representative URL for handler discovery",8192)
                OutlinedButton(onClick={try{found=ExternalRoutes.discover(ctx,sample,mime.ifEmpty{null},downloadMode);notice="${found.size} eligible components"}catch(_:Exception){found=emptyList();notice="Handler discovery refused."}}){Text("Discover handlers")}
                found.forEach{h->FilterChip(selected=app==h.app,onClick={app=h.app},label={Text("${h.label} · ${h.app.pkg}")})}
                B03Field(packageInput,{packageInput=it},"Visible package name",255)
                OutlinedButton(onClick={val pkg=when{downloadMode&&destination==DownloadDestination.XDM->packageInput.ifEmpty{"com.mikeyphw.xdm.android"};downloadMode&&destination==DownloadDestination.TERMUX->"com.termux";else->packageInput};app=AndroidLinkHandlers.identity(ctx.packageManager,pkg);notice=if(app==null)"Package unavailable or not visible." else "Current signer bound."}){Text("Bind current installed signer")}
                Text(app?.let{"${it.pkg}\n${it.signer.take(16)}…"} ?: "No destination bound")
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Button(onClick={try{
                    val id=ruleId ?: UUID.randomUUID().toString()
                    if(downloadMode){val r=DownloadRule(id,selector(),destination,mime,extension,priority.toInt(),directory,max.toLong(),wifi,delay.toInt(),app);require(modify{it.copy(downloads=it.downloads.filterNot{x->x.id==id}+r)})}
                    else{val r=NavigationRule(id,selector(),navigation,priority.toInt(),argument,app,confirm);require(modify{it.copy(routes=it.routes.filterNot{x->x.id==id}+r)})}
                    clear();notice="Rule saved."
                }catch(_:Exception){notice="Invalid rule, unavailable destination, incompatible constraints or settings write refused."}}){Text("Save rule")}
                TextButton(onClick={clear()}){Text("Clear form")}
            }
            HorizontalDivider()
            Text("Rule simulator",style=MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick={try{sample=readWebHandoff(ctx,WebHandoffKind.ROUTE).urls.single();simResult="";notice="Imported untrusted W01 URL for review. Simulate only; no navigation started."}catch(_:Exception){notice="W01 route refused. Copy one eligible URL from the extension."}}){Text("Import W01 route")}

            B03Field(sample,{sample=it},"Test URL",8192);B03Field(simBytes,{simBytes=it},"Known download bytes (optional)",16)
            B03Flag("Private tab",simPrivate){simPrivate=it};B03Flag("Redirect",simRedirect){simRedirect=it};B03Flag("User gesture",simGesture){simGesture=it}
            OutlinedButton(onClick={try{
                val n=NavigationPolicy.decide(profile,NavigationRequest(sample,null,true,simPrivate,simGesture,false,simRedirect,false),c.allows(Feature.WORKSPACES))
                val d=DownloadPolicy.decide(profile,DownloadRequest(sample,mime.ifEmpty{null},PublicTransfer.inferredName(sample),simBytes.ifEmpty{null}?.toLong(),simPrivate,true,false))
                simResult="Navigation: ${n.action} / ${n.reason} / ${n.rule?.id ?: "none"} ${if(n.action==NavigationAction.WORKSPACE)"(live workspace existence checked in Iceraven)" else ""}\nDownload: ${d.destination} / ${d.reason} / ${d.rule?.id ?: "none"}"
            }catch(_:Exception){simResult="Invalid input"}}){Text("Simulate")};if(simResult.isNotEmpty())Text(simResult)
            HorizontalDivider();Text("Profile backup",style=MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick={backup=B03Codec.encode(c.b03);(ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("IceravenX B03 profiles",backup));notice="Profiles copied. No transfer history exported."}){Text("Export / copy profiles")}
            OutlinedTextField(backup,{backup=it.take(B03Codec.MAX)},label={Text("Canonical profile backup")},modifier=Modifier.fillMaxWidth(),maxLines=4)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(onClick={confirmation="import"},enabled=backup.isNotBlank()){Text("Import")}
                OutlinedButton(onClick={controller.restorePreviousB03();clear();notice="Previous settings restore requested (safe mode)."}){Text("Restore previous")}
            }
            if(notice.isNotBlank())Text(notice)
        }
    }
    if(confirmation.isNotEmpty())AlertDialog(onDismissRequest={confirmation=""},title={Text(if(confirmation=="import")"Import profiles?" else "Delete profile?")},text={Text(if(confirmation=="import")"Replaces B03 profiles and enters safe mode. Existing transfer files are unchanged." else "Removes only the selected profile.")},confirmButton={TextButton(onClick={try{
        if(confirmation=="import"){val imported=B03Codec.decode(backup);require(controller.update{it.edit(safeMode=true,b03=imported)})}
        else require(controller.update{val remaining=it.b03.profiles-it.b03.selected;it.edit(b03=B03Settings(remaining.keys.sorted().first(),remaining))});clear();notice="Settings updated."
    }catch(_:Exception){notice="Change refused."};confirmation=""}){Text("Confirm")}},dismissButton={TextButton(onClick={confirmation=""}){Text("Cancel")}})
    TransferQueueScreen(c)
}
@Composable private fun TransferQueueScreen(c:Config){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var generation by remember{mutableIntStateOf(0)}
    var status by remember{mutableStateOf("")};var lines by remember{mutableStateOf("")};var directory by remember{mutableStateOf("IceravenX")};var max by remember{mutableStateOf("0")};var delay by remember{mutableStateOf("0")};var wifi by remember{mutableStateOf(false)}
    var pendingExport by remember{mutableStateOf<TransferRecord?>(null)};var delete by remember{mutableStateOf<TransferRecord?>(null)}
    val prefs=remember{ctx.getSharedPreferences("download-queue-v1",Context.MODE_PRIVATE)}
    DisposableEffect(prefs){val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,_->generation++};prefs.registerOnSharedPreferenceChangeListener(listener);onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}}
    val records=remember(generation){runCatching{TransferQueue.list(ctx)}}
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
    Card(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Text("Managed downloads",style=MaterialTheme.typography.headlineSmall)
            Text("Queued files use an app-private directory. Export completed files to the Downloads folder or another location using Android's file picker. Explicitly queued work is independent of browser hook activation.")
            if(records.isFailure)Text("Queue recovery required; existing records retained.")
            records.getOrNull().orEmpty().forEach{r->
                Text(r.spec.filename,style=MaterialTheme.typography.titleMedium)
                Text("${r.phase} · ${r.received} / ${r.total ?: "unknown"} bytes${if(r.reason.isEmpty())"" else " · ${r.reason}"}")
                if(r.total!=null&&r.total>0)LinearProgressIndicator(progress={ (r.received.toDouble()/r.total).toFloat().coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    fun control(action:String){status=try{if(TransferQueue.control(ctx,r.spec.id,action))"Queue updated." else "Action unavailable; try after current worker stops."}catch(_:Exception){"Queue operation failed."};generation++}
                    if(r.phase in setOf(TransferPhase.QUEUED,TransferPhase.RUNNING))TextButton(onClick={control("pause")}){Text("Pause")}
                    if(r.phase in setOf(TransferPhase.PAUSED,TransferPhase.FAILED))TextButton(onClick={control("resume")}){Text(if(r.phase==TransferPhase.PAUSED)"Resume" else "Retry")}
                    if(r.phase==TransferPhase.FAILED)TextButton(onClick={control("restart")}){Text("Retry from start")}
                    if(r.phase !in setOf(TransferPhase.COMPLETE,TransferPhase.CANCELLED))TextButton(onClick={control("cancel")}){Text("Cancel")}
                    if(r.phase==TransferPhase.CANCELLED)TextButton(onClick={control("forget")}){Text("Clear history")}
                    if(r.phase==TransferPhase.COMPLETE){TextButton(onClick={pendingExport=r;exporter.launch(r.spec.filename)}){Text("Export file")};TextButton(onClick={delete=r}){Text("Delete")}}
                };HorizontalDivider()
            }
            OutlinedButton(onClick={status=try{if(TransferQueue.kick(ctx))"Scheduler accepted." else "Scheduler refused; queue retained."}catch(_:Exception){"Queue recovery required."};generation++}){Text("Reconcile / schedule pending")}
            Text("Add a batch (up to 32 public HTTPS URLs, one per line)",style=MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick={try{val imported=readWebHandoff(ctx,WebHandoffKind.BATCH);lines=imported.urls.joinToString("\n");status="Imported ${imported.urls.size} untrusted W01 URLs. Review URLs, destination and limits before Queue batch."}catch(_:Exception){status="W01 batch refused. Existing form retained."}}){Text("Import W01 batch")}

            OutlinedTextField(lines,{lines=it.take(32000)},label={Text("URLs")},minLines=3,maxLines=6,modifier=Modifier.fillMaxWidth())
            B03Field(directory,{directory=it},"Destination directory",120);B03Field(max,{max=it},"Maximum bytes per file (0 = unlimited)",16);B03Field(delay,{delay=it},"Delay minutes",5);B03Flag("Wi-Fi only",wifi){wifi=it}
            Button(enabled=c.allows(Feature.DOWNLOADS)&&lines.isNotBlank(),onClick={try{
                val urls=lines.lines().map{it.trim()}.filter{it.isNotEmpty()};require(urls.size in 1..32&&urls.distinct().size==urls.size);val minutes=delay.toInt();require(minutes in 0..10080)
                val specs=BatchTransferRequest.create(urls,directory,max.toLong(),wifi,minutes).specs(System.currentTimeMillis())
                val result=TransferQueue.enqueue(ctx,specs);status=result.name;if(result==TransferQueue.Admission.ACCEPTED)lines="";generation++
            }catch(_:Exception){status="Invalid, sensitive or duplicate batch. No partial batch added."}}){Text("Queue batch")}
            if(status.isNotEmpty())Text(status)
        }
    }
    delete?.let{r->AlertDialog(onDismissRequest={delete=null},title={Text("Delete completed file?")},text={Text(r.spec.filename)},confirmButton={TextButton(onClick={status=try{if(TransferQueue.control(ctx,r.spec.id,"delete-complete"))"Deleted." else "Deletion refused."}catch(_:Exception){"Deletion failed."};delete=null;generation++}){Text("Delete")}},dismissButton={TextButton(onClick={delete=null}){Text("Cancel")}})}
}
