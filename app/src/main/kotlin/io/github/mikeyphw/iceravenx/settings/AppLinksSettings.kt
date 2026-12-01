package io.github.mikeyphw.iceravenx.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import java.util.UUID

@Composable private fun <T> Choices(values: List<T>, value: T, label: (T)->String, change: (T)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        values.forEach { option -> FilterChip(selected=option==value,onClick={change(option)},label={Text(label(option))}) }
    }
}
@Composable private fun Flag(label: String, value: Boolean, onChange: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) { Text(label,Modifier.weight(1f));Switch(checked=value,onCheckedChange=onChange) }
}
@Composable internal fun AppLinksSettings(settings: SettingsController, c: Config) {
    val context=LocalContext.current
    val profile=c.links.current
    var notice by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var handlers by remember { mutableStateOf<List<AndroidLinkHandler>>(emptyList()) }
    var checked by remember { mutableStateOf<Set<LinkApp>>(emptySet()) }
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<LinkRule?>(null) }
    var mode by remember { mutableStateOf(LinkMode.ASK) }
    var domain by remember { mutableStateOf("") }
    var subdomains by remember { mutableStateOf(false) }
    var path by remember { mutableStateOf("") }
    var scheme by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("0") }
    var expires by remember { mutableStateOf("") }
    var preferred by remember { mutableStateOf<LinkApp?>(null) }
    var backup by remember { mutableStateOf("") }
    var importConfirm by remember { mutableStateOf(false) }
    var deleteProfile by remember { mutableStateOf(false) }
    var simulatePrivate by remember { mutableStateOf(false) }
    var simulateRedirect by remember { mutableStateOf(false) }
    var simulateGesture by remember { mutableStateOf(true) }
    var simulateManual by remember { mutableStateOf(false) }
    var decision by remember { mutableStateOf<LinkDecision?>(null) }
    var historyGeneration by remember { mutableIntStateOf(0) }
    val history=remember { context.getSharedPreferences(DiagnosticsProvider.HISTORY,Context.MODE_PRIVATE) }
    DisposableEffect(history) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,_-> historyGeneration++ }
        history.registerOnSharedPreferenceChangeListener(listener)
        onDispose { history.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val historyRows=remember(historyGeneration) { history.getString("entries","").orEmpty().lines().filter { it.isNotBlank() } }
    fun modify(change: (LinkProfile)->LinkProfile): Boolean = settings.update { old -> old.edit(links=old.links.edit(change(old.links.current))) }
    fun clearForm() { editing=null;checked=emptySet();preferred=null;domain="";path="";scheme="";port="";priority="0";expires="";subdomains=false;mode=LinkMode.ASK }
    fun discover(): List<AndroidLinkHandler> = AndroidLinkHandlers.discover(context,url)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Advanced App Links",style=MaterialTheme.typography.headlineSmall)
            Text("Controls eligible HTTP(S) destinations. Custom-scheme authentication and wallet flows keep their native behavior. A destination must still handle the original URL and match its current signer.")
            Text("Active profile: ${c.links.selected}")
            Choices(c.links.profiles.keys.sorted(),c.links.selected,{it}) { selected -> settings.update { it.edit(links=it.links.copy(selected=selected)) };clearForm() }
            OutlinedTextField(name,{name=it.take(32)},label={Text("New profile name")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={
                try { require(name !in c.links.profiles);require(settings.update { it.edit(links=LinkSettings(name,it.links.profiles+(name to it.links.current))) });name="";clearForm() }
                catch (_:Exception) { notice="Profile name invalid or limit reached." }
            },enabled=name.isNotBlank()){Text("Copy active profile")}
            OutlinedButton(onClick={deleteProfile=true},enabled=c.links.profiles.size>1){Text("Delete active profile")}
            HorizontalDivider()
            Text("Global policy",style=MaterialTheme.typography.titleMedium)
            Choices(LinkMode.entries,profile.global,{it.name.replace('_',' ')}) { v->modify { it.copy(global=v) } }
            Text("Private tabs: never remember or record history")
            Choices(PrivateLinks.entries,profile.privateMode,{it.name}) { v->modify { it.copy(privateMode=v) } }
            Flag("Emergency: keep managed web links in Iceraven",profile.emergency){v->modify { it.copy(emergency=v) }}
            Flag("Ask on user-initiated redirects (never auto-launch)",profile.redirectAsk){v->modify { it.copy(redirectAsk=v) }}
            Flag("Only allow signed applications on the allowlist",profile.allowOnly){v->modify { it.copy(allowOnly=v) }}
            HorizontalDivider()
            Text("Eligible handlers / simulator",style=MaterialTheme.typography.titleMedium)
            OutlinedTextField(url,{url=it.take(8192);handlers=emptyList();decision=null},label={Text("Exact HTTP(S) URL")},modifier=Modifier.fillMaxWidth())
            Button(onClick={try { require(WebTarget.parse(url)!=null);handlers=discover();notice=if(handlers.isEmpty())"No eligible non-browser handlers." else "${handlers.size} eligible components.";decision=null }catch(_:Exception){notice="Invalid URL or package query unavailable."}}){Text("Find installed handlers")}
            handlers.distinctBy { it.identity }.forEach { handler ->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(checked=handler.identity in checked,onCheckedChange={v->checked=if(v)checked+handler.identity else checked-handler.identity})
                    Column(Modifier.weight(1f)) { Text(handler.label);Text(handler.identity.pkg,style=MaterialTheme.typography.bodySmall);Text("Signer ${handler.identity.signer.take(16)}…",style=MaterialTheme.typography.bodySmall) }
                }
            }
            if(checked.isNotEmpty()) Text("Selected: ${checked.joinToString { it.pkg }}",style=MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={modify { p->p.copy(allow=p.allow.filterNot { old->checked.any { it.pkg==old.pkg } }.toSet()+checked) }},enabled=checked.isNotEmpty()){Text("Allow selected")}
                OutlinedButton(onClick={modify { p->p.copy(deny=p.deny.filterNot { old->checked.any { it.pkg==old.pkg } }.toSet()+checked) }},enabled=checked.isNotEmpty()){Text("Deny selected")}
            }
            (profile.allow+profile.deny).sortedBy { it.pkg }.forEach { app ->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("${app.pkg} · ${if(app in profile.deny) "DENY" else "ALLOW"}",Modifier.weight(1f));TextButton(onClick={modify{it.copy(allow=it.allow-app,deny=it.deny-app)}}){Text("Remove")}
                }
            }
            Flag("Simulate private tab",simulatePrivate){simulatePrivate=it}
            Flag("Simulate redirect",simulateRedirect){simulateRedirect=it}
            Flag("Simulate trusted gesture",simulateGesture){simulateGesture=it}
            Flag("Simulate explicit manual action",simulateManual){simulateManual=it}
            OutlinedButton(onClick={try {val h=discover();decision=AppLinksPolicy.decide(profile,LinkRequest(url,h.map{it.identity},AndroidLinkHandlers.default(context,url,h),true,simulatePrivate,simulateGesture,simulateRedirect,false,simulateManual))}catch(_:Exception){notice="Simulation refused."}}){Text("Simulate without launching")}
            decision?.let { d->Text("${d.action}: ${d.reason}\nRule: ${d.ruleId ?: "—"}\n${d.apps.joinToString { it.pkg }}") }
            HorizontalDivider()
            Text(if(editing==null)"Create / batch rules" else "Edit rule ${editing?.id}",style=MaterialTheme.typography.titleMedium)
            Text("No selected app = domain rule. Selected apps = per-app or domain + app rules. Path is an exact segment prefix, not regex. Higher precedence: temporary, URL pattern, domain + app, app, domain, global.")
            Choices(LinkMode.entries,mode,{it.name.replace('_',' ')}){mode=it;if(it !in setOf(LinkMode.ALWAYS,LinkMode.ASK))preferred=null}
            OutlinedTextField(domain,{domain=it.take(253)},label={Text("Domain (optional for app rule)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            TextButton(onClick={WebTarget.parse(url)?.let { domain=it.host }}){Text("Use inspected URL domain")}
            Flag("Include subdomains",subdomains){subdomains=it}
            OutlinedTextField(path,{path=it.take(1024)},label={Text("Path prefix (optional)")},modifier=Modifier.fillMaxWidth())
            Choices(listOf("","https","http"),scheme,{it.ifEmpty{"Any scheme"}}){scheme=it}
            OutlinedTextField(port,{port=it.take(5)},label={Text("Port (optional)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(priority,{priority=it.take(6)},label={Text("Priority −10000…10000")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(expires,{expires=it.take(16)},label={Text("Temporary expiry: minutes from now (blank = permanent)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            if(mode in setOf(LinkMode.ALWAYS,LinkMode.ASK)) {
                Text("Preferred alternative (must handle URL)")
                Choices(listOf<LinkApp?>(null)+handlers.map{it.identity}.distinct()+listOfNotNull(preferred).filter{v->handlers.none{it.identity==v}},preferred,{it?.pkg ?: "No preference"}){preferred=it}
            }
            Button(onClick={try {
                val apps=if(checked.isEmpty())listOf<LinkApp?>(null) else checked.sortedBy{it.pkg}
                require(editing==null || apps.size==1)
                val expiry=expires.takeIf{it.isNotBlank()}?.toLong()?.let{ require(it in 1..525600);Math.addExact(System.currentTimeMillis(),it*60000) }
                val rows=apps.map{app->LinkRule(editing?.id ?: UUID.randomUUID().toString(),mode,app,domain.ifEmpty{null},subdomains,path.ifEmpty{null},scheme.ifEmpty{null},port.ifEmpty{null}?.toInt(),priority.toInt(),expiry,preferred)}
                require(modify { p->rows.fold(p){value,rule->value.upsert(rule)} });clearForm()
            }catch(_:Exception){notice="Rule rejected: check scope, expiry, URL pattern, priority and identity."}}){Text(if(editing==null)"Save rule(s)" else "Update rule")}
            TextButton(onClick={clearForm()}){Text("Clear editor")}
            val conflicts=profile.conflicts()
            profile.rules.sortedWith(compareByDescending<LinkRule>{it.specificity}.thenByDescending{it.priority}.thenBy{it.id}).forEach { r ->
                HorizontalDivider()
                Text("${r.mode} · ${r.domain ?: "All domains"}${r.path.orEmpty()} · ${r.app?.pkg ?: "All apps"}")
                Text("Priority ${r.priority} · ${if(r.id in conflicts)"Conflict · " else ""}${if(r.active(System.currentTimeMillis()))"Active" else "Expired"}${r.preferred?.let{" · prefer ${it.pkg}"}.orEmpty()}",style=MaterialTheme.typography.bodySmall)
                Row { TextButton(onClick={editing=r;mode=r.mode;domain=r.domain.orEmpty();subdomains=r.subdomains;path=r.path.orEmpty();scheme=r.scheme.orEmpty();port=r.port?.toString().orEmpty();priority=r.priority.toString();expires=r.expiresAt?.let { ((it-System.currentTimeMillis()+59999)/60000).coerceAtLeast(1).toString() }.orEmpty();checked=setOfNotNull(r.app);preferred=r.preferred}){Text("Edit")};TextButton(onClick={modify{it.copy(rules=it.rules.filterNot{row->row.id==r.id})}}){Text("Remove")}}
            }
            HorizontalDivider()
            Text("Profiles and backup",style=MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick={try {val exported=LinkSettingsCodec.encode(c.links);backup=exported;(context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("IceravenX App Links configuration",exported));notice="Configuration copied (rules only)."}catch(_:Exception){notice="Export unavailable."}}){Text("Export profiles to clipboard")}
            OutlinedTextField(backup,{backup=it.take(LinkSettingsCodec.MAX)},label={Text("Paste exact exported configuration")},maxLines=4,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={try{LinkSettingsCodec.decode(backup);importConfirm=true}catch(_:Exception){notice="Invalid backup; no change."}},enabled=backup.isNotEmpty()){Text("Import profiles")}
            OutlinedButton(onClick={settings.restorePreviousLinks()}){Text("Restore previous link configuration")}
            HorizontalDivider()
            Text("Sanitized history",style=MaterialTheme.typography.titleMedium)
            Text("No URL, domain, package, query, tab ID or private-session events are recorded.",style=MaterialTheme.typography.bodySmall)
            historyRows.take(12).forEach { row -> Text(row,style=MaterialTheme.typography.bodySmall) }
            TextButton(onClick={history.edit().clear().apply()}){Text("Clear history")}
            if(notice.isNotEmpty())Text(notice)
        }
    }
    if(importConfirm)AlertDialog(onDismissRequest={importConfirm=false},title={Text("Import App Links profiles?")},text={Text("This replaces link configuration and enables safe mode. Review signer bindings before enabling again.")},confirmButton={TextButton(onClick={try{val value=LinkSettingsCodec.decode(backup);require(settings.update { it.edit(safeMode=true,links=value) });clearForm();notice="Imported in safe mode."}catch(_:Exception){notice="Import refused."};importConfirm=false}){Text("Import")}},dismissButton={TextButton(onClick={importConfirm=false}){Text("Cancel")}})
    if(deleteProfile)AlertDialog(onDismissRequest={deleteProfile=false},title={Text("Delete active profile?")},confirmButton={TextButton(onClick={settings.update { old->val remaining=old.links.profiles-old.links.selected;old.edit(links=LinkSettings(remaining.keys.sorted().first(),remaining)) };clearForm();deleteProfile=false}){Text("Delete")}},dismissButton={TextButton(onClick={deleteProfile=false}){Text("Cancel")}})
}
