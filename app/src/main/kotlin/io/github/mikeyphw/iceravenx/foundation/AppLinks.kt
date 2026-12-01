package io.github.mikeyphw.iceravenx.foundation

import java.util.Base64
import java.nio.charset.StandardCharsets
import java.util.UUID

/** A package name alone is not authority to launch. Bind the current set of APK signers. */
data class LinkApp(val pkg: String, val signer: String) {
    init {
        require(pkg.length in 3..255 && pkg.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")))
        require(pkg != TargetProfile.PACKAGE && pkg != "android")
        require(signer.matches(Regex("[a-f0-9]{64}")))
    }
}
enum class LinkMode { DEFAULT, ALWAYS, ASK, NEVER, MANUAL_ONLY }
enum class PrivateLinks { BLOCK, ASK }
enum class LinkAction { NATIVE, BROWSER, ASK, LAUNCH }
enum class LinkReason {
    DEFAULT, RULE, GLOBAL, MANUAL, TEMPORARY, EMERGENCY, INVALID_TARGET, UNKNOWN_SESSION,
    PRIVATE_BLOCK, PRIVATE_CONFIRM, REDIRECT_BLOCK, GESTURE_REQUIRED, SUBFRAME, NO_HANDLER,
    IDENTITY_CHANGED, APP_DENIED, AMBIGUOUS, MANUAL_ONLY, USER_CANCELLED, LAUNCH_FAILED, OPENED, STALE
}
/** URL patterns are bounded scheme/domain/port/path-prefix selectors, never untrusted regexes. */
data class LinkRule(val id: String, val mode: LinkMode, val app: LinkApp? = null,
                    val domain: String? = null, val subdomains: Boolean = false,
                    val path: String? = null, val scheme: String? = null, val port: Int? = null,
                    val priority: Int = 0, val expiresAt: Long? = null, val preferred: LinkApp? = null) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_.-]{1,64}")))
        require(app != null || domain != null || expiresAt != null)
        require(domain == null || WebTarget.parse("https://$domain/")?.host == domain)
        require(domain != null || (!subdomains && path == null && scheme == null && port == null))
        require(path == null || (path.startsWith('/') && path.length <= 1024 && path.none { it.isWhitespace() || it.isISOControl() || it in "?#\\" }))
        require(scheme == null || scheme in setOf("https", "http")); require(port == null || port in 1..65535)
        require(priority in -10000..10000 && (expiresAt == null || expiresAt in 1 until Long.MAX_VALUE))
        require(preferred == null || mode in setOf(LinkMode.ASK, LinkMode.ALWAYS))
    }
    fun active(now: Long) = expiresAt == null || now < expiresAt
    fun matchesTarget(target: WebTarget, now: Long) = active(now) &&
        (domain == null || target.host == domain || subdomains && target.host.endsWith(".$domain")) &&
        (scheme == null || target.scheme == scheme) && (port == null || target.port == port) &&
        (path == null || target.rawPath == path || target.rawPath.startsWith(if (path.endsWith('/')) path else "$path/"))
    val specificity: Int get() = when {
        expiresAt != null -> 5
        path != null || scheme != null || port != null -> 4
        app != null && domain != null -> 3
        app != null -> 2
        else -> 1
    }
}
data class LinkProfile(val global: LinkMode = LinkMode.DEFAULT, val privateMode: PrivateLinks = PrivateLinks.BLOCK,
                       val rules: List<LinkRule> = emptyList(), val allow: Set<LinkApp> = emptySet(),
                       val deny: Set<LinkApp> = emptySet(), val allowOnly: Boolean = false,
                       val emergency: Boolean = false, val redirectAsk: Boolean = false) {
    init {
        require(rules.size <= 128 && rules.map { it.id }.distinct().size == rules.size)
        require(allow.size <= 128 && deny.size <= 128)
        require(allow.map { it.pkg }.distinct().size == allow.size && deny.map { it.pkg }.distinct().size == deny.size)
    }
    fun admits(app: LinkApp) = deny.none { it.pkg == app.pkg } && (!allowOnly || app in allow)
    fun upsert(rule: LinkRule) = copy(rules = rules.filterNot { it.id == rule.id } + rule)
    fun conflicts(now: Long = System.currentTimeMillis()): Set<String> {
        fun <T> compatible(a: T?, b: T?) = a==null || b==null || a==b
        fun prefix(a: String,b: String) = a==b || b.startsWith(if(a.endsWith('/'))a else "$a/")
        fun domains(a: LinkRule,b: LinkRule): Boolean {
            val x=a.domain;val y=b.domain
            return x==null || y==null || x==y || a.subdomains && y.endsWith(".$x") || b.subdomains && x.endsWith(".$y")
        }
        return rules.filter { a -> a.active(now) && rules.any { b ->
            a.id != b.id && b.active(now) && a.specificity == b.specificity && a.priority == b.priority &&
                compatible(a.app,b.app) && domains(a,b) && (a.path==null || b.path==null || prefix(a.path,b.path) || prefix(b.path,a.path)) &&
                compatible(a.scheme,b.scheme) && compatible(a.port,b.port) && (a.mode != b.mode || a.preferred != b.preferred)
        } }.map { it.id }.toSet()
    }
}
data class LinkSettings(val selected: String = "Default", val profiles: Map<String, LinkProfile> = mapOf("Default" to LinkProfile())) {
    init {
        require(profiles.size in 1..8 && selected in profiles)
        require(profiles.keys.all { it.matches(Regex("[A-Za-z0-9 _.-]{1,32}")) })
    }
    val current: LinkProfile get() = profiles.getValue(selected)
    fun edit(profile: LinkProfile) = copy(profiles = profiles + (selected to profile))
    fun remember(scope: RememberScope, target: WebTarget, app: LinkApp): LinkSettings {
        val rule = LinkRule(UUID.randomUUID().toString(), LinkMode.ALWAYS,
            app = if (scope == RememberScope.DOMAIN) null else app,
            domain = if (scope == RememberScope.APP) null else target.host,
            priority = 100, preferred = app)
        // Replace an equivalent remembered rule; don't grow unboundedly on repeated confirmations.
        val old = current.rules.filterNot { it.app == rule.app && it.domain == rule.domain && it.path == null &&
            it.scheme == null && it.port == null && !it.subdomains && it.expiresAt == null && it.priority == 100 }
        return edit(current.copy(rules = old + rule))
    }
}
enum class RememberScope { APP, DOMAIN, BOTH }
data class LinkRequest(val url: String, val apps: List<LinkApp>, val nativeDefault: LinkApp?,
                       val knownSession: Boolean, val privateSession: Boolean, val gesture: Boolean,
                       val redirect: Boolean, val subframe: Boolean, val manual: Boolean = false,
                       val now: Long = System.currentTimeMillis())
data class LinkDecision(val action: LinkAction, val reason: LinkReason, val apps: List<LinkApp> = emptyList(), val ruleId: String? = null)

private fun safeLinkPath(path: String): Boolean =
    !Regex("%(?:2f|5c|25|2e)", RegexOption.IGNORE_CASE).containsMatchIn(path) &&
        path.split('/').none { it == "." || it == ".." }

object AppLinksPolicy {
    private val order = compareByDescending<LinkRule> { it.specificity }.thenByDescending { it.priority }
        .thenByDescending { it.path?.length ?: 0 }.thenByDescending { it.domain?.length ?: 0 }.thenBy { it.id }
    private fun browser(reason: LinkReason, rule: LinkRule? = null) = LinkDecision(LinkAction.BROWSER, reason, ruleId = rule?.id)
    fun decide(p: LinkProfile, request: LinkRequest): LinkDecision {
        val target = WebTarget.parse(request.url)?.takeIf { it.port in 1..65535 && safeLinkPath(it.rawPath) } ?: return browser(LinkReason.INVALID_TARGET)
        if (p.emergency) return browser(LinkReason.EMERGENCY)
        if (!request.knownSession) return browser(LinkReason.UNKNOWN_SESSION)
        if (request.privateSession && p.privateMode == PrivateLinks.BLOCK) return browser(LinkReason.PRIVATE_BLOCK)
        if (request.subframe) return browser(LinkReason.SUBFRAME)
        val matches = p.rules.filter { it.matchesTarget(target, request.now) }.sortedWith(order)
        val all = request.apps.distinct().sortedBy { it.pkg }
        // Signer changes for applicable app-bound rules must not fall through to native launching.
        if (matches.any { r -> listOfNotNull(r.app, r.preferred).any { pin -> all.any { it.pkg == pin.pkg && it != pin } } })
            return browser(LinkReason.IDENTITY_CHANGED)
        val candidates = all.filter(p::admits)
        if (candidates.isEmpty()) return browser(if (all.isEmpty()) LinkReason.NO_HANDLER else LinkReason.APP_DENIED)
        // A domain/pattern rule is evaluated per app, not against an arbitrary default resolver.
        val effective = candidates.associateWith { app -> matches.firstOrNull { it.app == null || it.app == app } }
        val preferredRule = effective.values.filterNotNull().filter { it.preferred != null }.sortedWith(order).firstOrNull()
        val preference = preferredRule?.preferred
        if (preference != null && preference !in candidates) return browser(LinkReason.NO_HANDLER, preferredRule)
        val ranked = candidates.map { app ->
            val own = effective[app]
            // Alternative selection does not bypass the chosen handler's own deny rule.
            app to if (app == preference && own?.mode != LinkMode.NEVER && (request.manual || own?.mode != LinkMode.MANUAL_ONLY) &&
                (own == null || order.compare(preferredRule, own) <= 0)) preferredRule else own
        }
        val available = ranked.filter { (app, r) ->
            (r?.mode ?: p.global) != LinkMode.NEVER && (request.manual || (r?.mode ?: p.global) != LinkMode.MANUAL_ONLY) &&
                (preference == null || preference == app)
        }
        if (available.isEmpty()) return browser(if (ranked.any { (it.second?.mode ?: p.global) == LinkMode.MANUAL_ONLY }) LinkReason.MANUAL_ONLY else LinkReason.RULE)
        if (request.manual) return LinkDecision(LinkAction.ASK, if (request.privateSession) LinkReason.PRIVATE_CONFIRM else LinkReason.MANUAL, available.map { it.first })
        if (!request.gesture) return browser(LinkReason.GESTURE_REQUIRED)
        if (request.redirect && !p.redirectAsk) return browser(LinkReason.REDIRECT_BLOCK)
        val managed = available.filter { (it.second?.mode ?: p.global) in setOf(LinkMode.ALWAYS, LinkMode.ASK) }
        val native = request.nativeDefault
        if (managed.isEmpty()) {
            // Native fallback is safe only with no restrictions affecting eligible/native targets.
            if (request.privateSession || request.redirect || available.size != all.size || p.allowOnly || p.deny.isNotEmpty() || preference != null ||
                (native != null && available.none { it.first == native }) || matches.any { it.mode != LinkMode.DEFAULT }) return browser(LinkReason.RULE)
            return LinkDecision(LinkAction.NATIVE, LinkReason.DEFAULT)
        }
        val selected = if (preference != null) managed.firstOrNull { it.first == preference } else managed.singleOrNull()
        if (selected == null) return LinkDecision(LinkAction.ASK, LinkReason.AMBIGUOUS, managed.map { it.first })
        val (app, rule) = selected
        val mode = rule?.mode ?: p.global
        val reason = when { request.privateSession -> LinkReason.PRIVATE_CONFIRM; rule?.expiresAt != null -> LinkReason.TEMPORARY; rule != null -> LinkReason.RULE; else -> LinkReason.GLOBAL }
        return LinkDecision(if (mode == LinkMode.ALWAYS && !request.privateSession && !request.redirect) LinkAction.LAUNCH else LinkAction.ASK, reason, listOf(app), rule?.id)
    }
}

/** Deterministic, bounded and delimiter-safe configuration/backup format. No browsing history. */
object LinkSettingsCodec {
    const val MAX = 65536
    private fun enc(s: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(StandardCharsets.UTF_8))
    private fun dec(s: String): String {
        require(s.matches(Regex("[A-Za-z0-9_-]*")))
        val v = String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8)
        require(enc(v) == s); return v
    }
    private fun app(a: LinkApp?) = a?.let { "${it.pkg}@${it.signer}" }.orEmpty()
    private fun readApp(s: String): LinkApp? { if (s.isEmpty()) return null; val p=s.split('@'); require(p.size==2); return LinkApp(p[0],p[1]) }
    private fun bit(b: Boolean) = if (b) "1" else "0"
    private fun bool(s: String) = when(s) { "1" -> true; "0" -> false; else -> error("invalid flag") }
    private fun list(a: Set<LinkApp>) = a.sortedBy { it.pkg }.joinToString(",") { app(it) }
    private fun apps(s: String): Set<LinkApp> { if (s.isEmpty()) return emptySet(); val a=s.split(',').map { readApp(it) ?: error("empty identity") }; require(a.size==a.distinct().size); return a.toSet() }
    private fun row(vararg s: String) = s.joinToString(":") { enc(it) }
    fun encode(value: LinkSettings): String = buildString {
        appendLine(row("1",value.selected))
        for ((name,p) in value.profiles.toSortedMap()) {
            appendLine(row("P",name,p.global.name,p.privateMode.name,bit(p.allowOnly),bit(p.emergency),bit(p.redirectAsk),list(p.allow),list(p.deny)))
            for (r in p.rules) appendLine(row("R",name,r.id,r.mode.name,app(r.app),r.domain.orEmpty(),bit(r.subdomains),r.path.orEmpty(),r.scheme.orEmpty(),r.port?.toString().orEmpty(),r.priority.toString(),r.expiresAt?.toString().orEmpty(),app(r.preferred)))
        }
    }.also { require(it.length <= MAX) }
    fun decode(raw: String): LinkSettings {
        require(raw.length in 1..MAX && raw.endsWith('\n')); val lines=raw.dropLast(1).split('\n'); require(lines.size <= 1033)
        val header=lines.first().split(':').map(::dec); require(header.size==2 && header[0]=="1")
        val profiles=linkedMapOf<String,LinkProfile>()
        for (line in lines.drop(1)) {
            val p=line.split(':').map(::dec)
            when (p.firstOrNull()) {
                "P" -> { require(p.size==9 && p[1] !in profiles); profiles[p[1]]=LinkProfile(LinkMode.valueOf(p[2]),PrivateLinks.valueOf(p[3]),allow=apps(p[7]),deny=apps(p[8]),allowOnly=bool(p[4]),emergency=bool(p[5]),redirectAsk=bool(p[6])) }
                "R" -> { require(p.size==13); val profile=profiles.getValue(p[1]); val rule=LinkRule(p[2],LinkMode.valueOf(p[3]),readApp(p[4]),p[5].ifEmpty { null },bool(p[6]),p[7].ifEmpty { null },p[8].ifEmpty { null },p[9].ifEmpty { null }?.toInt(),p[10].toInt(),p[11].ifEmpty { null }?.toLong(),readApp(p[12])); profiles[p[1]]=profile.copy(rules=profile.rules+rule) }
                else -> error("unknown link record")
            }
        }
        val result=LinkSettings(header[1],profiles); require(encode(result)==raw); return result
    }
}

/** Main-thread UI lease: bounded lifetime, one successful consumption and explicit invalidation. */
class LinkPromptGate(private val lifetimeMillis: Long = 60_000L) {
    private var generation=0L
    private var issued: Long?=null
    init { require(lifetimeMillis in 1..300_000) }
    @Synchronized fun issue(now: Long): Long { generation++; issued=now; return generation }
    @Synchronized fun isCurrent(token: Long, now: Long): Boolean = issued?.let { token==generation && now>=it && now-it<lifetimeMillis } ?: false
    @Synchronized fun consume(token: Long, now: Long): Boolean { if (!isCurrent(token,now)) return false; issued=null;return true }
    @Synchronized fun invalidate() { issued=null }
}
