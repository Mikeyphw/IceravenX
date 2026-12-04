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
import androidx.compose.ui.unit.sp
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
    var confirmation by remember {mutableStateOf<Pair<String,Config>?>(null)}
    var section by remember {mutableStateOf(GeckoEditorSection.PROFILES)}
    var query by remember {mutableStateOf("")}
    fun review(action:String){confirmation=action to c}
    var imported by remember {mutableStateOf<GeckoConfiguration?>(null)}
    var scale by remember(g.selected,g.current.values[GeckoKey.FONT_SCALE]){mutableStateOf((g.current.values[GeckoKey.FONT_SCALE] as? GeckoValue.Font)?.factor?.toString()?:"1.0")}
    var check by remember {mutableIntStateOf(0)}
    var browser by remember {mutableStateOf("Not checked")}
    LaunchedEffect(check){if(check>0){browser="Checking exact APK…";browser=withContext(Dispatchers.IO){browserAdmission(ctx)}}}
    fun update(change:(GeckoConfiguration)->GeckoConfiguration){message=if(settings.update{require(it==c);it.edit(gecko=change(it.gecko))})"Stored; effective values require browser readback." else "Change refused."}
    Text("Advanced Gecko settings",style=MaterialTheme.typography.titleLarge)
    Text("Runtime settings are global, including private browsing. Session settings are limited to the eligible selected normal tab. Stock means release our override, not reset browser preferences.")
    Text(if(c.allows(Feature.GECKO))"Gecko feature enabled" else "Gecko feature inactive; edits are stored only.")
    IcxEditorTabs(GeckoEditorSection.entries,section,{it.label}){section=it}
    if(section==GeckoEditorSection.PROFILES){
    ChoiceRow("Profile",g.selected,g.profiles.map{it.name}){v->update{it.choose(v)}}
    OutlinedTextField(name,{name=it.take(32)},label={Text("New profile name")},singleLine=true,modifier=Modifier.fillMaxWidth())
    OutlinedButton(onClick={update{it.add(name.trim())}},enabled=g.profiles.size<12&&name.trim().matches(Regex("[A-Za-z0-9][A-Za-z0-9 _-]{0,31}"))&&g.profiles.none{it.name==name.trim()}){Text("Clone current profile")}
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={review("Delete profile")},enabled=g.profiles.size>1){Text("Delete")}
        OutlinedButton(onClick={review("Reset profile")}){Text("Reset")}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={clipboard.setPrimaryClip(ClipData.newPlainText("IceravenX Gecko profiles",GeckoCodec.export(g)));message="Profiles copied, without debugging consent."}){Text("Export")}
        OutlinedButton(onClick={try{val raw=clipboard.primaryClip?.getItemAt(0)?.text?.toString()?:error("empty");imported=GeckoCodec.import(raw);review("Import profiles")}catch(_:Exception){message="Invalid or unsupported profile import."}}){Text("Review import")}
    }
    OutlinedButton(onClick={review("Restore previous Gecko profiles")}){Text("Restore previous profiles in safe mode")}
    }
    if(section==GeckoEditorSection.RUNTIME || section==GeckoEditorSection.SESSION){
    val scope=if(section==GeckoEditorSection.RUNTIME)GeckoScope.RUNTIME else GeckoScope.SESSION
    IcxNotice(if(scope==GeckoScope.RUNTIME)"Global runtime" else "Selected normal tab",if(scope==GeckoScope.RUNTIME)"Runtime overrides may affect private browsing." else "Private, locked or busy sessions are not overridden.")
    IcxSearch(query,{query=it},"Search Gecko controls")
    val keys=GeckoPresentation.keys(scope,query)
    if(keys.isEmpty())Text("No matching Gecko settings")
    keys.forEach{key->androidx.compose.runtime.key(key){
        OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("${key.label} · ${key.scope.name.lowercase()}",style=MaterialTheme.typography.titleMedium)
        val reading=GeckoPresentation.reading(c,report,key,System.currentTimeMillis())
        val requested=g.current.values[key]
        Text("Requested: ${requested?.label()?:"Stock"}")
        Text("Stock observed: ${reading?.stock?.label()?:"Unknown"}")
        Text("Effective observed: ${reading?.effective?.label()?:"Unknown"} · ${reading?.state?.name?:"Awaiting readback"}")
        when(key.kind){
            GeckoKind.BOOLEAN->{val options=if(key==GeckoKey.EXTENSION_PROCESS)listOf("Stock","On")else listOf("Stock","On","Off");ChoiceRow("Override",requested?.label()?:"Stock",options){v->update{it.edit(key,if(v=="Stock")null else GeckoValue.Flag(v=="On"))}}}
            GeckoKind.CHOICE->ChoiceRow("Override",(requested as? GeckoValue.Choice)?.name?:"Stock",listOf("Stock")+key.choices.filter{it!="VR"}.sorted()){v->update{it.edit(key,if(v=="Stock")null else GeckoValue.Choice(v))}}
            GeckoKind.FONT->{
                val valid=GeckoPresentation.font(scale)
                OutlinedTextField(scale,{scale=it.take(8)},label={Text("Scale (0.5–3.0)")},singleLine=true)
                if(valid!=null)Text("Illustrative web text preview",fontSize=(14f*valid).sp) else Text("Enter a finite value between 0.5 and 3.0")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={valid?.let{factor->update{it.edit(key,GeckoValue.Font(false,factor))}}},enabled=valid!=null){Text("Set")}
                    OutlinedButton(onClick={update{it.edit(key,null)}}){Text("Stock")}
                }
            }
            GeckoKind.UNAVAILABLE->Text("Unsupported on the admitted API. No write is attempted.")
        }
        }}
    }}
    }
    if(section==GeckoEditorSection.DEBUG){
    HorizontalDivider()
    Text("Remote debugging",style=MaterialTheme.typography.titleMedium)
    Text("Explicit global consent, maximum ten minutes. Profile exports never contain consent. Stock debugging enabled outside IceravenX is not disabled by us.")
    val debug=GeckoPresentation.reading(c,report,GeckoKey.REMOTE_DEBUG,System.currentTimeMillis())
    Text("Effective observed: ${debug?.effective?.label()?:"Unknown"} · ${debug?.state?.name?:"Awaiting readback"}")
    OutlinedButton(onClick={review("Enable temporary debugging")},enabled=c.allows(Feature.GECKO)){Text("Allow for ten minutes")}
    OutlinedButton(onClick={update{it.copy(debugUntil=0)}}){Text("Release debugging override")}
    }
    if(section==GeckoEditorSection.DIAGNOSTICS){
    Text("Performance and diagnostics",style=MaterialTheme.typography.titleLarge)
    Text("Optional suspension is limited to eligible inactive normal workspace tabs on actual memory pressure. No tab is closed. Counts report observed events, not proof of causation.")
    IcxToggleRow("Suspend on memory pressure", "Only eligible inactive normal workspace tabs",c.performance.suspendOnPressure,true){v->settings.update{require(it==c);it.edit(performance=it.performance.copy(suspendOnPressure=v))}}
    ChoiceRow("Minimum inactive minutes",c.performance.inactiveMinutes.toString(),listOf(5,10,15,30,60,120).map{it.toString()}){v->settings.update{require(it==c);it.edit(performance=it.performance.copy(inactiveMinutes=v.toInt()))}}
    CompanionDiagnosticCard(report) {
        if (report != null) clipboard.setPrimaryClip(ClipData.newPlainText("IceravenX sanitized diagnostics", AdvancedReportCodec.encode(report)))
    }
    Text("Browser update compatibility",style=MaterialTheme.typography.titleMedium)
    Text(browser)
    OutlinedButton(onClick={check++}){Text("Check installed browser identity")}
    Text("Timing measures module callbacks only; device comparison against stock Iceraven is a separate acceptance test. Standalone WebExtension diagnostics remain independent.")
    }
    if(message.isNotEmpty())Text(message)
    confirmation?.let{(action,expected)->AlertDialog(onDismissRequest={confirmation=null;imported=null},title={Text(action)},text={Text(when(action){"Enable temporary debugging"->"Debugging may expose browser internals to authorized debugging clients, including globally scoped private sessions. It expires after ten minutes. Continue only when necessary.";"Import profiles"->"Replace stored Gecko profiles with ${imported?.profiles?.joinToString{it.name}}. Enter safe mode; no debugging consent is imported.";else->"Change only stored IceravenX profiles. No browser data is deleted."})},confirmButton={TextButton(onClick={
        val ok=if(action=="Restore previous Gecko profiles")settings.restorePreviousGecko(expected) else settings.update{current->
            require(current==expected)
            when(action){
                "Delete profile"->current.edit(gecko=current.gecko.remove())
                "Reset profile"->current.edit(gecko=current.gecko.reset())
                "Import profiles"->current.edit(safeMode=true,gecko=requireNotNull(imported))
                "Enable temporary debugging"->{require(current.allows(Feature.GECKO));current.edit(gecko=current.gecko.copy(debugUntil=System.currentTimeMillis()+600000))}
                else->error("Unknown review")
            }
        }
        message=if(ok)"Stored; effective values require browser readback." else "Review expired or write refused. Review again.";confirmation=null;imported=null}){Text("Confirm")}},dismissButton={TextButton(onClick={confirmation=null;imported=null}){Text("Cancel")}})}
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
