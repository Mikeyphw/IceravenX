package io.github.mikeyphw.iceravenx.foundation

import java.io.File
import java.nio.file.Files

/** Actual common JVM behavior, invoked both by hosted JUnit and direct kotlinc qualification. */
object FoundationCases {
    private val enabled = Config(1, true, false, 0, setOf(Feature.LIFECYCLE, Feature.RELOAD))
    private val permitted = RouteContext(true, false, false, true)
    private fun checkEq(expected: Any?, actual: Any?) { check(expected == actual) { "expected=$expected actual=$actual" } }
    private fun refusal(block: () -> Unit) { var refused = false; try { block() } catch (_: Exception) { refused = true }; check(refused) }
    private class MemoryStore : RecoveryStore {
        val entries = mutableMapOf<Feature, RecoveryState>()
        override fun read(feature: Feature) = entries[feature]
        override fun write(feature: Feature, state: RecoveryState) { entries[feature] = state }
    }
    private class Fixture(private val fail: Set<Feature> = emptySet(), private val unsupported: Set<Feature> = emptySet(), val store: MemoryStore = MemoryStore()) {
        val installed = mutableListOf<Feature>(); val removed = mutableListOf<Feature>()
        val registry = HookRegistry(HookInstaller { feature ->
            installed += feature
            if (feature in fail) error("injected install failure")
            if (feature in unsupported) null else HookHandle { removed += feature }
        }, store) { _, _ -> }
    }
    class ReflectionFixture { fun exact(value: String): String = value; fun exact(): Int = 1 }
    private val rule = RouteRule("sample", "example.org", true, "/watch", 10, RouteAction.EXTERNAL)
    private fun decision(url: String, rules: List<RouteRule> = listOf(rule), context: RouteContext = permitted) = Routing.decide(url, rules, context)
    private val appA=LinkApp("com.example.video","a".repeat(64))
    private val appB=LinkApp("com.example.alt","b".repeat(64))
    private val linksUrl="https://example.org/watch/1?token=a%2Bb#f"
    private val linkReq=LinkRequest(linksUrl,listOf(appA),appA,true,false,true,false,false,now=1000)
    private val always=LinkProfile(global=LinkMode.ALWAYS)
    private fun links(p: LinkProfile, request: LinkRequest=linkReq)=AppLinksPolicy.decide(p,request)
    private val publicUrl="https://example.org/files/movie.mp4"
    private val selector=UrlSelector("https","example.org",true,path="/files")
    private val request=NavigationRequest(publicUrl,null,true,false,true,false,false,false)
    private val downloadRequest=DownloadRequest(publicUrl,"video/mp4","movie.mp4",4,false,true,false)
    private val downloadRule=DownloadRule("managed",selector,DownloadDestination.MANAGED)
    private fun route(action:NavigationAction,argument:String="",confirm:Boolean=true,app:LinkApp?=null)=NavigationRule("route",selector,action,argument=argument,confirm=confirm,app=app)
    private fun nav(rule:NavigationRule,r:NavigationRequest=request)=NavigationPolicy.decide(B03Profile(routes=listOf(rule)),r)
    private fun dl(rule:DownloadRule=downloadRule,r:DownloadRequest=downloadRequest)=DownloadPolicy.decide(B03Profile(downloads=listOf(rule)),r)
    private class Response(url:String,private val status:Int,private val body:ByteArray,private val headers:Map<String,String>):java.net.HttpURLConnection(java.net.URI(url).toURL()){
        val sent=mutableMapOf<String,String>()
        override fun connect(){};override fun disconnect(){};override fun usingProxy()=false
        override fun getResponseCode()=status
        override fun getHeaderField(name:String?)=headers[name]
        override fun getInputStream():java.io.InputStream=java.io.ByteArrayInputStream(body)
        override fun setRequestProperty(key:String,value:String){sent[key]=value}
    }
    private fun transfer(max:Long=0,block:(TransferSpec,File)->Unit){val dir=Files.createTempDirectory("icx-b03").toFile();try{block(TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Downloads",maxBytes=max),File(dir,"part"))}finally{dir.deleteRecursively()}}
    private fun reason(expected:String,block:()->Unit){try{block();error("expected refusal") }catch(e:TransferRefused){checkEq(expected,e.reasonCode)}}
    val cases: Map<String, () -> Unit> = linkedMapOf(
        "default_disabled" to { check(!Config().allows(Feature.LIFECYCLE)); check(Config().safeMode) },
        "config_roundtrip" to { checkEq(enabled, ConfigCodec.decode(ConfigCodec.encode(enabled))) },
        "config_empty_features" to { checkEq(Config(), ConfigCodec.decode(ConfigCodec.encode(Config()))) },
        "config_legacy_migration" to { val c = ConfigCodec.decode("0|1|RELOAD"); check(c.enabled && c.safeMode); checkEq(setOf(Feature.RELOAD),c.features) },
        "config_unknown_version" to { checkEq(null, ConfigCodec.safeDecode("2|0|1|0|0|RELOAD")) },
        "config_unknown_feature" to { checkEq(null, ConfigCodec.safeDecode("1|1|1|0|0|TASKER")) },
        "config_duplicate_feature" to { checkEq(null, ConfigCodec.safeDecode("1|1|1|0|0|RELOAD,RELOAD")) },
        "config_bad_flag" to { checkEq(null, ConfigCodec.safeDecode("1|1|2|0|0|RELOAD")) },
        "config_bad_revision" to { checkEq(null, ConfigCodec.safeDecode("1|-1|1|0|0|RELOAD")) },
        "config_oversize" to { checkEq(null, ConfigCodec.safeDecode("a".repeat(257))) },
        "config_reset_epoch" to { val c = enabled.edit(resetRecovery=true); checkEq(2L,c.revision); checkEq(1L,c.recoveryEpoch) },
        "target_correct" to { check(TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE,true,false)) },
        "target_wrong_package" to { check(!TargetProfile.allowsProcess("other",TargetProfile.PACKAGE,true,false)) },
        "target_secondary_process" to { check(!TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE+":tab",true,false)) },
        "target_system_server" to { check(!TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE,true,true)) },
        "target_not_first" to { check(!TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE,false,false)) },
        "target_digest_and_splits" to { check(TargetProfile.allowsArtifact(TargetProfile.SHA256,false));check(!TargetProfile.allowsArtifact(TargetProfile.SHA256,true));check(!TargetProfile.allowsArtifact("0".repeat(64),false)) },
        "reflection_exact_overload" to {
            val clazz=ReflectionFixture::class.java;val m=clazz.getDeclaredMethod("exact",String::class.java)
            val spec=MethodSpec(clazz.name,"exact",listOf("java.lang.String"),"java.lang.String",m.dexSignature(),m.modifiers)
            checkEq(m,spec.named(clazz.classLoader));check(!spec.accepts(clazz.getDeclaredMethod("exact")))
        },
        "reflection_reject_wrong_signature" to {
            val clazz=ReflectionFixture::class.java;val m=clazz.getDeclaredMethod("exact")
            val spec=MethodSpec(clazz.name,"exact",emptyList(),"int",m.dexSignature()+"X",m.modifiers);checkEq(null,spec.named(clazz.classLoader))
        },
        "routing_preserve_query" to { val u="https://EXAMPLE.org/watch?sig=a%2Bb&x=1#f";checkEq(u,WebTarget.parse(u)?.original);checkEq(RouteAction.EXTERNAL,decision(u).action) },
        "routing_private" to { checkEq("SECURITY_RESTRICTION",decision("https://example.org/watch",context=permitted.copy(privateContext=true)).reason) },
        "routing_emergency" to { checkEq(RouteAction.BROWSER,decision("https://example.org/watch",context=permitted.copy(emergency=true)).action) },
        "routing_denied" to { checkEq(RouteAction.BROWSER,decision("https://example.org/watch",context=permitted.copy(externalAllowed=false)).action) },
        "routing_gesture_required" to { checkEq(RouteAction.ASK,decision("https://example.org/watch",context=permitted.copy(trustedUserGesture=false)).action) },
        "routing_userinfo_rejected" to { checkEq(null,WebTarget.parse("https://example.org@evil.org/watch")) },
        "routing_non_web_rejected" to { checkEq(null,WebTarget.parse("intent://example.org/#Intent;end")) },
        "routing_encoded_control_rejected" to { checkEq(null,WebTarget.parse("https://example.org/%0a")) },
        "routing_subdomain_match" to { checkEq(RouteAction.EXTERNAL,decision("https://sub.example.org/watch/1").action) },
        "routing_domain_boundary" to { checkEq(RouteAction.BROWSER,decision("https://notexample.org/watch").action) },
        "routing_path_boundary" to { checkEq(RouteAction.BROWSER,decision("https://example.org/watchlist").action) },
        "routing_priority" to { val other=rule.copy(id="block",priority=11,action=RouteAction.BROWSER);checkEq("block",decision("https://example.org/watch",listOf(rule,other)).ruleId) },
        "routing_stable_tie" to { val other=rule.copy(id="a",action=RouteAction.ASK);checkEq("a",decision("https://example.org/watch",listOf(rule,other)).ruleId);checkEq("a",decision("https://example.org/watch",listOf(other,rule)).ruleId) },
        "routing_duplicate_id" to { checkEq("INVALID_RULE_SET",decision("https://example.org/watch",listOf(rule,rule)).reason) },
        "routing_invalid_rule" to { refusal { RouteRule("bad","example.org@evil.org") } },
        "recovery_incomplete_threshold" to { val a=RecoveryState(0).begin(0);val b=a.begin(0);val c=b.begin(0);check(a.pending&&b.pending&&c.quarantined&&!c.pending) },
        "recovery_reset_epoch" to { checkEq(RecoveryState(4,0,true),RecoveryState(3,2,false).begin(4)) },
        "recovery_epoch_rollback" to { refusal { RecoveryState(3).begin(2) } },
        "recovery_corrupt" to { refusal { RecoveryState.decode("1|0|99|1") } },
        "recovery_disk_roundtrip" to {
            val root=Files.createTempDirectory("icx-test-").toFile();try { val dir=File(root,"recovery");val store=FileRecoveryStore(dir);val s=RecoveryState(0,1,true);store.write(Feature.RELOAD,s);checkEq(s,FileRecoveryStore(dir).read(Feature.RELOAD));checkEq(null,store.read(Feature.LIFECYCLE)) } finally { root.deleteRecursively() }
        },
        "registry_independent_activation" to { val f=Fixture();f.registry.reconcile(enabled.copy(features=setOf(Feature.RELOAD)));check(!f.registry.active(Feature.LIFECYCLE));check(f.registry.active(Feature.RELOAD));checkEq(listOf(Feature.RELOAD),f.installed) },
        "registry_failure_isolation" to { val f=Fixture(fail=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);checkEq(HookStatus.FAILED,f.registry.snapshot()[Feature.LIFECYCLE]);check(f.registry.active(Feature.RELOAD)) },
        "registry_unsupported_isolation" to { val f=Fixture(unsupported=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);checkEq(HookStatus.UNSUPPORTED,f.registry.snapshot()[Feature.LIFECYCLE]);check(f.registry.active(Feature.RELOAD)) },
        "registry_disable_and_reenable" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(enabled=false));checkEq(2,f.removed.size);check(!f.registry.active(Feature.RELOAD));f.registry.reconcile(enabled.edit(enabled=false).edit(enabled=true));check(f.registry.active(Feature.RELOAD));checkEq(4,f.installed.size) },
        "registry_safe_mode" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(safeMode=true));check(!f.registry.active(Feature.RELOAD));checkEq(2,f.removed.size) },
        "registry_corrupt_config_fail_closed" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(null);check(!f.registry.active(Feature.RELOAD));checkEq(2,f.removed.size);f.registry.reconcile(enabled);check(f.registry.active(Feature.RELOAD)) },
        "registry_stale_revision" to { val f=Fixture();f.registry.reconcile(enabled.edit());f.registry.reconcile(enabled);check(!f.registry.active(Feature.RELOAD)) },
        "registry_equal_revision_tamper" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled.copy(features=emptySet()));check(!f.registry.active(Feature.RELOAD)) },
        "registry_no_duplicate_install" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled);checkEq(2,f.installed.size) },
        "registry_crash_quarantine_and_reset" to {
            val store=MemoryStore();store.entries[Feature.LIFECYCLE]=RecoveryState(0,1,true);val f=Fixture(store=store);f.registry.reconcile(enabled);checkEq(HookStatus.QUARANTINED,f.registry.snapshot()[Feature.LIFECYCLE]);check(f.registry.active(Feature.RELOAD));f.registry.reconcile(enabled.edit(resetRecovery=true));check(f.registry.active(Feature.LIFECYCLE))
        },
        "registry_unsupported_survives_toggle" to { val f=Fixture(unsupported=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(enabled=false));f.registry.reconcile(enabled.edit(enabled=false).edit(enabled=true));checkEq(HookStatus.UNSUPPORTED,f.registry.snapshot()[Feature.LIFECYCLE]);checkEq(1,f.installed.count { it==Feature.LIFECYCLE }) },
        "registry_failure_survives_toggle" to { val f=Fixture(fail=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(enabled=false));f.registry.reconcile(enabled.edit(enabled=false).edit(enabled=true));checkEq(HookStatus.FAILED,f.registry.snapshot()[Feature.LIFECYCLE]);checkEq(1,f.installed.count { it==Feature.LIFECYCLE }) },
        "registry_corrupt_journal_explicit_reset" to {
            val root=Files.createTempDirectory("icx-test-").toFile();try { val dir=File(root,"recovery");dir.mkdir();File(dir,"RELOAD.state").writeText("corrupt");val store=FileRecoveryStore(dir);val r=HookRegistry(HookInstaller { HookHandle {} },store){_,_->};r.reconcile(enabled);check(!r.active(Feature.RELOAD));check(r.active(Feature.LIFECYCLE));r.reconcile(enabled.edit(resetRecovery=true));check(r.active(Feature.RELOAD)) } finally { root.deleteRecursively() }
        },
        "registry_callback_failure" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.callbackFailure(Feature.RELOAD);check(!f.registry.active(Feature.RELOAD));check(f.registry.active(Feature.LIFECYCLE));checkEq(1,f.store.entries[Feature.RELOAD]?.failures) },
        "registry_callback_recovery" to { val store=MemoryStore();store.entries[Feature.RELOAD]=RecoveryState(0,1,false);val f=Fixture(store=store);f.registry.reconcile(enabled);checkEq(1,store.entries[Feature.RELOAD]?.failures);f.registry.callbackSuccess(Feature.RELOAD);checkEq(0,store.entries[Feature.RELOAD]?.failures) },
        "links_global_default" to { checkEq(LinkAction.NATIVE,links(LinkProfile()).action) },
        "links_global_always" to { checkEq(LinkAction.LAUNCH,links(always).action) },
        "links_global_ask" to { checkEq(LinkAction.ASK,links(LinkProfile(global=LinkMode.ASK)).action) },
        "links_global_never" to { checkEq(LinkAction.BROWSER,links(LinkProfile(global=LinkMode.NEVER)).action) },
        "links_manual_only_auto" to { checkEq(LinkReason.MANUAL_ONLY,links(LinkProfile(global=LinkMode.MANUAL_ONLY)).reason) },
        "links_manual_only_manual" to { checkEq(LinkAction.ASK,links(LinkProfile(global=LinkMode.MANUAL_ONLY),linkReq.copy(manual=true)).action) },
        "links_manual_never" to { checkEq(LinkAction.BROWSER,links(LinkProfile(global=LinkMode.NEVER),linkReq.copy(manual=true)).action) },
        "links_private_default_block" to { checkEq(LinkReason.PRIVATE_BLOCK,links(always,linkReq.copy(privateSession=true)).reason) },
        "links_private_ask" to { val d=links(always.copy(privateMode=PrivateLinks.ASK),linkReq.copy(privateSession=true));checkEq(LinkAction.ASK,d.action);checkEq(LinkReason.PRIVATE_CONFIRM,d.reason) },
        "links_private_no_gesture" to { checkEq(LinkAction.BROWSER,links(always.copy(privateMode=PrivateLinks.ASK),linkReq.copy(privateSession=true,gesture=false)).action) },
        "links_emergency_even_manual" to { checkEq(LinkReason.EMERGENCY,links(always.copy(emergency=true),linkReq.copy(manual=true)).reason) },
        "links_unknown_session" to { checkEq(LinkReason.UNKNOWN_SESSION,links(always,linkReq.copy(knownSession=false)).reason) },
        "links_subframe" to { checkEq(LinkReason.SUBFRAME,links(always,linkReq.copy(subframe=true)).reason) },
        "links_redirect_protected" to { checkEq(LinkReason.REDIRECT_BLOCK,links(always,linkReq.copy(redirect=true)).reason) },
        "links_redirect_ask_only" to { checkEq(LinkAction.ASK,links(always.copy(redirectAsk=true),linkReq.copy(redirect=true)).action) },
        "links_redirect_gesture_required" to { checkEq(LinkAction.BROWSER,links(always.copy(redirectAsk=true),linkReq.copy(redirect=true,gesture=false)).action) },
        "links_gesture_required" to { checkEq(LinkReason.GESTURE_REQUIRED,links(always,linkReq.copy(gesture=false)).reason) },
        "links_invalid_web_target" to { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="https://name@example.org/")).reason) },
        "links_invalid_scheme" to { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="intent://example.org/#Intent;end")).reason) },
        "links_invalid_port" to { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="https://example.org:0/")).reason) },
        "links_preserve_signed_url" to { checkEq(linksUrl,WebTarget.parse(linksUrl)?.original) },
        "links_missing_handler" to { checkEq(LinkReason.NO_HANDLER,links(always,linkReq.copy(apps=emptyList())).reason) },
        "links_signer_change" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ALWAYS,app=appA)));checkEq(LinkReason.IDENTITY_CHANGED,links(p,linkReq.copy(apps=listOf(appA.copy(signer="c".repeat(64))))).reason) },
        "links_allowlist_identity" to { checkEq(LinkReason.APP_DENIED,links(always.copy(allowOnly=true,allow=setOf(appB))).reason);checkEq(LinkAction.LAUNCH,links(always.copy(allowOnly=true,allow=setOf(appA))).action) },
        "links_denylist_wins" to { checkEq(LinkReason.APP_DENIED,links(always.copy(allowOnly=true,allow=setOf(appA),deny=setOf(appA)),linkReq.copy(manual=true)).reason) },
        "links_denylist_blocks_rotated_signer" to { checkEq(LinkReason.APP_DENIED,links(always.copy(deny=setOf(appA)),linkReq.copy(apps=listOf(appA.copy(signer="c".repeat(64))))).reason) },
        "links_app_over_domain" to { val p=LinkProfile(rules=listOf(LinkRule("d",LinkMode.NEVER,domain="example.org",priority=100),LinkRule("a",LinkMode.ALWAYS,app=appA)));checkEq("a",links(p).ruleId);checkEq(LinkAction.LAUNCH,links(p).action) },
        "links_domain_app_over_app" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ALWAYS,app=appA,priority=100),LinkRule("da",LinkMode.ASK,app=appA,domain="example.org")));checkEq("da",links(p).ruleId);checkEq(LinkAction.ASK,links(p).action) },
        "links_pattern_over_domain_app" to { val p=LinkProfile(rules=listOf(LinkRule("da",LinkMode.ALWAYS,app=appA,domain="example.org",priority=100),LinkRule("p",LinkMode.ASK,domain="example.org",path="/watch")));checkEq("p",links(p).ruleId) },
        "links_pattern_segment_boundary" to { val p=LinkProfile(rules=listOf(LinkRule("p",LinkMode.ALWAYS,domain="example.org",path="/watch")));checkEq(LinkAction.NATIVE,links(p,linkReq.copy(url="https://example.org/watchlist")).action) },
        "links_pattern_domain_boundary" to { val p=LinkProfile(rules=listOf(LinkRule("p",LinkMode.ALWAYS,domain="example.org",subdomains=true)));checkEq(LinkAction.NATIVE,links(p,linkReq.copy(url="https://badexample.org/")).action);checkEq(LinkAction.LAUNCH,links(p,linkReq.copy(url="https://sub.example.org/")).action) },
        "links_scheme_port_match" to { val p=LinkProfile(rules=listOf(LinkRule("p",LinkMode.ALWAYS,domain="example.org",scheme="https",port=8443)));checkEq(LinkAction.NATIVE,links(p).action);checkEq(LinkAction.LAUNCH,links(p,linkReq.copy(url="https://example.org:8443/watch")).action) },
        "links_temporary_precedence" to { val p=always.copy(rules=listOf(LinkRule("t",LinkMode.ASK,expiresAt=2000),LinkRule("p",LinkMode.ALWAYS,domain="example.org",path="/watch")));checkEq(LinkReason.TEMPORARY,links(p).reason);checkEq("p",links(p,linkReq.copy(now=2000)).ruleId) },
        "links_temporary_private_no_bypass" to { val p=always.copy(rules=listOf(LinkRule("t",LinkMode.ALWAYS,expiresAt=2000)));checkEq(LinkReason.PRIVATE_BLOCK,links(p,linkReq.copy(privateSession=true)).reason) },
        "links_priority" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ASK,app=appA),LinkRule("b",LinkMode.ALWAYS,app=appA,priority=1)));checkEq("b",links(p).ruleId) },
        "links_tie_deterministic_and_conflict" to { val p=LinkProfile(rules=listOf(LinkRule("b",LinkMode.ALWAYS,app=appA),LinkRule("a",LinkMode.ASK,app=appA)));checkEq("a",links(p).ruleId);checkEq(setOf("a","b"),p.conflicts());checkEq("a",links(p.copy(rules=p.rules.reversed())).ruleId) },
        "links_alternative_handler" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB)));val d=links(p,linkReq.copy(apps=listOf(appA,appB)));checkEq(LinkAction.LAUNCH,d.action);checkEq(listOf(appB),d.apps) },
        "links_alternative_uninstalled" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB)));checkEq(LinkReason.NO_HANDLER,links(p).reason) },
        "links_alternative_never" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB),LinkRule("b",LinkMode.NEVER,app=appB)));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_alternative_not_override_pattern" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB),LinkRule("p",LinkMode.NEVER,domain="example.org",path="/watch")));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_alternative_manual_only" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB,priority=10),LinkRule("b",LinkMode.MANUAL_ONLY,app=appB)));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_path_ambiguity" to { listOf("/watch/../other","/watch/%2e%2e/other","/watch%2fother","/watch/%252e").forEach { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="https://example.org$it")).reason) } },
        "links_prompt_one_shot" to { val g=LinkPromptGate();val t=g.issue(100);check(g.consume(t,101));check(!g.consume(t,102)) },
        "links_prompt_expired" to { val g=LinkPromptGate(50);val t=g.issue(100);check(!g.consume(t,150));check(!g.consume(t,99)) },
        "links_prompt_replaced" to { val g=LinkPromptGate();val t=g.issue(100);val t2=g.issue(101);check(!g.consume(t,102));check(g.consume(t2,102)) },
        "links_prompt_invalidated" to { val g=LinkPromptGate();val t=g.issue(100);g.invalidate();check(!g.consume(t,101)) },
        "links_multiple_ambiguous" to { val d=links(always,linkReq.copy(apps=listOf(appA,appB)));checkEq(LinkAction.ASK,d.action);checkEq(LinkReason.AMBIGUOUS,d.reason) },
        "links_default_not_bypass_deny" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.NEVER,app=appA)));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_remember_app" to { val s=LinkSettings().remember(RememberScope.APP,WebTarget.parse(linksUrl)!!,appA);checkEq(appA,s.current.rules.single().app);checkEq(null,s.current.rules.single().domain);checkEq(LinkAction.LAUNCH,links(s.current).action) },
        "links_remember_domain" to { val s=LinkSettings().remember(RememberScope.DOMAIN,WebTarget.parse(linksUrl)!!,appA);checkEq(null,s.current.rules.single().app);checkEq("example.org",s.current.rules.single().domain);checkEq(LinkAction.LAUNCH,links(s.current).action) },
        "links_remember_both" to { val s=LinkSettings().remember(RememberScope.BOTH,WebTarget.parse(linksUrl)!!,appA);checkEq(appA,s.current.rules.single().app);checkEq("example.org",s.current.rules.single().domain);check(!LinkSettingsCodec.encode(s).contains("token")) },
        "links_remember_replaces_equivalent" to { val t=WebTarget.parse(linksUrl)!!;val s=LinkSettings().remember(RememberScope.BOTH,t,appA).remember(RememberScope.BOTH,t,appA);checkEq(1,s.current.rules.size) },
        "links_backup_roundtrip" to { val p=always.copy(rules=listOf(LinkRule("a",LinkMode.ASK,app=appA),LinkRule("d",LinkMode.NEVER,domain="example.org")),allow=setOf(appA),deny=setOf(appB));val s=LinkSettings("Work",mapOf("Default" to LinkProfile(),"Work" to p));checkEq(s,LinkSettingsCodec.decode(LinkSettingsCodec.encode(s))) },
        "links_backup_corrupt" to { refusal { LinkSettingsCodec.decode("nonsense") };refusal { LinkSettingsCodec.decode(LinkSettingsCodec.encode(LinkSettings())+"x") } },
        "links_backup_size" to { refusal { LinkSettingsCodec.decode("x".repeat(LinkSettingsCodec.MAX+1)) } },
        "links_bad_domain" to { refusal { LinkRule("x",LinkMode.ASK,domain="example.org@evil.org") } },
        "links_bad_scope" to { refusal { LinkRule("x",LinkMode.ASK,path="/a") } },
        "links_bad_signer" to { refusal { LinkApp("com.example.app","bad") } },
        "links_duplicate_rules" to { val r=LinkRule("x",LinkMode.ASK,app=appA);refusal { LinkProfile(rules=listOf(r,r)) } },
        "links_migrate_prior_schema_disabled" to { val c=ConfigCodec.decode("1|4|1|0|0|LIFECYCLE,RELOAD");check(!c.allows(Feature.APP_LINKS));checkEq(LinkSettings(),c.links);checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c))) },
        "links_prior_schema_cannot_activate" to { checkEq(null,ConfigCodec.safeDecode("1|1|1|0|0|APP_LINKS")) },
        "links_atomic_config_roundtrip" to { val c=enabled.edit(features=enabled.features+Feature.APP_LINKS,links=LinkSettings().edit(always));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));check(c.allows(Feature.APP_LINKS)) },
        "links_registry_isolation" to { val f=Fixture(fail=setOf(Feature.APP_LINKS));val c=enabled.edit(features=enabled.features+Feature.APP_LINKS);f.registry.reconcile(c);check(!f.registry.active(Feature.APP_LINKS));check(f.registry.active(Feature.LIFECYCLE));check(f.registry.active(Feature.RELOAD)) },
        "links_registry_active_config" to { val f=Fixture();val c=enabled.edit(features=enabled.features+Feature.APP_LINKS,links=LinkSettings().edit(always));f.registry.reconcile(c);checkEq(c,f.registry.activeConfig(Feature.APP_LINKS));f.registry.reconcile(c.edit(safeMode=true));checkEq(null,f.registry.activeConfig(Feature.APP_LINKS)) },
        "b03_public_https" to {check(PublicTransfer.target(publicUrl)!=null);checkEq(null,PublicTransfer.target(publicUrl.replace("https","http")))},
        "b03_query_and_fragment" to {for(suffix in listOf("?sig=x","#token","?","#"))checkEq(null,PublicTransfer.target(publicUrl+suffix))},
        "b03_filename_directory" to {for(n in listOf("../x",".hidden","a/b","a\\b","a:b",".."))checkEq(null,PublicTransfer.filename(n));for(n in listOf("../x","a/../b","/x","a//b"))checkEq(null,PublicTransfer.directory(n));checkEq("A/B",PublicTransfer.directory("A/B"))},
        "b03_selector_boundaries" to {check(selector.matches(publicUrl));check(selector.matches("https://a.example.org/files/x"));check(!selector.matches("https://evil-example.org/files/x"));check(!selector.matches("https://example.org/files2/x"));check(!selector.matches("https://example.org/files/%2e%2e/x"))},
        "b03_selector_port" to {val s=selector.copy(port=8443);check(!s.matches(publicUrl));check(s.matches("https://example.org:8443/files/x"))},
        "b03_custom_scheme" to {val s=UrlSelector("myapp","example.org",path="/open");check(s.matches("myapp://example.org/open/x"));check(!s.matches("myapp://evil.org/open/x"));refusal{NavigationRule("x",UrlSelector("intent"),NavigationAction.EXTERNAL,app=appA)}},
        "b03_route_block" to {checkEq(NavigationAction.BLOCK,nav(route(NavigationAction.BLOCK),request.copy(gesture=false,redirect=true)).action);check(!nav(route(NavigationAction.BLOCK),request.copy(gesture=false,redirect=true)).rule!!.confirm)},
        "b03_route_browser" to {checkEq(NavigationAction.BROWSER,nav(route(NavigationAction.BROWSER,confirm=false),request.copy(gesture=false,redirect=true)).action)},
        "b03_route_private_preservation" to {checkEq("SESSION_RESTRICTED",nav(route(NavigationAction.BLOCK),request.copy(privateTab=true)).reason)},
        "b03_route_external_session" to {checkEq("SESSION_RESTRICTED",nav(route(NavigationAction.BLOCK),request.copy(regular=false)).reason)},
        "b03_route_subframe" to {checkEq("SESSION_RESTRICTED",nav(route(NavigationAction.BLOCK),request.copy(subframe=true)).reason)},
        "b03_route_gesture" to {checkEq("GESTURE_REQUIRED",nav(route(NavigationAction.DOWNLOAD),request.copy(gesture=false)).reason)},
        "b03_route_redirect" to {checkEq("GESTURE_REQUIRED",nav(route(NavigationAction.EXTERNAL,app=appA),request.copy(redirect=true)).reason)},
        "b03_route_rewrite" to {checkEq("https://other.org/a",nav(route(NavigationAction.REWRITE,"https://other.org/a",false)).target)},
        "b03_route_rewrite_sensitive" to {checkEq("SENSITIVE_URL",nav(route(NavigationAction.REWRITE,"https://other.org/a"),request.copy(url=publicUrl+"?signature=1")).reason)},
        "b03_route_rewrite_loop" to {checkEq("NO_CHANGE_OR_LOOP",nav(route(NavigationAction.REWRITE,publicUrl)).reason);checkEq("NO_CHANGE_OR_LOOP",nav(route(NavigationAction.REWRITE,"https://other.org/a"),request.copy(lastUrl="https://other.org/a")).reason)},
        "b03_route_tracking" to {checkEq(publicUrl,NavigationPolicy.strip(publicUrl+"?utm_source=x&fbclid=y"));checkEq(publicUrl+"?utm_source=x&sig=abc",NavigationPolicy.strip(publicUrl+"?utm_source=x&sig=abc"))},
        "b03_route_confirmation" to {for(a in listOf(NavigationAction.DOWNLOAD,NavigationAction.PRIVATE_TAB))refusal{route(a,confirm=false)};refusal{route(NavigationAction.EXTERNAL,confirm=false,app=appA)}},
        "b03_route_workspace" to {checkEq("M02_REQUIRED",nav(route(NavigationAction.WORKSPACE,"Work")).reason)},
        "b03_route_m07a_emergency" to {check(!NavigationPolicy.externalAllowed(LinkProfile(emergency=true),appA,request));check(!NavigationPolicy.externalAllowed(LinkProfile(deny=setOf(appA)),appA,request));check(!NavigationPolicy.externalAllowed(LinkProfile(global=LinkMode.NEVER),appA,request));check(NavigationPolicy.externalAllowed(LinkProfile(),appA,request))},
        "b03_route_priority_conflict" to {val a=route(NavigationAction.BLOCK);val b=route(NavigationAction.BROWSER).copy(id="b");checkEq("CONFLICT",NavigationPolicy.decide(B03Profile(routes=listOf(a,b)),request).reason);checkEq(NavigationAction.BROWSER,NavigationPolicy.decide(B03Profile(routes=listOf(a,b.copy(priority=1))),request).action)},
        "b03_download_policy" to {checkEq(DownloadDestination.MANAGED,dl().destination);checkEq(DownloadDestination.NATIVE,dl(downloadRule.copy(extension="zip")).destination);checkEq(DownloadDestination.MANAGED,dl(downloadRule.copy(mimePrefix="video/*",extension="mp4")).destination)},
        "b03_download_private" to {checkEq("NATIVE_OWNERSHIP",dl(r=downloadRequest.copy(privateTab=true)).reason);checkEq("NATIVE_OWNERSHIP",dl(r=downloadRequest.copy(hasResponse=true)).reason);checkEq("NATIVE_OWNERSHIP",dl(r=downloadRequest.copy(url=publicUrl+"?auth=x")).reason)},
        "b03_download_size" to {checkEq("SIZE_NOT_ADMITTED",dl(downloadRule.copy(maxBytes=3)).reason);checkEq("SIZE_NOT_ADMITTED",dl(downloadRule.copy(maxBytes=3),downloadRequest.copy(bytes=null)).reason);checkEq(DownloadDestination.MANAGED,dl(downloadRule.copy(maxBytes=4)).destination)},
        "b03_download_constraints" to {refusal{downloadRule.copy(destination=DownloadDestination.EXTERNAL,app=appA,wifiOnly=true)};refusal{downloadRule.copy(destination=DownloadDestination.TERMUX,app=appA)}},
        "b03_download_duplicate" to {val s=TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Files");checkEq(s.duplicateKey,s.copy(id="b".repeat(64)).duplicateKey);check(s.duplicateKey!=s.copy(filename="other.mp4").duplicateKey)},
        "b03_profile_roundtrip" to {val c=Config(8,true,false,0,setOf(Feature.DOWNLOADS,Feature.URL_ROUTING),b03=B03Settings().edit(B03Profile(listOf(route(NavigationAction.EXTERNAL,app=appA)),listOf(downloadRule.copy(maxBytes=20,wifiOnly=true,delayMinutes=15)))));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));refusal{B03Codec.decode(B03Codec.encode(c.b03)+"x")}},
        "b03_migration_disabled" to {val c=ConfigCodec.decode("1|4|1|0|0|APP_LINKS".replace("APP_LINKS","RELOAD"));check(!c.allows(Feature.DOWNLOADS));check(!c.allows(Feature.URL_ROUTING));checkEq(B03Settings(),c.b03);checkEq(null,ConfigCodec.safeDecode("1|1|1|0|0|DOWNLOADS"))},
        "b03_registry_isolation" to {val f=Fixture(fail=setOf(Feature.DOWNLOADS));f.registry.reconcile(enabled.edit(features=enabled.features+Feature.DOWNLOADS+Feature.URL_ROUTING+Feature.APP_LINKS));check(!f.registry.active(Feature.DOWNLOADS));check(f.registry.active(Feature.URL_ROUTING));check(f.registry.active(Feature.APP_LINKS))},
        "b03_transfer_state" to {transfer{spec,_->val r=TransferRecord(spec).transition(TransferPhase.RUNNING);checkEq(1,r.attempts);checkEq(TransferPhase.QUEUED,r.transition(TransferPhase.PAUSED).transition(TransferPhase.QUEUED).phase);refusal{r.transition(TransferPhase.COMPLETE).transition(TransferPhase.QUEUED)}}},
        "b03_transfer_full" to {transfer{spec,file->val c=Response(spec.url,200,"abcd".toByteArray(),mapOf("Content-Length" to "4","ETag" to "\"v1\""));val p=TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{c});checkEq(4L,p.received);checkEq("abcd",file.readText());checkEq("identity",c.sent["Accept-Encoding"]);checkEq(null,c.sent["Cookie"]);checkEq(null,c.sent["Authorization"])}},
        "b03_transfer_resume" to {transfer{spec,file->file.writeText("abOLD");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");val c=Response(spec.url,206,"cd".toByteArray(),mapOf("Content-Length" to "2","Content-Range" to "bytes 2-3/4","ETag" to "\"v1\""));TransferEngine.execute(spec,file,r,{true},{},{c});checkEq("abcd",file.readText());checkEq("bytes=2-",c.sent["Range"]);checkEq(r.etag,c.sent["If-Range"])}},
        "b03_transfer_server_ignores_range" to {transfer{spec,file->file.writeText("ab");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");TransferEngine.execute(spec,file,r,{true},{},{Response(spec.url,200,"wxyz".toByteArray(),mapOf("Content-Length" to "4"))});checkEq("wxyz",file.readText())}},
        "b03_transfer_bad_range" to {transfer{spec,file->file.writeText("ab");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");reason("RANGE_VALIDATOR"){TransferEngine.execute(spec,file,r,{true},{},{Response(spec.url,206,"cd".toByteArray(),mapOf("ETag" to "\"v2\""))})};checkEq("ab",file.readText())}},
        "b03_transfer_limit" to {transfer(3){spec,file->reason("SIZE_LIMIT"){TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{Response(spec.url,200,"abcd".toByteArray(),emptyMap())})};check(file.length()<=3)}},
        "b03_transfer_truncation" to {transfer{spec,file->reason("INCOMPLETE_BODY"){TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{Response(spec.url,200,"ab".toByteArray(),mapOf("Content-Length" to "4"))})}}},
        "b03_transfer_redirect_sensitive" to {transfer{spec,file->var count=0;reason("UNSAFE_REDIRECT"){TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{count++;Response(spec.url,302,byteArrayOf(),mapOf("Location" to "https://other.org/x?token=y"))})};checkEq(1,count);check(!file.exists())}},
        "b03_transfer_cancel" to {transfer{spec,file->var connected=false;try{TransferEngine.execute(spec,file,TransferRecord(spec),{false},{},{connected=true;error("unexpected")});error("not interrupted")}catch(_:TransferInterrupted){};check(!connected)}},
        "b03_batch_contract" to {val r=BatchTransferRequest.create(listOf(publicUrl,"https://other.org/next"),"Files",10,true,5);val a=r.specs(1000);checkEq(2,a.size);checkEq(a,r.specs(1000));check(a.all{it.wifiOnly&&it.maxBytes==10L&&it.earliest==301000L});refusal{r.copy(version=2)};refusal{r.copy(urls=listOf(publicUrl,publicUrl))};refusal{r.copy(urls=listOf(publicUrl+"?sig=x"))}},
        "b03_download_conflict" to {val a=downloadRule.copy(mimePrefix="video/*");val b=a.copy(id="b",maxBytes=8);checkEq("CONFLICT",DownloadPolicy.decide(B03Profile(downloads=listOf(a,b)),downloadRequest).reason)},
        "b03_http_rewrite" to {val rule=route(NavigationAction.REWRITE,publicUrl).copy(selector=selector.copy(scheme="http"));checkEq(publicUrl,nav(rule,request.copy(url=publicUrl.replace("https","http"))).target)},
        "b03_download_xdm_variants" to {for(pkg in listOf("com.mikeyphw.xdm.android","com.mikeyphw.xdm.android.debug","com.mikeyphw.xdm.android.devunsigned"))checkEq(DownloadDestination.XDM,dl(downloadRule.copy(destination=DownloadDestination.XDM,app=LinkApp(pkg,"c".repeat(64)))).destination)},
        "b03_transfer_416_restart" to {transfer{spec,file->file.writeText("ab");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");val first=Response(spec.url,416,byteArrayOf(),emptyMap());val second=Response(spec.url,200,"abcd".toByteArray(),mapOf("Content-Length" to "4"));var n=0;TransferEngine.execute(spec,file,r,{true},{},{if(n++==0)first else second});checkEq(2,n);checkEq("bytes=2-",first.sent["Range"]);checkEq(null,second.sent["Range"]);checkEq("abcd",file.readText())}},
        "w01_batch_handoff" to {val raw="ICX-W01/1 batch\n$publicUrl\nhttps://other.org/a.zip";val h=WebHandoff.decode(raw,WebHandoffKind.BATCH);checkEq(raw,h.encode());val request=BatchTransferRequest.create(h.urls,"Files",20,true,1);checkEq(2,request.specs(1000).size)},
        "w01_route_handoff" to {val h=WebHandoff.decode("ICX-W01/1 route\n$publicUrl",WebHandoffKind.ROUTE);checkEq(NavigationAction.BLOCK,nav(route(NavigationAction.BLOCK),request.copy(url=h.urls.single())).action)},
        "w01_refuse_sensitive" to {for(u in listOf("$publicUrl?token=x","$publicUrl#token","http://example.org/file","https://user@example.org/file","https://example.org/a%2fb"))refusal{WebHandoff.decode("ICX-W01/1 batch\n$u",WebHandoffKind.BATCH)}},
        "w01_refuse_protocol" to {for(raw in listOf("ICX-W01/2 batch\n$publicUrl","ICX-W01/1 route\n$publicUrl","ICX-W01/1 batch\n$publicUrl\n","ICX-W01/1 batch\n$publicUrl\r","ICX-W01/1 batch\n$publicUrl\n$publicUrl"))refusal{WebHandoff.decode(raw,WebHandoffKind.BATCH)}},
        "w01_refuse_count" to {refusal{WebHandoff(WebHandoffKind.BATCH,(1..33).map{"https://example.org/$it"})};refusal{WebHandoff(WebHandoffKind.ROUTE,listOf(publicUrl,"https://other.org/x"))}},
        "w01_size_bound" to {refusal{WebHandoff.decode("ICX-W01/1 batch\n"+"x".repeat(32001),WebHandoffKind.BATCH)}}

    )
    @JvmStatic fun main(args: Array<String>) {
        val names=if(args.isEmpty()) cases.keys.toList() else args.toList(); require(names.isNotEmpty() && names.distinct().size==names.size)
        for (name in names) { cases.getValue(name).invoke();println("PASS $name") }
        println("${names.size} actual foundation cases passed")
    }
}
