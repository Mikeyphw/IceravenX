package io.github.mikeyphw.iceravenx.foundation

import java.net.URI
import java.util.Base64
import java.util.Locale

/** The native browser retains ownership of private, opaque, authenticated and ambiguous URLs. */
object PublicTransfer {
    fun target(raw: String): WebTarget? = web(raw)?.takeIf { it.scheme == "https" }
    fun web(raw: String): WebTarget? {
        val t = WebTarget.parse(raw) ?: return null
        val u = URI(raw)
        // Query and fragment may carry credentials, signatures or single-use tokens.
        if (t.port !in 1..65535 || u.rawQuery != null || u.rawFragment != null ||
            !safePath(t.rawPath)) return null
        return t
    }
    fun safePath(path: String) = !Regex("%(?:2f|5c|25|2e)", RegexOption.IGNORE_CASE).containsMatchIn(path) &&
        path.split('/').none { it == "." || it == ".." }
    fun filename(value: String): String? = value.takeIf {
        it.length in 1..160 && it == it.trim() && it !in setOf(".", "..") && !it.startsWith('.') &&
            it.none { c -> c.isISOControl() || c in "/\\:*?\"<>|" || c.code in 0x202a..0x202e || c.code in 0x2066..0x2069 }
    }
    fun directory(value: String): String? = value.takeIf { it.length in 1..120 && it.split('/').all { part ->
        part.length in 1..40 && part.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]*")) && !part.endsWith('.') && !part.endsWith(' ')
    } }
    fun inferredName(raw: String): String = target(raw)?.rawPath?.substringAfterLast('/')?.let(::filename) ?: "download.bin"
    fun mime(value: String?): String? = value?.lowercase(Locale.ROOT)?.takeIf { it.matches(Regex("[a-z0-9!#$&^_.+-]{1,80}/[a-z0-9!#$&^_.+-]{1,80}")) }
}

/** No user-supplied regular expressions are executed in the browser callback. */
data class UrlSelector(val scheme: String, val host: String? = null, val subdomains: Boolean = false,
                       val port: Int? = null, val path: String? = null) {
    init {
        require(scheme.matches(Regex("[a-z][a-z0-9+.-]{0,31}")))
        require(scheme !in setOf("javascript", "data", "file", "content", "blob", "about", "resource", "chrome"))
        require(host == null || WebTarget.parse("https://$host/")?.host == host)
        require(host != null || (!subdomains && port == null && path == null))
        require(port == null || port in 1..65535)
        require(path == null || (path.startsWith('/') && path.length <= 512 && path.none { it.isWhitespace() || it.isISOControl() || it in "?#\\" } && PublicTransfer.safePath(path)))
        require(scheme !in setOf("http", "https") || host != null)
    }
    fun matches(raw: String): Boolean {
        if (raw.length !in 1..8192 || raw.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return false
        val u = try { URI(raw) } catch (_: Exception) { return false }
        if (u.scheme?.lowercase(Locale.ROOT) != scheme || u.rawUserInfo != null) return false
        if (scheme !in setOf("http", "https")) {
            if (Regex("%(?:0[0-9a-f]|1[0-9a-f]|7f)",RegexOption.IGNORE_CASE).containsMatchIn(raw)) return false
            if (host==null) return true
            val h=u.host?.lowercase(Locale.ROOT) ?: return false
            val p=u.rawPath.orEmpty()
            return (h==host||subdomains&&h.endsWith(".$host"))&&(port==null||u.port==port)&&PublicTransfer.safePath(p)&&pathMatches(p)
        }
        val t = WebTarget.parse(raw) ?: return false
        if (!PublicTransfer.safePath(t.rawPath) || t.port !in 1..65535) return false
        return (t.host == host || subdomains && t.host.endsWith(".$host")) && (port == null || t.port == port) &&
            (path == null || t.rawPath == path || t.rawPath.startsWith(if (path.endsWith('/')) path else "$path/"))
    }
    private fun pathMatches(p:String)=path==null||p==path||p.startsWith(if(path.endsWith('/'))path else "$path/")
    fun overlaps(other:UrlSelector):Boolean = scheme==other.scheme &&
        (host==null||other.host==null||host==other.host||subdomains&&other.host.endsWith(".$host")||other.subdomains&&host.endsWith(".${other.host}"))&&
        (port==null||other.port==null||port==other.port)&&(path==null||other.path==null||pathMatches(other.path)||other.pathMatches(path))
    val specificity get() = (if (host != null) 1 else 0) + (if (port != null) 1 else 0) + (if (path != null) 2 else 0)
}

enum class NavigationAction { NATIVE, BROWSER, BLOCK, REWRITE, STRIP_TRACKING, EXTERNAL, DOWNLOAD, PRIVATE_TAB, DESKTOP, WORKSPACE }
data class NavigationRule(val id: String, val selector: UrlSelector, val action: NavigationAction,
                          val priority: Int = 0, val argument: String = "", val app: LinkApp? = null,
                          val confirm: Boolean = true) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_.-]{1,64}")) && priority in -10000..10000)
        require((action == NavigationAction.EXTERNAL) == (app != null))
        require(when(action) {
            NavigationAction.REWRITE -> PublicTransfer.target(argument) != null && selector.scheme in setOf("http","https")
            NavigationAction.WORKSPACE -> argument.matches(Regex("[A-Za-z0-9 _.-]{1,64}"))
            else -> argument.isEmpty()
        })
        require(action !in setOf(NavigationAction.EXTERNAL,NavigationAction.DOWNLOAD,NavigationAction.PRIVATE_TAB) || confirm)
        require(selector.scheme in setOf("http","https") || action in setOf(NavigationAction.NATIVE,NavigationAction.BLOCK,NavigationAction.EXTERNAL))
        require(selector.scheme!="intent"||action in setOf(NavigationAction.NATIVE,NavigationAction.BLOCK))
    }
}
enum class DownloadDestination { NATIVE, ASK, MANAGED, EXTERNAL, XDM, TERMUX }
data class DownloadRule(val id: String, val selector: UrlSelector, val destination: DownloadDestination,
                        val mimePrefix: String = "", val extension: String = "", val priority: Int = 0,
                        val directory: String = "IceravenX", val maxBytes: Long = 0, val wifiOnly: Boolean = false,
                        val delayMinutes: Int = 0, val app: LinkApp? = null) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_.-]{1,64}")) && priority in -10000..10000)
        require(selector.scheme in setOf("http","https"))
        require(mimePrefix.isEmpty() || mimePrefix.matches(Regex("[a-z0-9!#$&^_.+-]+/(?:[a-z0-9!#$&^_.+-]+|\\*)")) && mimePrefix.length <= 120)
        require(extension.isEmpty() || extension.matches(Regex("[a-z0-9]{1,16}")))
        require(PublicTransfer.directory(directory) != null && maxBytes in 0..(1L shl 50) && delayMinutes in 0..10080)
        require((destination in setOf(DownloadDestination.EXTERNAL,DownloadDestination.XDM,DownloadDestination.TERMUX)) == (app != null))
        require(destination != DownloadDestination.TERMUX || app?.pkg == "com.termux")
        require(destination != DownloadDestination.XDM || app?.pkg in setOf("com.mikeyphw.xdm.android","com.mikeyphw.xdm.android.debug","com.mikeyphw.xdm.android.devunsigned"))
        // The destination must actually enforce scheduling/network/size, never silently ignore constraints.
        require(destination in setOf(DownloadDestination.MANAGED, DownloadDestination.ASK) || (!wifiOnly && delayMinutes == 0 && maxBytes == 0L))
    }
    fun matches(url: String, mime: String?, name: String) = selector.matches(url) &&
        (mimePrefix.isEmpty() || mime != null && (mime == mimePrefix || mimePrefix.endsWith("/*") && mime.startsWith(mimePrefix.dropLast(1)))) &&
        (extension.isEmpty() || name.substringAfterLast('.', "").lowercase(Locale.ROOT) == extension)
}
data class B03Profile(val routes: List<NavigationRule> = emptyList(), val downloads: List<DownloadRule> = emptyList()) {
    init { require(routes.size <= 64 && downloads.size <= 64 && routes.map { it.id }.distinct().size == routes.size && downloads.map { it.id }.distinct().size == downloads.size) }
    fun routeConflicts() = routes.filter { a -> routes.any { b -> a.id != b.id && a.selector.overlaps(b.selector) && a.selector.specificity==b.selector.specificity && a.selector.path?.length==b.selector.path?.length && a.selector.host?.length==b.selector.host?.length && a.priority == b.priority && a.copy(id=b.id,selector=b.selector)!=b } }.map { it.id }.toSet()
    fun downloadConflicts() = downloads.filter { a -> downloads.any { b ->
        a.id!=b.id&&a.selector.overlaps(b.selector)&&a.selector.specificity==b.selector.specificity&&a.selector.path?.length==b.selector.path?.length&&a.priority==b.priority&&
        (a.mimePrefix.isEmpty()||b.mimePrefix.isEmpty()||a.mimePrefix==b.mimePrefix||a.mimePrefix.endsWith("/*")&&b.mimePrefix.startsWith(a.mimePrefix.dropLast(1))||b.mimePrefix.endsWith("/*")&&a.mimePrefix.startsWith(b.mimePrefix.dropLast(1)))&&
        (a.extension.isEmpty()||b.extension.isEmpty()||a.extension==b.extension)&&
        ((if(a.mimePrefix.isNotEmpty())1 else 0)+(if(a.extension.isNotEmpty())1 else 0))==((if(b.mimePrefix.isNotEmpty())1 else 0)+(if(b.extension.isNotEmpty())1 else 0))&&
        a.copy(id=b.id,selector=b.selector,mimePrefix=b.mimePrefix,extension=b.extension)!=b
    } }.map { it.id }.toSet()
}
data class B03Settings(val selected: String = "Default", val profiles: Map<String,B03Profile> = mapOf("Default" to B03Profile())) {
    init { require(profiles.size in 1..8 && selected in profiles && profiles.keys.all { it.matches(Regex("[A-Za-z0-9 _.-]{1,32}")) }) }
    val current get() = profiles.getValue(selected)
    fun edit(p: B03Profile) = copy(profiles = profiles + (selected to p))
}
data class NavigationRequest(val url: String, val lastUrl: String?, val regular: Boolean, val privateTab: Boolean,
                             val gesture: Boolean, val direct: Boolean, val redirect: Boolean, val subframe: Boolean)
data class NavigationDecision(val action: NavigationAction, val reason: String, val rule: NavigationRule? = null, val target: String? = null)
object NavigationPolicy {
    private val order = compareByDescending<NavigationRule> { it.priority }.thenByDescending { it.selector.specificity }.thenByDescending { it.selector.path?.length ?: 0 }.thenByDescending { it.selector.host?.length ?: 0 }.thenBy { it.id }
    private val tracking = setOf("utm_source","utm_medium","utm_campaign","utm_term","utm_content","utm_id","fbclid","gclid","dclid","msclkid")
    fun strip(raw: String): String? {
        val t = WebTarget.parse(raw) ?: return null
        if (!PublicTransfer.safePath(t.rawPath)) return null
        val u=URI(raw); val q=u.rawQuery ?: return raw
        val parts=q.split('&')
        // Unknown query keys may be signed/authenticated; don't modify any part of that URL.
        if (parts.any { it.substringBefore('=') !in tracking }) return raw
        return raw.substringBefore('?') + (u.rawFragment?.let { "#$it" } ?: "")
    }
    fun externalAllowed(profile:LinkProfile,app:LinkApp,request:NavigationRequest):Boolean {
        if(profile.emergency||!profile.admits(app))return false
        if(WebTarget.parse(request.url)==null)return profile.global !in setOf(LinkMode.NEVER,LinkMode.MANUAL_ONLY)&&profile.rules.none{it.app?.pkg==app.pkg&&it.domain==null&&it.mode in setOf(LinkMode.NEVER,LinkMode.MANUAL_ONLY)}
        val d=AppLinksPolicy.decide(profile,LinkRequest(request.url,listOf(app),app,request.regular,request.privateTab,request.gesture||request.direct,request.redirect,request.subframe))
        return d.action==LinkAction.NATIVE||d.action!=LinkAction.BROWSER&&app in d.apps
    }
    fun decide(profile: B03Profile, request: NavigationRequest, workspacesAvailable: Boolean = false): NavigationDecision {
        fun native(reason: String) = NavigationDecision(NavigationAction.NATIVE,reason)
        if (!request.regular || request.privateTab || request.subframe) return native("SESSION_RESTRICTED")
        val matching=profile.routes.filter { it.selector.matches(request.url) }.sortedWith(order)
        val rule=matching.firstOrNull() ?: return native("NO_RULE")
        if (rule.id in B03Profile(routes=matching).routeConflicts()) return native("CONFLICT")
        if (rule.action == NavigationAction.WORKSPACE && !workspacesAvailable) return native("M02_REQUIRED")
        if (rule.action == NavigationAction.NATIVE) return native("RULE_NATIVE")
        if (rule.action == NavigationAction.BLOCK) return NavigationDecision(rule.action,"RULE_BLOCK",if(!request.gesture&&!request.direct||request.redirect)rule.copy(confirm=false) else rule)
        if (rule.action == NavigationAction.BROWSER && !rule.confirm) return NavigationDecision(rule.action,"RULE_BROWSER",rule,request.url)
        if (!request.gesture && !request.direct || request.redirect) return native("GESTURE_REQUIRED")
        val target=when(rule.action) {
            NavigationAction.REWRITE -> if (PublicTransfer.web(request.url) != null) rule.argument else return native("SENSITIVE_URL")
            NavigationAction.STRIP_TRACKING -> strip(request.url) ?: return native("INVALID_TARGET")
            NavigationAction.DOWNLOAD, NavigationAction.PRIVATE_TAB, NavigationAction.WORKSPACE -> if (PublicTransfer.target(request.url) != null) request.url else return native("SENSITIVE_URL")
            NavigationAction.EXTERNAL -> if (rule.selector.scheme !in setOf("http","https") && URI(request.url).rawQuery==null && URI(request.url).rawFragment==null && '?' !in request.url || PublicTransfer.web(request.url) != null) request.url else return native("SENSITIVE_URL")
            else -> request.url
        }
        if (rule.action in setOf(NavigationAction.REWRITE,NavigationAction.STRIP_TRACKING)) {
            if (target == request.url || target == request.lastUrl) return native("NO_CHANGE_OR_LOOP")
            val next=profile.routes.filter { it.selector.matches(target) }.sortedWith(order).firstOrNull()
            // Never cascade automatic transformations, including a cycle across multiple rules.
            if (next != null && next.action == NavigationAction.REWRITE && next.argument != target) return native("REWRITE_CHAIN_REFUSED")
        }
        return NavigationDecision(rule.action,"RULE_MATCH",rule,target)
    }
}
data class DownloadRequest(val url: String, val mime: String?, val filename: String, val bytes: Long?, val privateTab: Boolean,
                           val regular: Boolean, val hasResponse: Boolean)
data class DownloadDecision(val destination: DownloadDestination, val reason: String, val rule: DownloadRule? = null)
object DownloadPolicy {
    private val order=compareByDescending<DownloadRule> { it.priority }.thenByDescending { it.selector.specificity }.thenByDescending { it.selector.path?.length ?: 0 }.thenByDescending { (if(it.mimePrefix.isNotEmpty()) 1 else 0)+(if(it.extension.isNotEmpty()) 1 else 0) }.thenBy { it.id }
    fun decide(profile: B03Profile,r: DownloadRequest): DownloadDecision {
        fun native(reason:String)=DownloadDecision(DownloadDestination.NATIVE,reason)
        if (!r.regular || r.privateTab || r.hasResponse || PublicTransfer.target(r.url)==null) return native("NATIVE_OWNERSHIP")
        if (PublicTransfer.filename(r.filename)==null || r.bytes?.let { it<0 }==true) return native("INVALID_METADATA")
        val matching=profile.downloads.filter { it.matches(r.url,PublicTransfer.mime(r.mime),r.filename) }.sortedWith(order)
        val rule=matching.firstOrNull() ?: return native("NO_RULE")
        if (rule.id in B03Profile(downloads=matching).downloadConflicts()) return native("CONFLICT")
        if (rule.maxBytes>0 && (r.bytes==null || r.bytes>rule.maxBytes)) return native("SIZE_NOT_ADMITTED")
        return DownloadDecision(rule.destination,"RULE_MATCH",rule)
    }
}

/** Bounded, canonical, portable profile format; no executable patterns or credentials. */
object B03Codec {
    const val MAX = 65536
    private fun enc(s:String)=Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun dec(s:String):String { require(s.matches(Regex("[A-Za-z0-9_-]*"))); val v=String(Base64.getUrlDecoder().decode(s),Charsets.UTF_8); require(enc(v)==s); return v }
    private fun bool(s:String)=when(s){"1"->true;"0"->false;else->error("invalid boolean")}
    private fun bit(v:Boolean)=if(v)"1" else "0"
    private fun app(a:LinkApp?)=a?.let { "${it.pkg}@${it.signer}" } ?: ""
    private fun app(s:String)=if(s.isEmpty())null else s.split('@').let{ require(it.size==2);LinkApp(it[0],it[1]) }
    private fun selector(s:UrlSelector)=listOf(s.scheme,s.host.orEmpty(),bit(s.subdomains),s.port?.toString().orEmpty(),s.path.orEmpty())
    private fun selector(p:List<String>)=UrlSelector(p[0],p[1].ifEmpty { null },bool(p[2]),p[3].ifEmpty { null }?.toInt(),p[4].ifEmpty { null })
    fun encode(s:B03Settings):String=buildList {
        add(listOf("B03-1",s.selected))
        s.profiles.toSortedMap().forEach { (name,p)->
            add(listOf("P",name))
            p.routes.forEach { r->add(listOf("R",name,r.id)+selector(r.selector)+listOf(r.action.name,r.priority.toString(),r.argument,app(r.app),bit(r.confirm))) }
            p.downloads.forEach { r->add(listOf("D",name,r.id)+selector(r.selector)+listOf(r.destination.name,r.mimePrefix,r.extension,r.priority.toString(),r.directory,r.maxBytes.toString(),bit(r.wifiOnly),r.delayMinutes.toString(),app(r.app))) }
        }
    }.joinToString("\n") { it.joinToString(".",transform=::enc) }.also { require(it.length<=MAX) }
    fun decode(raw:String):B03Settings {
        require(raw.length in 1..MAX)
        val rows=raw.split('\n').map { it.split('.').map(::dec) };require(rows.size<=1033 && rows[0].size==2 && rows[0][0]=="B03-1")
        val profiles=linkedMapOf<String,B03Profile>()
        for(p in rows.drop(1)) when(p.firstOrNull()) {
            "P"->{require(p.size==2 && p[1] !in profiles);profiles[p[1]]=B03Profile()}
            "R"->{require(p.size==13);val old=profiles.getValue(p[1]);profiles[p[1]]=old.copy(routes=old.routes+NavigationRule(p[2],selector(p.subList(3,8)),NavigationAction.valueOf(p[8]),p[9].toInt(),p[10],app(p[11]),bool(p[12])))}
            "D"->{require(p.size==17);val old=profiles.getValue(p[1]);profiles[p[1]]=old.copy(downloads=old.downloads+DownloadRule(p[2],selector(p.subList(3,8)),DownloadDestination.valueOf(p[8]),p[9],p[10],p[11].toInt(),p[12],p[13].toLong(),bool(p[14]),p[15].toInt(),app(p[16])))}
            else->error("unknown profile row")
        }
        return B03Settings(rows[0][1],profiles).also { require(encode(it)==raw) }
    }
}
