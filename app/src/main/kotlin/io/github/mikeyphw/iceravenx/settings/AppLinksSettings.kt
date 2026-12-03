package io.github.mikeyphw.iceravenx.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*
import io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.LinkPage
import io.github.mikeyphw.iceravenx.foundation.RoutingPresentation.RuleFilter
import java.util.UUID

private data class LinkReview(val base:Config,val next:LinkSettings,val title:String,val description:String,
                              val safeMode:Boolean=false,val clearEditor:Boolean=false,val bound:Set<LinkApp> = emptySet())
@Composable private fun LinkFlag(label:String,value:Boolean,change:(Boolean)->Unit) =
    IcxToggleRow(label,"",value,true,change)

@Composable internal fun AppLinksSettings(settings: SettingsController, c: Config, visible:Boolean) {
    val context=LocalContext.current;val focus=LocalFocusManager.current
    val profile=c.links.current
    var page by remember { mutableStateOf(LinkPage.POLICY) }
    var notice by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var appQuery by remember { mutableStateOf("") }
    var handlers by remember { mutableStateOf<List<AndroidLinkHandler>>(emptyList()) }
    var checked by remember { mutableStateOf<Set<LinkApp>>(emptySet()) }
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<LinkRule?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var ruleQuery by remember { mutableStateOf("") }
    var ruleFilter by remember { mutableStateOf(RuleFilter.ALL) }
    var mode by remember { mutableStateOf(LinkMode.ASK) }
    var domain by remember { mutableStateOf("") }
    var subdomains by remember { mutableStateOf(false) }
    var path by remember { mutableStateOf("") }
    var scheme by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("0") }
    var expires by remember { mutableStateOf("") }
    var originalExpiryText by remember { mutableStateOf("") }
    var preferred by remember { mutableStateOf<LinkApp?>(null) }
    var backup by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<LinkReview?>(null) }
    var restore by remember { mutableStateOf<Config?>(null) }
    var simulatePrivate by remember { mutableStateOf(false) }
    var simulateRedirect by remember { mutableStateOf(false) }
    var simulateGesture by remember { mutableStateOf(true) }
    var simulateManual by remember { mutableStateOf(false) }
    var simUrl by remember { mutableStateOf("") }
    var decision by remember(c,simUrl,simulatePrivate,simulateRedirect,simulateGesture,simulateManual) { mutableStateOf<LinkDecision?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var historyGeneration by remember { mutableIntStateOf(0) }
    val history=remember { context.getSharedPreferences(DiagnosticsProvider.HISTORY,Context.MODE_PRIVATE) }
    DisposableEffect(history) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,_-> historyGeneration++ }
        history.registerOnSharedPreferenceChangeListener(listener)
        onDispose { history.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val historyRows=remember(historyGeneration) { history.getString("entries","").orEmpty().lines().filter { it.isNotBlank() } }
    fun clearForm() { editing=null;checked=emptySet();preferred=null;domain="";path="";scheme="";port="";priority="0";expires="";originalExpiryText="";subdomains=false;mode=LinkMode.ASK }
    fun move(target:LinkPage){focus.clearFocus(force=true);page=target;pending=null;restore=null}
    fun write(change:(LinkSettings)->LinkSettings):Boolean {
        val ok=visible&&settings.update { old -> require(old==c);old.edit(links=change(old.links)) }
        notice=if(ok)"Settings updated." else "Settings changed or write refused. Review current configuration."
        return ok
    }
    fun modify(change:(LinkProfile)->LinkProfile)=write{it.edit(change(it.current))}
    fun review(next:LinkSettings,title:String,description:String,clear:Boolean=false,safe:Boolean=false,bound:Set<LinkApp> = emptySet()){
        pending=LinkReview(c,next,title,description,safe,clear,bound)
    }
    LaunchedEffect(c.links.selected) { clearForm();editorOpen=false;handlers=emptyList();appQuery="" }
    LaunchedEffect(c.revision,visible) { pending=null;restore=null;decision=null }
    LaunchedEffect(visible,page) {
        now=System.currentTimeMillis()
        if(visible&&page==LinkPage.RULES)while(true){kotlinx.coroutines.delay(1000);now=System.currentTimeMillis()}
    }
    BackHandler(enabled=visible&&page!=LinkPage.POLICY){
        move(LinkPage.POLICY)
    }
    val rows=RoutingPresentation.linkRows(profile,now)
    IcxHeading("App links")
    IcxNotice("${c.links.selected} · ${RoutingPresentation.words(profile.global)}", "${rows.size} rules · ${rows.count{it.conflict}} conflicts · ${profile.allow.size} allowed · ${profile.deny.size} denied. Stored policy is separate from browser activation.")
    IcxEditorTabs(LinkPage.entries,page,{it.label},::move)
    if(notice.isNotEmpty())Text(notice,style=MaterialTheme.typography.bodyMedium)
    when(page){
        LinkPage.POLICY->{
            IcxHeading("Profiles")
            IcxEditorTabs(c.links.profiles.keys.sorted(),c.links.selected,{it}) { selected -> if(write{it.copy(selected=selected)})clearForm() }
            OutlinedTextField(name,{name=it.take(32)},label={Text("New profile name")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={try{require(name !in c.links.profiles);if(write{LinkSettings(name,it.profiles+(name to it.current))})name=""}catch(_:Exception){notice="Invalid or duplicate profile name."}},enabled=name.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Copy active profile")}
            OutlinedButton(onClick={try{val remaining=c.links.profiles-c.links.selected;review(LinkSettings(remaining.keys.sorted().first(),remaining),"Delete active profile?","Removes only ${c.links.selected}.",clear=true)}catch(_:Exception){notice="Profile deletion refused."}},enabled=c.links.profiles.size>1,modifier=Modifier.fillMaxWidth()){Text("Delete active profile")}
            IcxHeading("Global policy")
            Text("Controls eligible HTTP(S) destinations. Custom-scheme authentication and wallet flows keep their native behavior. A destination must still handle the original URL and match its current signer.")
            IcxEditorTabs(LinkMode.entries,profile.global,RoutingPresentation::words){v->modify{it.copy(global=v)}}
            Text("Private tabs: never remember or record history")
            IcxEditorTabs(PrivateLinks.entries,profile.privateMode,RoutingPresentation::words){v->modify{it.copy(privateMode=v)}}
            LinkFlag("Emergency: keep managed web links in Iceraven",profile.emergency){v->modify{it.copy(emergency=v)}}
            LinkFlag("Ask on user-initiated redirects (never auto-launch)",profile.redirectAsk){v->modify{it.copy(redirectAsk=v)}}
            LinkFlag("Only allow signed applications on the allowlist",profile.allowOnly){v->modify{it.copy(allowOnly=v)}}
        }
        LinkPage.APPS->{
            IcxHeading("Installed handlers")
            Text("Enter the exact HTTP(S) URL to discover eligible installed components. Selection does not launch an app or save a rule.")
            OutlinedTextField(url,{url=it.take(8192);handlers=emptyList();appQuery=""},label={Text("Exact HTTP(S) URL")},modifier=Modifier.fillMaxWidth())
            Button(onClick={try{require(WebTarget.parse(url)!=null);handlers=AndroidLinkHandlers.discover(context,url);notice=if(handlers.isEmpty())"No eligible non-browser handlers." else "${handlers.size} eligible components."}catch(_:Exception){handlers=emptyList();notice="Invalid URL or package query unavailable."}},modifier=Modifier.fillMaxWidth()){Text("Find installed handlers")}
            if(handlers.isNotEmpty())IcxSearch(appQuery,{appQuery=it},"Filter apps")
            val found=handlers.distinctBy{it.identity}.filter{RoutingPresentation.matches(appQuery,it.label,it.identity.pkg)}
            if(handlers.isNotEmpty()&&found.isEmpty())Text("No matching apps")
            found.forEach{h->
                OutlinedCard(Modifier.fillMaxWidth().toggleable(value=h.identity in checked,role=Role.Checkbox,onValueChange={v->checked=if(v)checked+h.identity else checked-h.identity})){
                    Row(Modifier.fillMaxWidth().heightIn(min=UiMetrics.TOUCH.dp).padding(UiMetrics.COMPACT.dp),verticalAlignment=Alignment.CenterVertically){
                        Checkbox(checked=h.identity in checked,onCheckedChange=null)
                        Column(Modifier.weight(1f)){Text(h.label.ifBlank{h.identity.pkg},style=MaterialTheme.typography.titleMedium);Text(h.identity.pkg,style=MaterialTheme.typography.bodySmall);Text("Signer ${h.identity.signer.take(16)}… · ${if(profile.admits(h.identity))"Policy eligible" else "Denied by policy"}",style=MaterialTheme.typography.bodySmall)}
                    }
                }
            }
            Text("${checked.size} selected${if(checked.isNotEmpty())" · ${checked.joinToString{it.pkg}}" else ""}",style=MaterialTheme.typography.bodyMedium)
            if(checked.isNotEmpty()){
                TextButton(onClick={checked=emptySet();preferred=null}){Text("Clear selection")}
                OutlinedButton(onClick={try{val selected=checked.toSet();require(selected.all{AndroidLinkHandlers.identity(context.packageManager,it.pkg)==it});review(c.links.edit(profile.copy(allow=profile.allow.filterNot{old->selected.any{it.pkg==old.pkg}}.toSet()+selected)),"Allow selected apps?",selected.joinToString("\n"){it.pkg}+"\nExisting deny rules still take precedence.",bound=selected)}catch(_:Exception){notice="A selected signer changed or selection is invalid."}},modifier=Modifier.fillMaxWidth()){Text("Review allowlist change")}
                OutlinedButton(onClick={try{val selected=checked.toSet();require(selected.all{AndroidLinkHandlers.identity(context.packageManager,it.pkg)==it});review(c.links.edit(profile.copy(deny=profile.deny.filterNot{old->selected.any{it.pkg==old.pkg}}.toSet()+selected)),"Deny selected apps?",selected.joinToString("\n"){it.pkg},bound=selected)}catch(_:Exception){notice="A selected signer changed or selection is invalid."}},modifier=Modifier.fillMaxWidth()){Text("Review denylist change")}
                Button(onClick={editorOpen=true;move(LinkPage.RULES)},modifier=Modifier.fillMaxWidth()){Text("Use selection in rule editor")}
            }
            IcxHeading("Stored app policy")
            (profile.allow+profile.deny).sortedBy{it.pkg}.forEach{app->
                OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(UiMetrics.CONTENT.dp)){
                    Text(app.pkg,style=MaterialTheme.typography.titleMedium);Text(if(app in profile.deny)"Denied" else "Allowed",style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={review(c.links.edit(profile.copy(allow=profile.allow-app,deny=profile.deny-app)),"Remove app binding?",app.pkg)}){Text("Remove binding")}
                } }
            }
        }
        LinkPage.RULES->{
            IcxHeading("Rules")
            Text("Higher precedence: temporary, URL pattern, domain + app, app, domain, global. Conflicts are reported by the existing policy engine.",style=MaterialTheme.typography.bodyMedium)
            if(!editorOpen){
                Button(onClick={clearForm();editorOpen=true},modifier=Modifier.fillMaxWidth()){Text("New rule")}
                IcxSearch(ruleQuery,{ruleQuery=it},"Search rules")
                IcxEditorTabs(RuleFilter.entries,ruleFilter,{it.label}){ruleFilter=it}
                val shown=RoutingPresentation.filter(rows,ruleQuery,ruleFilter)
                Text("${shown.size} of ${rows.size} rules")
                if(shown.isEmpty())IcxNotice("No matching rules","Create a rule or adjust the filters.")
                shown.forEach{row->val r=profile.rules.first{it.id==row.id};IcxRuleCard(row,onEdit={editing=r;mode=r.mode;domain=r.domain.orEmpty();subdomains=r.subdomains;path=r.path.orEmpty();scheme=r.scheme.orEmpty();port=r.port?.toString().orEmpty();priority=r.priority.toString();expires=r.expiresAt?.let{((it-System.currentTimeMillis()+59999)/60000).coerceAtLeast(1).toString()}.orEmpty();originalExpiryText=expires;checked=setOfNotNull(r.app);preferred=r.preferred;editorOpen=true},onRemove={review(c.links.edit(profile.copy(rules=profile.rules.filterNot{it.id==r.id})),"Remove rule?",row.scope+"\n"+row.title)})}
            }else{
                IcxNotice(if(editing==null)"New rule" else "Edit rule", "No selected app = domain rule. Select apps for per-app or domain + app rules. Path is an exact segment prefix, not regex.")
                Text("1 · Action",style=MaterialTheme.typography.titleMedium)
                IcxEditorTabs(LinkMode.entries,mode,RoutingPresentation::words){mode=it;if(it !in setOf(LinkMode.ALWAYS,LinkMode.ASK))preferred=null}
                Text("2 · Match",style=MaterialTheme.typography.titleMedium)
                OutlinedTextField(domain,{domain=it.take(253)},label={Text("Domain (optional for app rule)")},singleLine=true,modifier=Modifier.fillMaxWidth())
                TextButton(onClick={WebTarget.parse(url)?.let{domain=it.host}},enabled=WebTarget.parse(url)!=null){Text("Use inspected URL domain")}
                LinkFlag("Include subdomains",subdomains){subdomains=it}
                OutlinedTextField(path,{path=it.take(1024)},label={Text("Path prefix (optional)")},modifier=Modifier.fillMaxWidth())
                IcxEditorTabs(listOf("","https","http"),scheme,{it.ifEmpty{"Any scheme"}}){scheme=it}
                OutlinedTextField(port,{port=it.take(5)},label={Text("Port (optional)")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Text("Apps: ${checked.joinToString{it.pkg}.ifEmpty{"All apps"}}")
                OutlinedButton(onClick={move(LinkPage.APPS)},modifier=Modifier.fillMaxWidth()){Text("Choose installed apps")}
                TextButton(onClick={checked=emptySet()}){Text("Match all apps")}
                Text("3 · Precedence & destination",style=MaterialTheme.typography.titleMedium)
                OutlinedTextField(priority,{priority=it.take(6)},label={Text("Priority −10000…10000")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(expires,{expires=it.take(16)},label={Text("Expiry in minutes (blank = permanent)")},singleLine=true,modifier=Modifier.fillMaxWidth())
                if(editing?.expiresAt!=null&&expires==originalExpiryText)Text("Existing absolute expiry retained unless edited.",style=MaterialTheme.typography.bodySmall)
                if(mode in setOf(LinkMode.ALWAYS,LinkMode.ASK)){
                    Text("Preferred alternative (must handle URL)")
                    IcxEditorTabs((listOf<LinkApp?>(null)+handlers.map{it.identity}+listOfNotNull(preferred)).distinct(),preferred,{it?.pkg?:"No preference"}){preferred=it}
                }
                Button(onClick={try{
                    val original=editing;require(original==null||profile.rules.any{it==original})
                    val apps=if(checked.isEmpty())listOf<LinkApp?>(null) else checked.sortedBy{it.pkg};require(original==null||apps.size==1)
                    val expiry=if(original!=null&&expires==originalExpiryText)original.expiresAt else expires.takeIf{it.isNotBlank()}?.toLong()?.let{require(it in 1..525600);Math.addExact(System.currentTimeMillis(),it*60000)}
                    val rules=apps.map{app->LinkRule(original?.id?:UUID.randomUUID().toString(),mode,app,domain.ifEmpty{null},subdomains,path.ifEmpty{null},scheme.ifEmpty{null},port.ifEmpty{null}?.toInt(),priority.toInt(),expiry,preferred)}
                    val next=rules.fold(profile){p,r->p.upsert(r)};val preview=RoutingPresentation.linkRows(next,System.currentTimeMillis()).filter{row->rules.any{it.id==row.id}}
                    review(c.links.edit(next),"Save ${rules.size} rule(s)?",preview.joinToString("\n\n"){"${it.title} · ${it.scope}\n${it.detail}${if(it.conflict)" · CONFLICT" else ""}"},clear=true,bound=(apps.filterNotNull()+listOfNotNull(preferred)).toSet())
                }catch(_:Exception){notice="Rule rejected: check scope, expiry, priority, app identity or a changed rule."}},modifier=Modifier.fillMaxWidth()){Text("Review rule")}
                OutlinedButton(onClick={clearForm();editorOpen=false},modifier=Modifier.fillMaxWidth()){Text("Discard editor")}
            }
        }
        LinkPage.SIMULATOR->{
            IcxHeading("Simulator")
            Text("Read-only decision using the selected profile and currently installed handlers. No app is launched and no history is recorded.")
            OutlinedTextField(simUrl,{simUrl=it.take(8192)},label={Text("Test HTTP(S) URL")},modifier=Modifier.fillMaxWidth())
            LinkFlag("Private tab",simulatePrivate){simulatePrivate=it};LinkFlag("Redirect",simulateRedirect){simulateRedirect=it};LinkFlag("Trusted user gesture",simulateGesture){simulateGesture=it};LinkFlag("Explicit manual action",simulateManual){simulateManual=it}
            Button(onClick={decision=null;try{require(WebTarget.parse(simUrl)!=null);val h=AndroidLinkHandlers.discover(context,simUrl);decision=AppLinksPolicy.decide(profile,LinkRequest(simUrl,h.map{it.identity},AndroidLinkHandlers.default(context,simUrl,h),true,simulatePrivate,simulateGesture,simulateRedirect,false,simulateManual))}catch(_:Exception){notice="Simulation refused."}},modifier=Modifier.fillMaxWidth()){Text("Simulate without launching")}
            decision?.let{d->IcxNotice(RoutingPresentation.words(d.action),"${d.reason}\nRule: ${d.ruleId?:"None"}\n${d.apps.joinToString{it.pkg}}")}
        }
        LinkPage.BACKUP->{
            IcxHeading("Profiles and backup")
            OutlinedButton(onClick={try{val exported=LinkSettingsCodec.encode(c.links);backup=exported;(context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("IceravenX App Links configuration",exported));notice="Configuration copied (rules only)."}catch(_:Exception){notice="Export unavailable."}},modifier=Modifier.fillMaxWidth()){Text("Export profiles to clipboard")}
            OutlinedTextField(backup,{backup=it.take(LinkSettingsCodec.MAX)},label={Text("Paste exact exported configuration")},maxLines=4,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={try{review(LinkSettingsCodec.decode(backup),"Import App Links profiles?","Replaces link configuration and enables safe mode. Review signer bindings before enabling again.",clear=true,safe=true)}catch(_:Exception){notice="Invalid backup; no change."}},enabled=backup.isNotEmpty(),modifier=Modifier.fillMaxWidth()){Text("Review import")}
            OutlinedButton(onClick={restore=c},modifier=Modifier.fillMaxWidth()){Text("Restore previous link configuration")}
            IcxHeading("Sanitized history")
            Text("No URL, domain, package, query, tab ID or private-session events are recorded.",style=MaterialTheme.typography.bodySmall)
            historyRows.take(12).forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
            TextButton(onClick={history.edit().clear().apply()}){Text("Clear history")}
        }
    }
    pending?.takeIf{visible&&it.base==c}?.let{review->IcxEditorReview(review.title,review.description,onConfirm={
        pending=null;val ok=visible&&settings.update{old->require(old==review.base);require(review.bound.all{AndroidLinkHandlers.identity(context.packageManager,it.pkg)==it});old.edit(safeMode=old.safeMode||review.safeMode,links=review.next)}
        notice=if(ok)"Settings updated." else "Configuration changed or write refused. Review again."
        if(ok&&review.clearEditor){clearForm();editorOpen=false}
    },onDismiss={pending=null})}
    restore?.takeIf{visible&&it==c}?.let{reviewed->IcxEditorReview("Restore previous link configuration?","Restores the previous valid settings in safe mode.",onConfirm={restore=null;val ok=settings.restorePreviousLinks(reviewed);notice=if(ok)"Previous profiles restored in safe mode." else "Restore refused; current settings retained.";if(ok){clearForm();editorOpen=false}},onDismiss={restore=null})}
}
