package io.github.mikeyphw.iceravenx.foundation

import java.net.URI
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Native identity is never reconstructed from a URL or a tab's position. */
data class TabKey(val id: String, val created: Long) {
    init { require(id.matches(Regex("[A-Za-z0-9_.-]{1,160}")) && created >= 0) }
}
data class WorkspaceTab(val key: TabKey, val privateTab: Boolean, val regular: Boolean,
                        val url: String, val title: String, val lastAccess: Long,
                        val selected: Boolean, val busy: Boolean, val suspended: Boolean) {
    fun eligible() = regular && !privateTab && !selected && !busy && PublicTransfer.web(url) != null
}
enum class GroupColor(val argb: Int) {
    BLUE(0xff5479bf.toInt()), GREEN(0xff32845b.toInt()), AMBER(0xffa76a19.toInt()),
    ROSE(0xffb54a74.toInt()), VIOLET(0xff805bb2.toInt()), SLATE(0xff687380.toInt())
}
data class WorkspaceGroup(val id: String, val name: String, val color: GroupColor = GroupColor.BLUE,
                          val domain: String = "", val subdomains: Boolean = false, val expireHours: Int = 0) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_.-]{1,64}")))
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,63}")) && name.trim()==name)
        require(domain.isEmpty() || WebTarget.parse("https://$domain/")?.host == domain)
        require(domain.isNotEmpty() || !subdomains)
        require(expireHours == 0 || expireHours in 24..8760)
    }
    fun matches(url: String): Boolean = domain.isNotEmpty() && WebTarget.parse(url)?.host?.let { it==domain || subdomains && it.endsWith(".$domain") }==true
}
data class TabMembership(val key: TabKey, val group: String, val pinned: Boolean = false, val manual: Boolean = false)
data class SavedTab(val url: String, val pinned: Boolean = false) {
    init { require(PublicTransfer.web(url)!=null) }
}
data class WorkspaceSnapshot(val id: String, val group: String, val label: String, val time: Long, val tabs: List<SavedTab>) {
    init { require(id.matches(Regex("[A-Za-z0-9_.-]{1,64}")) && label.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,63}")) && time >= 0 && tabs.size in 1..64) }
}
data class ClosedWorkspaceTab(val url: String, val group: String, val time: Long) {
    init { require(PublicTransfer.web(url)!=null && time>=0) }
}
enum class WorkspaceSort { RECENT, TITLE, DOMAIN, GROUP }
data class WorkspaceBook(val groups: List<WorkspaceGroup> = listOf(WorkspaceGroup("inbox","Inbox")),
                         val members: List<TabMembership> = emptyList(), val snapshots: List<WorkspaceSnapshot> = emptyList(),
                         val closed: List<ClosedWorkspaceTab> = emptyList(), val privateBook: Boolean = false) {
    init {
        require(groups.size in 1..32 && groups.any{it.id=="inbox"} && groups.map{it.id}.distinct().size==groups.size)
        require(groups.map{it.name.lowercase(Locale.ROOT)}.distinct().size==groups.size)
        require(members.size<=512 && members.map{it.key}.distinct().size==members.size && members.map{it.key.id}.distinct().size==members.size)
        require(members.all{m->groups.any{it.id==m.group}})
        require(snapshots.size<=16 && snapshots.map{it.id}.distinct().size==snapshots.size && snapshots.all{s->groups.any{it.id==s.group}})
        require(closed.size<=32 && closed.all{c->groups.any{it.id==c.group}})
        require(!privateBook || snapshots.isEmpty() && closed.isEmpty() && groups.all{it.expireHours==0})
    }
    fun group(nameOrId: String) = groups.firstOrNull{it.id==nameOrId} ?: groups.singleOrNull{it.name.equals(nameOrId,true)}
    fun member(key: TabKey) = members.firstOrNull{it.key==key}
    private fun admitted(tab: WorkspaceTab) = tab.regular && tab.privateTab==privateBook
    fun groupFor(tab: WorkspaceTab): String = groups.filter{it.matches(tab.url)}.sortedWith(compareByDescending<WorkspaceGroup>{it.domain.length}.thenBy{it.subdomains}.thenBy{it.id}).firstOrNull()?.id ?: "inbox"
    /** Restore-complete is a native signal; never prune persisted membership during an incomplete startup restore. */
    fun reconcile(tabs: List<WorkspaceTab>, restored: Boolean, previous: List<WorkspaceTab> = emptyList(), now: Long = 0): WorkspaceBook {
        val current=tabs.filter(::admitted);require(current.map{it.key.id}.distinct().size==current.size)
        if(!restored)return this
        val byKey=current.associateBy{it.key}
        val old=members.filter{it.key in byKey}.associateBy{it.key}
        val kept=current.filter{it.key in old};val next=(kept+current.filter{it.key !in old}.take((512-kept.size).coerceAtLeast(0))).map{t->old[t.key]?.let{m->if(!m.manual && !m.pinned)m.copy(group=groupFor(t)) else m} ?: TabMembership(t.key,groupFor(t))}
        val disappeared=if(privateBook)emptyList() else previous.filter{admitted(it)&&it.key !in byKey&&PublicTransfer.web(it.url)!=null}.mapNotNull{t->member(t.key)?.let{ClosedWorkspaceTab(t.url,it.group,now)}}
        return copy(members=next,closed=(disappeared+closed).distinctBy{Triple(it.url,it.group,it.time)}.take(32))
    }
    fun upsert(group: WorkspaceGroup): WorkspaceBook = copy(groups=(groups.filterNot{it.id==group.id}+group).sortedBy{it.id})
    fun remove(id: String): WorkspaceBook {require(id!="inbox" && groups.any{it.id==id});return copy(groups=groups.filterNot{it.id==id},members=members.map{if(it.group==id)it.copy(group="inbox",manual=true)else it},snapshots=snapshots.map{if(it.group==id)it.copy(group="inbox")else it},closed=closed.map{if(it.group==id)it.copy(group="inbox")else it})}
    fun assign(keys: Set<TabKey>, id: String): WorkspaceBook { require(keys.isNotEmpty()&&keys.all{member(it)!=null}&&groups.any{it.id==id});return copy(members=members.map{if(it.key in keys)it.copy(group=id,manual=true)else it}) }
    fun pin(keys: Set<TabKey>, value: Boolean): WorkspaceBook {require(keys.isNotEmpty()&&keys.all{member(it)!=null});return copy(members=members.map{if(it.key in keys)it.copy(pinned=value)else it})}
    fun protected(key: TabKey)=member(key)?.pinned==true
    fun canClose(tab: WorkspaceTab) = admitted(tab) && !tab.busy && !protected(tab.key)
    fun suspendable(tab: WorkspaceTab) = admitted(tab)&&tab.eligible()&&!tab.suspended&&!protected(tab.key)
    fun expired(tab: WorkspaceTab, now: Long):Boolean {
        val ttl=member(tab.key)?.let{m->groups.firstOrNull{it.id==m.group}}?.expireHours ?: 0
        return !privateBook && ttl>0 && tab.eligible() && !protected(tab.key) && tab.lastAccess in 1..now && now-tab.lastAccess>=ttl*3600000L
    }
    fun save(group: String, label: String, tabs: List<WorkspaceTab>, now: Long, id:String=UUID.randomUUID().toString()): WorkspaceBook {
        require(!privateBook && groups.any{it.id==group})
        val saved=tabs.filter{admitted(it)&&member(it.key)?.group==group&&PublicTransfer.web(it.url)!=null}.take(64).map{SavedTab(it.url,protected(it.key))}
        require(saved.isNotEmpty() && (snapshots.size<16 || snapshots.any{it.id==id}));return copy(snapshots=listOf(WorkspaceSnapshot(id,group,label,now,saved))+snapshots.filterNot{it.id==id})
    }
    fun visible(tabs: List<WorkspaceTab>, group: String?, query: String, sort: WorkspaceSort, duplicatesOnly: Boolean):List<WorkspaceTab> {
        val admitted=tabs.filter(::admitted)
        val duplicates=admitted.mapNotNull{duplicateKey(it.url)}.groupingBy{it}.eachCount().filterValues{it>1}.keys
        val q=query.lowercase(Locale.ROOT)
        val cmp=when(sort){WorkspaceSort.RECENT->compareByDescending<WorkspaceTab>{it.lastAccess};WorkspaceSort.TITLE->compareBy{it.title.lowercase(Locale.ROOT)};WorkspaceSort.DOMAIN->compareBy{WebTarget.parse(it.url)?.host.orEmpty()};WorkspaceSort.GROUP->compareBy{member(it.key)?.group.orEmpty()}}
        return admitted.filter{(group==null||member(it.key)?.group==group)&&(!duplicatesOnly||duplicateKey(it.url) in duplicates)&&(q.isEmpty()||it.title.lowercase(Locale.ROOT).contains(q)||it.url.lowercase(Locale.ROOT).contains(q))}.sortedWith(compareByDescending<WorkspaceTab>{protected(it.key)}.then(cmp).thenBy{it.key.id})
    }
    companion object {
        fun privateSession() = WorkspaceBook(groups=listOf(WorkspaceGroup("inbox","Private",GroupColor.VIOLET)),privateBook=true)
        fun duplicateKey(raw: String):String? { val t=WebTarget.parse(raw)?:return null;val u=URI(raw);return "${t.scheme}://${t.host}:${t.port}${t.rawPath}"+(u.rawQuery?.let{"?$it"}?:"")+(u.rawFragment?.let{"#$it"}?:"") }
    }
}
/** Explicit import only: regular workspace layout and snapshots, never native tab identities or private history. */
object WorkspaceCodec {
    const val MAX=1_048_576
    private fun enc(s:String)=Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun dec(s:String):String {require(s.matches(Regex("[A-Za-z0-9_-]*")));val v=String(Base64.getUrlDecoder().decode(s),Charsets.UTF_8);require(enc(v)==s);return v}
    private fun bit(v:Boolean)=if(v)"1" else "0"
    private fun bool(s:String)=when(s){"1"->true;"0"->false;else->error("flag")}
    fun encode(book:WorkspaceBook, portable:Boolean=false):String {
        require(!book.privateBook)
        val rows=mutableListOf(if(portable)"ICX-WORKSPACE/1 export" else "ICX-WORKSPACE/1 state")
        book.groups.sortedBy{it.id}.forEach{g->rows+=listOf("G",g.id,enc(g.name),g.color.name,enc(g.domain),bit(g.subdomains),g.expireHours.toString()).joinToString("|")}
        if(!portable)book.members.sortedBy{it.key.id}.forEach{m->rows+=listOf("T",enc(m.key.id),m.key.created.toString(),m.group,bit(m.pinned),bit(m.manual)).joinToString("|")}
        book.snapshots.forEach{s->rows+=listOf("S",s.id,s.group,enc(s.label),s.time.toString(),s.tabs.joinToString(","){enc(it.url)+":"+bit(it.pinned)}).joinToString("|")}
        if(!portable)book.closed.forEach{c->rows+=listOf("C",enc(c.url),c.group,c.time.toString()).joinToString("|")}
        return rows.joinToString("\n").also{require(it.length<=MAX)}
    }
    fun decode(raw:String, portable:Boolean=false):WorkspaceBook {
        require(raw.length in 1..MAX)
        val rows=raw.split('\n');require(rows.size<=600&&rows.first()==if(portable)"ICX-WORKSPACE/1 export" else "ICX-WORKSPACE/1 state")
        val groups=mutableListOf<WorkspaceGroup>();val members=mutableListOf<TabMembership>();val snapshots=mutableListOf<WorkspaceSnapshot>();val closed=mutableListOf<ClosedWorkspaceTab>()
        rows.drop(1).forEach{r->val p=r.split('|');when(p[0]){
            "G"->{require(p.size==7);groups+=WorkspaceGroup(p[1],dec(p[2]),GroupColor.valueOf(p[3]),dec(p[4]),bool(p[5]),p[6].toInt())}
            "T"->{require(!portable&&p.size==6);members+=TabMembership(TabKey(dec(p[1]),p[2].toLong()),p[3],bool(p[4]),bool(p[5]))}
            "S"->{require(p.size==6);snapshots+=WorkspaceSnapshot(p[1],p[2],dec(p[3]),p[4].toLong(),p[5].split(',').map{val t=it.split(':');require(t.size==2);SavedTab(dec(t[0]),bool(t[1]))})}
            "C"->{require(!portable&&p.size==4);closed+=ClosedWorkspaceTab(dec(p[1]),p[2],p[3].toLong())}
            else->error("record")}}
        val book=WorkspaceBook(groups,members,snapshots,closed);require(encode(book,portable)==raw);return book
    }
    fun importLayout(current:WorkspaceBook, raw:String):WorkspaceBook {
        require(!current.privateBook);val incoming=decode(raw,true)
        // Preserve existing live assignments and protection; imported snapshots do not mutate native tabs.
        val allGroups=(current.groups+incoming.groups.filter{g->current.groups.none{it.id==g.id}}.map{it.copy(expireHours=0)}).sortedBy{it.id}
        require(incoming.groups.all{g->current.groups.none{it.id==g.id && it!=g && it!=g.copy(expireHours=0)}})
        val snapshots=(current.snapshots+incoming.snapshots.filter{s->current.snapshots.none{it.id==s.id}})
        require(incoming.snapshots.all{s->current.snapshots.none{it.id==s.id&&it!=s}})
        return current.copy(groups=allGroups,snapshots=snapshots)
    }
}

/** One-shot suppression is scoped to the newly created native tab, store, URL and monotonic deadline. */
internal class WorkspaceRouteGate {
    private data class Token(val store:Any,val url:String,val until:Long)
    private val tokens=ConcurrentHashMap<TabKey,Token>()
    fun arm(key:TabKey,store:Any,url:String,now:Long) { require(now>=0&&now<=Long.MAX_VALUE-10000&&PublicTransfer.web(url)!=null);expire(now);require(tokens.size<512);require(tokens.putIfAbsent(key,Token(store,url,now+10000))==null) }
    fun consume(key:TabKey,store:Any,url:String,now:Long):Boolean {
        val token=tokens[key] ?: return false
        if(now>token.until){tokens.remove(key,token);return false}
        return token.store===store&&token.url==url&&tokens.remove(key,token)
    }
    fun expire(now:Long){tokens.entries.removeAll{now>it.value.until}}
    fun clear(){tokens.clear()}
    fun discard(key:TabKey){tokens.remove(key)}
}
