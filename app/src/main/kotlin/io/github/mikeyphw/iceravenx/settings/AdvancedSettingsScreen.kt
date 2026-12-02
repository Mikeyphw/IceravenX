package io.github.mikeyphw.iceravenx.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

@Composable internal fun AdvancedSettingsScreen(settings:SettingsController,c:Config,report:AdvancedReport?) {
    val ctx=LocalContext.current
    val clipboard=ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val g=c.gecko
    var name by remember {mutableStateOf("")}
    var message by remember {mutableStateOf("")}
    var confirmation by remember {mutableStateOf<String?>(null)}
    var imported by remember {mutableStateOf<GeckoConfiguration?>(null)}
    var check by remember {mutableIntStateOf(0)}
    var browser by remember {mutableStateOf("Not checked")}
    LaunchedEffect(check){if(check>0){browser="Checking exact APK…";browser=withContext(Dispatchers.IO){browserAdmission(ctx)}}}
    fun update(change:(GeckoConfiguration)->GeckoConfiguration){message=if(settings.update{it.edit(gecko=change(it.gecko))})"Stored; effective values require browser readback." else "Change refused."}
    Text("Advanced Gecko settings",style=MaterialTheme.typography.titleLarge)
    Text("Runtime settings are global, including private browsing. Session settings are limited to the eligible selected normal tab. Stock means release our override, not reset browser preferences.")
    Text(if(c.allows(Feature.GECKO))"Gecko feature enabled" else "Gecko feature inactive; edits are stored only.")
    ChoiceRow("Profile",g.selected,g.profiles.map{it.name}){v->update{it.choose(v)}}
    OutlinedTextField(name,{name=it.take(32)},label={Text("New profile name")},singleLine=true,modifier=Modifier.fillMaxWidth())
    OutlinedButton(onClick={update{it.add(name.trim())}},enabled=g.profiles.size<12&&name.trim().matches(Regex("[A-Za-z0-9][A-Za-z0-9 _-]{0,31}"))&&g.profiles.none{it.name==name.trim()}){Text("Clone current profile")}
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={confirmation="Delete profile"},enabled=g.profiles.size>1){Text("Delete")}
        OutlinedButton(onClick={confirmation="Reset profile"}){Text("Reset")}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={clipboard.setPrimaryClip(ClipData.newPlainText("IceravenX Gecko profiles",GeckoCodec.export(g)));message="Profiles copied, without debugging consent."}){Text("Export")}
        OutlinedButton(onClick={try{val raw=clipboard.primaryClip?.getItemAt(0)?.text?.toString()?:error("empty");imported=GeckoCodec.import(raw);confirmation="Import profiles"}catch(_:Exception){message="Invalid or unsupported profile import."}}){Text("Review import")}
    }
    OutlinedButton(onClick={confirmation="Restore previous Gecko profiles"}){Text("Restore previous profiles in safe mode")}
    GeckoKey.entries.filter{it!=GeckoKey.REMOTE_DEBUG}.forEach{key->
        HorizontalDivider()
        Text("${key.label} · ${key.scope.name.lowercase()}",style=MaterialTheme.typography.titleMedium)
        val reading=report?.readings?.get(key)
        val requested=g.current.values[key]
        Text("Requested: ${requested?.label()?:"Stock"} · Stock observed: ${reading?.stock?.label()?:"Unknown"}")
        Text("Effective observed: ${reading?.effective?.label()?:"Unknown"} · ${reading?.state?.name?:"Awaiting readback"}")
        when(key.kind){
            GeckoKind.BOOLEAN->{val options=if(key==GeckoKey.EXTENSION_PROCESS)listOf("Stock","On")else listOf("Stock","On","Off");ChoiceRow("Override",requested?.label()?:"Stock",options){v->update{it.edit(key,if(v=="Stock")null else GeckoValue.Flag(v=="On"))}}}
            GeckoKind.CHOICE->ChoiceRow("Override",(requested as? GeckoValue.Choice)?.name?:"Stock",listOf("Stock")+key.choices.filter{it!="VR"}.sorted()){v->update{it.edit(key,if(v=="Stock")null else GeckoValue.Choice(v))}}
            GeckoKind.FONT->{
                var scale by remember(requested){mutableStateOf((requested as? GeckoValue.Font)?.factor?.toString()?:"1.0")}
                OutlinedTextField(scale,{scale=it.take(8)},label={Text("Scale (0.5–3.0)")},singleLine=true)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={update{it.edit(key,GeckoValue.Font(false,scale.toFloat()))}},enabled=scale.toFloatOrNull()?.let{it.isFinite()&&it in 0.5f..3f}==true){Text("Set")}
                    OutlinedButton(onClick={update{it.edit(key,null)}}){Text("Stock")}
                }
            }
            GeckoKind.UNAVAILABLE->Text("Unsupported on the admitted API. No write is attempted.")
        }
    }
    HorizontalDivider()
    Text("Remote debugging",style=MaterialTheme.typography.titleMedium)
    Text("Explicit global consent, maximum ten minutes. Profile exports never contain consent. Stock debugging enabled outside IceravenX is not disabled by us.")
    val debug=report?.readings?.get(GeckoKey.REMOTE_DEBUG)
    Text("Effective observed: ${debug?.effective?.label()?:"Unknown"} · ${debug?.state?.name?:"Awaiting readback"}")
    OutlinedButton(onClick={confirmation="Enable temporary debugging"},enabled=c.allows(Feature.GECKO)){Text("Allow for ten minutes")}
    OutlinedButton(onClick={update{it.copy(debugUntil=0)}}){Text("Release debugging override")}
    if(message.isNotEmpty())Text(message)
    Text("Performance and diagnostics",style=MaterialTheme.typography.titleLarge)
    Text("Optional suspension is limited to eligible inactive normal workspace tabs on actual memory pressure. No tab is closed. Counts report observed events, not proof of causation.")
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Suspend on memory pressure",modifier=Modifier.weight(1f));Switch(c.performance.suspendOnPressure,{v->settings.update{it.edit(performance=it.performance.copy(suspendOnPressure=v))}})
    }
    ChoiceRow("Minimum inactive minutes",c.performance.inactiveMinutes.toString(),listOf(5,10,15,30,60,120).map{it.toString()}){v->settings.update{it.edit(performance=it.performance.copy(inactiveMinutes=v.toInt()))}}
    if(report==null)Text("No fresh, matching browser report. Open the admitted browser and enable the relevant features.")
    else {
        Text("Report revision ${report.revision} · ${java.util.Date(report.received)}")
        report.readings.filterValues{it.state==GeckoState.RESTORE_FAILED||it.state==GeckoState.CONFLICT}.forEach{(k,r)->Text("${k.label}: ${r.state}. Review stock settings; restart browser if restoration fails.")}
        report.performance?.let{p->
            fun mib(n:Long)=if(n<0)"Unavailable" else "${n/1048576} MiB"
            Text("Java heap: ${mib(p.heapUsed)} / ${mib(p.heapMax)}")
            Text("System available: ${mib(p.availableMemory)} / ${mib(p.totalMemory)} · low memory: ${p.lowMemory}")
            Text("Pressure events: ${p.pressureEvents} · trim level: ${p.trimLevel}")
            Text("Eligible tabs: ${if(p.eligibleTabs<0)"Unavailable" else p.eligibleTabs} · suspension requests: ${p.suspendRequests} · immediate observed: ${p.suspendObserved}")
            Text("Recent recorded main-process crash exits (up to 16 records): ${if(p.exitCrashes<0)"Unavailable" else p.exitCrashes}. Not attributed to this module.")
        }
        report.counts.forEach{(a,n)->Text("${a.name}: ${n.events} events · ${n.samples} timing samples · mean ${if(n.samples>0)n.totalNanos/n.samples/1000 else 0} µs · max ${n.maxNanos/1000} µs")}
        OutlinedButton(onClick={clipboard.setPrimaryClip(ClipData.newPlainText("IceravenX sanitized diagnostics",AdvancedReportCodec.encode(report)))}){Text("Copy sanitized report")}
    }
    Text("Browser update compatibility",style=MaterialTheme.typography.titleMedium)
    Text(browser)
    OutlinedButton(onClick={check++}){Text("Check installed browser identity")}
    Text("Timing measures module callbacks only; device comparison against stock Iceraven is a separate acceptance test. Standalone WebExtension diagnostics remain independent.")
    confirmation?.let{action->AlertDialog(onDismissRequest={confirmation=null;imported=null},title={Text(action)},text={Text(when(action){"Enable temporary debugging"->"Debugging may expose browser internals to authorized debugging clients, including globally scoped private sessions. It expires after ten minutes. Continue only when necessary.";"Import profiles"->"Replace stored Gecko profiles with ${imported?.profiles?.joinToString{it.name}}. Enter safe mode; no debugging consent is imported.";else->"Change only stored IceravenX profiles. No browser data is deleted."})},confirmButton={TextButton(onClick={when(action){"Delete profile"->update{it.remove()};"Reset profile"->update{it.reset()};"Restore previous Gecko profiles"->settings.restorePreviousGecko();"Import profiles"->imported?.let{next->settings.update{it.edit(safeMode=true,gecko=next)}};"Enable temporary debugging"->update{it.copy(debugUntil=System.currentTimeMillis()+600000)}};confirmation=null;imported=null}){Text("Confirm")}},dismissButton={TextButton(onClick={confirmation=null;imported=null}){Text("Cancel")}})}
}
@Composable private fun ChoiceRow(label:String,value:String,options:List<String>,onChange:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    Box {OutlinedButton(onClick={expanded=true}){Text("$label: $value")};DropdownMenu(expanded,{expanded=false}){options.forEach{v->DropdownMenuItem(text={Text(v)},onClick={expanded=false;onChange(v)})}}}
}
@Suppress("DEPRECATION") private fun browserAdmission(ctx:Context):String = try{
    val pm=ctx.packageManager;val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val info=pm.getPackageInfo(TargetProfile.PACKAGE,flags)
    val version=if(Build.VERSION.SDK_INT>=28)info.longVersionCode else info.versionCode.toLong()
    val app=info.applicationInfo?:error("missing")
    val signatures=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
    val signerOk=signatures?.size==1&&MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()).hex()==TargetProfile.SIGNER
    val file=File(app.sourceDir);val length=file.length();val changed=file.lastModified()
    if(!signerOk||version!=TargetProfile.VERSION_CODE||info.versionName!=TargetProfile.VERSION||!app.splitSourceDirs.isNullOrEmpty()||length !in 1..268435456L)"Installed browser differs from admitted version, signer or package format. Enhancements remain refused on unsupported artifacts."
    else {val digest=sha256(file);val after=pm.getPackageInfo(TargetProfile.PACKAGE,flags);if(after.lastUpdateTime!=info.lastUpdateTime||after.applicationInfo?.sourceDir!=app.sourceDir||file.length()!=length||file.lastModified()!=changed)"Browser changed during verification; retry." else if(digest==TargetProfile.SHA256)"Exact admitted browser APK and signer verified." else "APK digest differs; unsupported browser."}
}catch(_:PackageManager.NameNotFoundException){"Browser not installed or not visible."}catch(_:Exception){"Browser compatibility could not be verified."}
