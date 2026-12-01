package io.github.mikeyphw.iceravenx.foundation

import java.io.File
import java.nio.file.Files

/** Actual common JVM behavior, invoked both by hosted JUnit and direct kotlinc qualification. */
object FoundationCases {
    private val enabled = Config(1, true, false, 0, Feature.entries.toSet())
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
        "registry_callback_recovery" to { val store=MemoryStore();store.entries[Feature.RELOAD]=RecoveryState(0,1,false);val f=Fixture(store=store);f.registry.reconcile(enabled);checkEq(1,store.entries[Feature.RELOAD]?.failures);f.registry.callbackSuccess(Feature.RELOAD);checkEq(0,store.entries[Feature.RELOAD]?.failures) }
    )
    @JvmStatic fun main(args: Array<String>) {
        val names=if(args.isEmpty()) cases.keys.toList() else args.toList(); require(names.isNotEmpty() && names.distinct().size==names.size)
        for (name in names) { cases.getValue(name).invoke();println("PASS $name") }
        println("${names.size} actual foundation cases passed")
    }
}
