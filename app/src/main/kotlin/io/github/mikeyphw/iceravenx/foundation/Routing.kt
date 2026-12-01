package io.github.mikeyphw.iceravenx.foundation

import java.net.URI
import java.util.Locale

/** No dispatch or URL transformation occurs in M00. Original URL is retained verbatim. */
data class WebTarget private constructor(val original: String, val scheme: String, val host: String, val port: Int, val rawPath: String) {
    companion object {
        fun parse(raw: String): WebTarget? {
            if (raw.length !in 1..8192 || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
            if (Regex("%(?:0[0-9a-f]|1[0-9a-f]|7f)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return null
            val u = try { URI(raw) } catch (_: Exception) { return null }
            val scheme = u.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme !in setOf("http", "https") || u.isOpaque || u.rawUserInfo != null) return null
            val host = u.host?.lowercase(Locale.ROOT)?.removeSuffix(".") ?: return null
            if (!host.matches(Regex("[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?")) || host.contains("..") || u.port !in -1..65535) return null
            return WebTarget(raw, scheme, host, if (u.port == -1) if (scheme == "https") 443 else 80 else u.port, u.rawPath.ifEmpty { "/" })
        }
    }
}
enum class RouteAction { BROWSER, ASK, EXTERNAL }
data class RouteRule(val id: String, val domain: String, val subdomains: Boolean = false, val path: String? = null,
                     val priority: Int = 0, val action: RouteAction = RouteAction.BROWSER) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_.-]{1,64}")))
        require(domain == domain.lowercase(Locale.ROOT) && WebTarget.parse("https://$domain/")?.host == domain)
        require(path == null || (path.startsWith('/') && path.length <= 1024 && path.none { it.isISOControl() || it in "?#\\" }))
        require(priority in -10000..10000)
    }
    fun matches(t: WebTarget): Boolean = (t.host == domain || subdomains && t.host.endsWith(".$domain")) &&
        (path == null || t.rawPath == path || t.rawPath.startsWith(if (path.endsWith('/')) path else "$path/"))
}
data class RouteContext(val externalAllowed: Boolean, val privateContext: Boolean, val emergency: Boolean, val trustedUserGesture: Boolean)
data class RouteDecision(val action: RouteAction, val reason: String, val ruleId: String? = null)
object Routing {
    fun decide(raw: String, rules: List<RouteRule>, context: RouteContext): RouteDecision {
        val target = WebTarget.parse(raw) ?: return RouteDecision(RouteAction.BROWSER, "INVALID_TARGET")
        if (!context.externalAllowed || context.privateContext || context.emergency) return RouteDecision(RouteAction.BROWSER, "SECURITY_RESTRICTION")
        if (rules.size > 4096 || rules.map { it.id }.distinct().size != rules.size) return RouteDecision(RouteAction.BROWSER, "INVALID_RULE_SET")
        val rule = rules.filter { it.matches(target) }.sortedWith(compareByDescending<RouteRule> { it.priority }.thenByDescending { it.path?.length ?: 0 }.thenByDescending { it.domain.length }.thenBy { it.id }).firstOrNull()
            ?: return RouteDecision(RouteAction.BROWSER, "DEFAULT")
        if (rule.action == RouteAction.EXTERNAL && !context.trustedUserGesture) return RouteDecision(RouteAction.ASK, "GESTURE_REQUIRED", rule.id)
        return RouteDecision(rule.action, "RULE_MATCH", rule.id)
    }
}
