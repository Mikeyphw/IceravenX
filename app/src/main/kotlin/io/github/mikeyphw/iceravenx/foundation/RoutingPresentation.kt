package io.github.mikeyphw.iceravenx.foundation

import java.util.Locale

/** Read-only presentation and reviewed UI input; the existing policy engines remain authoritative. */
internal object RoutingPresentation {
    enum class LinkPage(val label:String) { POLICY("Policy"), APPS("Apps"), RULES("Rules"), SIMULATOR("Simulator"), BACKUP("Backup & history") }
    enum class TransferPage(val label:String) { PROFILES("Profiles"), ROUTES("Routing rules"), DOWNLOADS("Download rules"), SIMULATOR("Simulator"), QUEUE("Queue"), BACKUP("Backup") }
    enum class RuleFilter(val label:String) { ALL("All"), CONFLICTS("Conflicts"), EXPIRED("Expired") }
    enum class QueueFilter(val label:String) { ALL("All"), ACTIVE("Active"), WAITING("Paused / failed"), FINISHED("Completed"), CANCELLED("Cancelled") }
    enum class QueueAction(val label:String,val verb:String,val review:Boolean) {
        PAUSE("Pause","pause",false), RESUME("Resume / retry","resume",false), RESTART("Retry from start","restart",true),
        CANCEL("Cancel transfer","cancel",true), FORGET("Clear history","forget",true), DELETE("Delete file","delete-complete",true)
    }
    data class RuleRow(val id:String,val title:String,val scope:String,val detail:String,val conflict:Boolean,val expired:Boolean=false)
    fun words(value:Enum<*>):String = value.name.lowercase(Locale.ROOT).replace('_',' ').replaceFirstChar { it.uppercaseChar() }
    fun matches(query:String,vararg values:String):Boolean = query.trim().split(Regex("\\s+")).all { term -> values.any { it.contains(term,ignoreCase=true) } }
    fun filter(rows:List<RuleRow>,query:String,filter:RuleFilter):List<RuleRow> = rows.filter { row ->
        matches(query,row.title,row.scope,row.detail,row.id) && when(filter) {
            RuleFilter.ALL -> true; RuleFilter.CONFLICTS -> row.conflict; RuleFilter.EXPIRED -> row.expired
        }
    }
    fun selector(value:UrlSelector):String = buildString {
        append(value.scheme);append(":")
        if(value.host!=null) { append("//");if(value.subdomains)append("*.");append(value.host);value.port?.let{append(":$it")};append(value.path.orEmpty()) }
        else append(" (any target admitted by policy)")
    }
    fun linkRows(p:LinkProfile,now:Long):List<RuleRow> {
        val conflicts=p.conflicts(now)
        return p.rules.sortedWith(compareByDescending<LinkRule>{it.specificity}.thenByDescending{it.priority}.thenBy{it.id}).map { r ->
            val scope=buildString { append(r.scheme?.let{"$it://"}?:"");if(r.subdomains)append("*.");append(r.domain?:"All domains");r.port?.let{append(":$it")};append(r.path.orEmpty());append(" · ");append(r.app?.pkg?:"All apps") }
            RuleRow(r.id,words(r.mode),scope,"Priority ${r.priority} · ${if(r.active(now))"Active" else "Expired"}${r.preferred?.let{" · prefer ${it.pkg}"}.orEmpty()}",r.id in conflicts,!r.active(now))
        }
    }
    fun routeRows(p:B03Profile):List<RuleRow> {
        val conflicts=p.routeConflicts()
        return p.routes.sortedWith(compareByDescending<NavigationRule>{it.priority}.thenBy{it.id}).map { r ->
            RuleRow(r.id,words(r.action),selector(r.selector),"Priority ${r.priority} · ${if(r.confirm)"Review required" else "Policy decides"}${r.app?.let{" · ${it.pkg}"}.orEmpty()}",r.id in conflicts)
        }
    }
    fun downloadRows(p:B03Profile):List<RuleRow> {
        val conflicts=p.downloadConflicts()
        return p.downloads.sortedWith(compareByDescending<DownloadRule>{it.priority}.thenBy{it.id}).map { r ->
            RuleRow(r.id,words(r.destination),selector(r.selector),"Priority ${r.priority} · ${r.mimePrefix.ifEmpty{"Any MIME"}} · ${r.extension.ifEmpty{"Any extension"}}${r.app?.let{" · ${it.pkg}"}.orEmpty()}",r.id in conflicts)
        }
    }
    fun queue(rows:List<TransferRecord>,query:String,filter:QueueFilter):List<TransferRecord> = rows.filter { r ->
        matches(query,r.spec.filename,r.spec.directory,words(r.phase),r.reason) && when(filter) {
            QueueFilter.ALL -> true;QueueFilter.ACTIVE -> r.phase in setOf(TransferPhase.QUEUED,TransferPhase.RUNNING)
            QueueFilter.WAITING -> r.phase in setOf(TransferPhase.PAUSED,TransferPhase.FAILED)
            QueueFilter.FINISHED -> r.phase==TransferPhase.COMPLETE;QueueFilter.CANCELLED -> r.phase==TransferPhase.CANCELLED
        }
    }
    fun progress(r:TransferRecord):Float? = r.total?.takeIf{it>0}?.let{(r.received.toDouble()/it).toFloat().coerceIn(0f,1f)}
    fun actions(r:TransferRecord):List<QueueAction> = when(r.phase) {
        TransferPhase.QUEUED,TransferPhase.RUNNING -> listOf(QueueAction.PAUSE,QueueAction.CANCEL)
        TransferPhase.PAUSED -> listOfNotNull(QueueAction.RESUME.takeIf{r.attempts<100},QueueAction.CANCEL)
        TransferPhase.FAILED -> listOfNotNull(QueueAction.RESUME.takeIf{r.attempts<100},QueueAction.RESTART.takeIf{r.attempts<100},QueueAction.CANCEL)
        TransferPhase.COMPLETE -> listOf(QueueAction.DELETE);TransferPhase.CANCELLED -> listOf(QueueAction.FORGET)
    }
    /** Progress alone can change while reviewing a running row; ownership, phase and attempt cannot. */
    fun sameTransfer(reviewed:TransferRecord,current:TransferRecord?):Boolean = current!=null && reviewed.spec==current.spec &&
        reviewed.phase==current.phase && reviewed.attempts==current.attempts && reviewed.commitHash==current.commitHash
    fun batch(lines:String,directory:String,max:String,wifi:Boolean,delay:String):BatchTransferRequest {
        require(lines.length<=32000)
        val urls=lines.lines().map{it.trim()}.filter{it.isNotEmpty()}
        return BatchTransferRequest.create(urls,directory,max.toLong(),wifi,delay.toInt())
    }
    fun selectedIndex(index:Int,size:Int):Int?=index.takeIf{it in 0 until size}
    fun reviewCurrent(reviewed:Config,current:Config?,visible:Boolean):Boolean = visible && current==reviewed
}
