package io.github.mikeyphw.iceravenx.foundation

import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/** Browser-provided identities, never URLs or private session state. */
private fun validExtensionText(value:String,max:Int)=value.isNotBlank() && value.length<=max && value.none { it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt() }
data class ExtensionKey(val id:String,val version:String,val signedState:Int) {
    init { require(validExtensionText(id,512)&&validExtensionText(version,128)) }
}
data class ExtensionInfo(val key:ExtensionKey,val name:String,val enabled:Boolean,val privateAllowed:Boolean,
                         val builtIn:Boolean,val temporary:Boolean,val disabledFlags:Int,val blocklistState:Int,
                         val updateDate:String="",val permissions:Map<String,List<String>> = emptyMap()) {
    val manageable get() = !builtIn&&!temporary
    fun canChange(to:Boolean,userFlag:Int):Boolean = manageable && userFlag>0 &&
        (!to || (blocklistState==0 && disabledFlags and userFlag.inv()==0))
    init { require(validExtensionText(name,512)); require(updateDate.length<=256); require(permissions.size<=9 && permissions.values.sumOf { a->a.sumOf { it.length.toLong() } }<=128_000L && permissions.values.all { a->a.size<=1024&&a.all{it.length<=4096} }) }
}
data class ExtensionChoice(val key:ExtensionKey,val enabled:Boolean)
data class ExtensionProfile(val name:String,val choices:List<ExtensionChoice>) {
    init { require(validExtensionText(name,80)&&choices.isNotEmpty()&&choices.size<=256&&choices.map{it.key.id}.distinct().size==choices.size) }
}
data class ExtensionBook(val profiles:List<ExtensionProfile> = emptyList(),val favorites:Set<String> = emptySet()) {
    init { require(profiles.size<=32&&profiles.map{it.name}.distinct().size==profiles.size&&favorites.size<=256&&favorites.all{validExtensionText(it,512)}) }
    fun save(profile:ExtensionProfile)=copy(profiles=(profiles.filterNot{it.name==profile.name}+profile).sortedBy{it.name})
    fun remove(name:String)=copy(profiles=profiles.filterNot{it.name==name})
    fun favorite(id:String)=copy(favorites=if(id in favorites)favorites-id else favorites+id)
}
object ExtensionBookCodec {
    const val MAX=1_000_000
    private fun enc(s:String)=Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun dec(s:String)=String(Base64.getUrlDecoder().decode(s),Charsets.UTF_8).also{require(enc(it)==s)}
    fun encode(b:ExtensionBook):String=buildList {
        add("ICX-EXTENSIONS-1")
        for(f in b.favorites.sorted())add("F|${enc(f)}")
        for(p in b.profiles.sortedBy{it.name}) {
            add("P|${enc(p.name)}")
            for(c in p.choices.sortedBy{it.key.id})add("E|${enc(c.key.id)}|${enc(c.key.version)}|${c.key.signedState}|${if(c.enabled)1 else 0}")
        }
    }.joinToString("\n").also{require(it.length<=MAX)}
    fun decode(raw:String):ExtensionBook {
        require(raw.length<=MAX);val lines=raw.split('\n');require(lines.firstOrNull()=="ICX-EXTENSIONS-1")
        val favorites=mutableSetOf<String>();val profiles=mutableListOf<ExtensionProfile>();var name:String?=null;val choices=mutableListOf<ExtensionChoice>()
        fun finish(){name?.let{profiles+=ExtensionProfile(it,choices.toList());choices.clear()}}
        for(line in lines.drop(1)) {
            val p=line.split('|');when(p.first()) {
                "F"->{require(p.size==2&&name==null&&favorites.add(dec(p[1]))&&favorites.size<=256)}
                "P"->{require(p.size==2);finish();require(profiles.size<32);name=dec(p[1])}
                "E"->{require(p.size==5&&name!=null&&choices.size<256);choices+=ExtensionChoice(ExtensionKey(dec(p[1]),dec(p[2]),p[3].toInt()),when(p[4]){"1"->true;"0"->false;else->error("flag")})}
                else->error("record")
            }
        };finish();return ExtensionBook(profiles,favorites).also{require(encode(it)==raw)}
    }
}
/** Explicit captured desired states only: new, protected or changed versions are never silently changed. */
object ExtensionPlan {
    fun prepare(choices:List<ExtensionChoice>,live:List<ExtensionInfo>,userFlag:Int):List<ExtensionChoice> {
        require(choices.size<=256&&choices.map{it.key.id}.distinct().size==choices.size)
        require(live.size<=1024&&live.map{it.key.id}.distinct().size==live.size)
        val byId=live.associateBy{it.key.id}
        return choices.filter { choice ->
            val now=byId[choice.key.id] ?: error("extension missing")
            require(now.key==choice.key&&now.manageable)
            if(now.enabled==choice.enabled)false else {require(now.canChange(choice.enabled,userFlag));true}
        }.sortedWith(compareBy<ExtensionChoice>{it.enabled}.thenBy{it.key.id})
    }
    fun snapshot(live:List<ExtensionInfo>)=live.filter{it.manageable}.map{ExtensionChoice(it.key,it.enabled)}.sortedBy{it.key.id}
    fun disable(live:List<ExtensionInfo>)=live.filter{it.manageable&&it.enabled}.map{ExtensionChoice(it.key,false)}.sortedBy{it.key.id}
}
/** A single in-flight native operation. Unknown outcome requires restart, not replay. */
class ExtensionOperationGate {
    enum class State { READY, RUNNING, UNCERTAIN }
    var state=State.READY;private set
    private var sequence=0L
    fun begin():Long { check(state==State.READY);state=State.RUNNING;return ++sequence }
    fun current(token:Long)=state==State.RUNNING&&token==sequence
    fun complete(token:Long,verified:Boolean):Boolean {
        if(!current(token))return false
        state=if(verified)State.READY else State.UNCERTAIN;return true
    }
}

/** Confirmation is bound to the exact observed extension state, not just an ID or desired bit. */
data class ExtensionReview(val steps:List<ExtensionChoice>,val observed:Map<String,ExtensionInfo>) {
    init { require(steps.isNotEmpty() && steps.map{it.key.id}.distinct().size==steps.size && observed.keys==steps.map{it.key.id}.toSet()) }
    fun before(choice:ExtensionChoice,current:ExtensionInfo,userFlag:Int):Boolean =
        observed[choice.key.id]==current && choice in steps && current.key==choice.key &&
            current.enabled!=choice.enabled && current.canChange(choice.enabled,userFlag)
    fun after(choice:ExtensionChoice,current:ExtensionInfo,userFlag:Int):Boolean {
        val prior=observed[choice.key.id] ?: return false
        return choice in steps && current.enabled==choice.enabled &&
            current.copy(enabled=prior.enabled,disabledFlags=prior.disabledFlags)==prior &&
            (current.disabledFlags and userFlag.inv())==(prior.disabledFlags and userFlag.inv()) &&
            (!choice.enabled || current.disabledFlags==0)
    }
    companion object {
        fun prepare(choices:List<ExtensionChoice>,live:List<ExtensionInfo>,userFlag:Int):ExtensionReview? {
            val plan=ExtensionPlan.prepare(choices,live,userFlag)
            if(plan.isEmpty())return null
            val ids=plan.map{it.key.id}.toSet()
            return ExtensionReview(plan,live.filter{it.key.id in ids}.associateBy{it.key.id})
        }
    }
}
/** Gecko's callbacks can arrive late; consume exactly one outcome, including errors. */
class ExtensionCallbackLatch {
    private val used=AtomicBoolean(false)
    fun accept()=used.compareAndSet(false,true)
}
/** Observations only, never an update request or a version check against a network service. */
class ExtensionUpdateTracker {
    private var last=emptyMap<String,Pair<String,String>>()
    private var changed=emptySet<String>()
    fun observe(entries:List<ExtensionInfo>) {
        require(entries.size<=1024&&entries.map{it.key.id}.distinct().size==entries.size)
        val next=entries.associate{it.key.id to (it.key.version to it.updateDate)}
        changed=changed.intersect(next.keys)+next.filter{(id,value)->last[id]?.let{it!=value}==true}.keys
        last=next
    }
    fun changed(id:String)=id in changed
    fun clear(){last=emptyMap();changed=emptySet()}
}
