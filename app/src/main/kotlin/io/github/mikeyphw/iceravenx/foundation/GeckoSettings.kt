package io.github.mikeyphw.iceravenx.foundation

/** Only reviewed GeckoView settings. A missing request means preserve stock, not a guessed default. */
enum class GeckoScope { RUNTIME, SESSION }
enum class GeckoKind { BOOLEAN, FONT, CHOICE, UNAVAILABLE }
enum class GeckoKey(val label: String, val scope: GeckoScope, val kind: GeckoKind, val choices: Set<String> = emptySet()) {
    FONT_SCALE("Web font scale", GeckoScope.RUNTIME, GeckoKind.FONT),
    FONT_INFLATION("Font inflation", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    COLOR_SCHEME("Web color scheme", GeckoScope.RUNTIME, GeckoKind.CHOICE, setOf("SYSTEM", "LIGHT", "DARK")),
    ACCESSIBILITY("Force accessibility", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    FORCE_ZOOM("Allow user scaling", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    DOUBLE_TAP_ZOOM("Double-tap zoom", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    INPUT_AUTO_ZOOM("Input auto zoom", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    EXTENSION_PROCESS("Enable separate extension process", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    REMOTE_DEBUG("Remote debugging (temporary)", GeckoScope.RUNTIME, GeckoKind.BOOLEAN),
    VIEWPORT("Viewport", GeckoScope.SESSION, GeckoKind.CHOICE, setOf("MOBILE", "DESKTOP")),
    USER_AGENT("User agent mode", GeckoScope.SESSION, GeckoKind.CHOICE, setOf("MOBILE", "DESKTOP", "VR")),
    INACTIVE_MEDIA("Suspend media while inactive", GeckoScope.SESSION, GeckoKind.BOOLEAN),
    FULL_ACCESSIBILITY("Full accessibility tree", GeckoScope.SESSION, GeckoKind.BOOLEAN),
    SCROLL_FACTOR("Scroll factor — no admitted Gecko API", GeckoScope.RUNTIME, GeckoKind.UNAVAILABLE);

    fun admits(value: GeckoValue, request: Boolean): Boolean = when (kind) {
        GeckoKind.BOOLEAN -> value is GeckoValue.Flag && (!request || this !in setOf(EXTENSION_PROCESS, REMOTE_DEBUG) || value.enabled)
        GeckoKind.FONT -> value is GeckoValue.Font && (!request || !value.automatic && value.factor in 0.5f..3f)
        GeckoKind.CHOICE -> value is GeckoValue.Choice && value.name in choices && (!request || this != USER_AGENT || value.name != "VR")
        GeckoKind.UNAVAILABLE -> false
    }
    fun parse(raw: String, request: Boolean): GeckoValue {
        val value = when(kind) {
            GeckoKind.BOOLEAN -> GeckoValue.Flag(when(raw) { "1" -> true; "0" -> false; else -> error("flag") })
            GeckoKind.FONT -> { val parts=raw.split(':');require(parts.size==2);GeckoValue.Font(when(parts[0]){"1"->true;"0"->false;else->error("auto")},parts[1].toFloat()) }
            GeckoKind.CHOICE -> GeckoValue.Choice(raw)
            GeckoKind.UNAVAILABLE -> error("unavailable setting")
        }
        require(admits(value, request) && value.wire()==raw);return value
    }
}
sealed interface GeckoValue {
    fun wire(): String
    data class Flag(val enabled: Boolean): GeckoValue { override fun wire()=if(enabled)"1" else "0" }
    /** Automatic scaling can change its observed factor when the OS configuration changes. */
    data class Font(val automatic: Boolean, val factor: Float): GeckoValue {
        init { require(factor.isFinite() && factor > 0f && factor <= 10f) }
        override fun wire()=(if(automatic)"1" else "0")+":"+factor.toString()
    }
    data class Choice(val name: String): GeckoValue { init { require(name.matches(Regex("[A-Z_]{1,20}"))) }; override fun wire()=name }
}
fun GeckoValue.matches(other: GeckoValue?): Boolean = if (this is GeckoValue.Font && automatic && other is GeckoValue.Font) other.automatic else this==other
fun GeckoValue.label(): String = when(this){is GeckoValue.Flag->if(enabled)"On" else "Off";is GeckoValue.Font->if(automatic)"Automatic ($factor)" else "${factor}×";is GeckoValue.Choice->name.lowercase().replaceFirstChar{it.uppercase()}}

data class GeckoProfile(val name: String, val values: Map<GeckoKey, GeckoValue> = emptyMap()) {
    init {
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _-]{0,31}")) && name==name.trim())
        require(values.size<=GeckoKey.entries.size && values.all{(key,value)->key!=GeckoKey.REMOTE_DEBUG&&key.admits(value,true)})
    }
    fun edit(key: GeckoKey, value: GeckoValue?) = copy(values=if(value==null)values-key else values+(key to value))
}
data class GeckoConfiguration(val profiles: List<GeckoProfile> = listOf(GeckoProfile("Default")), val selected: String = "Default", val debugUntil: Long = 0) {
    init { require(profiles.size in 1..12 && profiles.map{it.name}.distinct().size==profiles.size && profiles.any{it.name==selected} && debugUntil in 0..Long.MAX_VALUE-600000) }
    val current get()=profiles.single{it.name==selected}
    fun edit(key: GeckoKey,value: GeckoValue?)=copy(profiles=profiles.map{if(it.name==selected)it.edit(key,value) else it},debugUntil=0)
    fun choose(name:String)=copy(selected=name,debugUntil=0)
    fun add(name:String)=copy(profiles=profiles+current.copy(name=name),selected=name,debugUntil=0)
    fun remove()=copy(profiles=profiles.filterNot{it.name==selected},selected=profiles.first{it.name!=selected}.name,debugUntil=0)
    fun reset()=copy(profiles=profiles.map{if(it.name==selected)GeckoProfile(it.name)else it},debugUntil=0)
    fun requested(now:Long): Map<GeckoKey, GeckoValue> = if(now>=0 && debugUntil>now && debugUntil-now<=600000) current.values+(GeckoKey.REMOTE_DEBUG to GeckoValue.Flag(true)) else current.values
}
object GeckoCodec {
    const val MAX = 16384
    private fun profile(p: GeckoProfile) = p.name+":"+p.values.entries.sortedBy{it.key.ordinal}.joinToString(";"){it.key.name+"="+it.value.wire()}
    private fun readProfile(raw:String):GeckoProfile {
        val parts=raw.split(':',limit=2);require(parts.size==2)
        val pairs=if(parts[1].isEmpty())emptyList()else parts[1].split(';').map{ val kv=it.split('=',limit=2);require(kv.size==2);val k=GeckoKey.valueOf(kv[0]);k to k.parse(kv[1],true) }
        require(pairs.map{it.first}.distinct().size==pairs.size);return GeckoProfile(parts[0],pairs.toMap())
    }
    fun encode(c:GeckoConfiguration)=listOf("1",c.selected,c.debugUntil.toString(),c.profiles.joinToString("~",transform=::profile)).joinToString("#").also{require(it.length<=MAX)}
    fun decode(raw:String):GeckoConfiguration {
        require(raw.length<=MAX);val p=raw.split('#');require(p.size==4&&p[0]=="1")
        val result=GeckoConfiguration(p[3].split('~').map(::readProfile),p[1],p[2].toLong());require(encode(result)==raw);return result
    }
    fun export(c:GeckoConfiguration)="ICX-M09/1\n"+encode(c.copy(debugUntil=0))
    fun import(raw:String):GeckoConfiguration { require(raw.startsWith("ICX-M09/1\n")&&raw.length<=MAX+10);val c=decode(raw.substringAfter('\n'));require(c.debugUntil==0L);return c }
}

enum class GeckoState { STOCK, APPLIED, MATCHES_STOCK, UNAVAILABLE, CONFLICT, REFUSED, RESTORE_FAILED, DISABLED }
data class GeckoReading(val stock: GeckoValue?, val requested: GeckoValue?, val effective: GeckoValue?, val state: GeckoState)
interface GeckoPort {
    val identity: Any
    val scope: GeckoScope
    fun read(key: GeckoKey): GeckoValue?
    fun write(key: GeckoKey, value: GeckoValue)
    fun alive(): Boolean
}

/** Main-thread owner lease. Never writes an unavailable key or overwrites a later stock/user change. */
class GeckoLease(private val port: GeckoPort) {
    private data class Ownership(val baseline:GeckoValue,val applied:GeckoValue)
    private val owned=mutableMapOf<GeckoKey,Ownership>()
    private val matched=mutableMapOf<GeckoKey,GeckoValue>()
    private val blocked=mutableMapOf<GeckoKey,GeckoState>()
    private var revision=-1L
    fun belongs(candidate:GeckoPort)=port.identity===candidate.identity && port.scope==candidate.scope
    fun pendingRestoration()=owned.isNotEmpty()
    fun owns(key:GeckoKey)=key in owned
    private fun read(key:GeckoKey):GeckoValue? = try{port.read(key)?.takeIf{key.admits(it,false)}}catch(_:Exception){null}catch(_:LinkageError){null}
    private fun writeVerified(key:GeckoKey,value:GeckoValue):Boolean = try{port.write(key,value);value.matches(read(key))}catch(_:Exception){false}catch(_:LinkageError){false}
    fun reconcile(requests:Map<GeckoKey,GeckoValue>,revision:Long):Map<GeckoKey,GeckoReading> {
        require(revision>=0);require(requests.all{(k,v)->k.scope==port.scope&&k.admits(v,true)})
        if(this.revision!=revision){blocked.clear();matched.clear();this.revision=revision}
        if(!port.alive()){owned.clear();blocked.clear();matched.clear();return emptyMap()}
        val result=linkedMapOf<GeckoKey,GeckoReading>()
        for(key in GeckoKey.entries.filter{it.scope==port.scope}) {
            val desired=requests[key];val lease=owned[key];val current=read(key)
            fun row(state:GeckoState, effective:GeckoValue?=current, stock:GeckoValue?=lease?.baseline?:current)=GeckoReading(stock,desired,effective,state)
            if(lease!=null && current==null){result[key]=row(GeckoState.RESTORE_FAILED);continue}
            if(lease!=null && !lease.applied.matches(current)) {
                owned.remove(key);blocked[key]=GeckoState.CONFLICT
                result[key]=row(GeckoState.CONFLICT);continue
            }
            if(desired==null) {
                matched.remove(key)
                if(lease!=null){
                    if(writeVerified(key,lease.baseline)){owned.remove(key);blocked.remove(key);result[key]=row(GeckoState.STOCK,read(key))}
                    else {val actual=read(key);if(actual!=null)owned[key]=Ownership(lease.baseline,actual);result[key]=row(GeckoState.RESTORE_FAILED,actual)}
                }else result[key]=row(if(current==null)GeckoState.UNAVAILABLE else GeckoState.STOCK)
                continue
            }
            if(current==null){result[key]=row(GeckoState.UNAVAILABLE);continue}
            if(matched[key]?.matches(current)==false){matched.remove(key);blocked[key]=GeckoState.CONFLICT}
            val denied=blocked[key]
            if(denied!=null){result[key]=row(denied);continue}
            if(desired.matches(current)){if(lease==null)matched[key]=desired;result[key]=row(if(lease==null)GeckoState.MATCHES_STOCK else GeckoState.APPLIED);continue}
            val baseline=lease?.baseline?:current
            if(writeVerified(key,desired)){
                owned[key]=Ownership(baseline,desired);result[key]=row(GeckoState.APPLIED,read(key),baseline)
            } else {
                // A setter can partially change state before throwing. Restore the immediate preimage;
                // retain an observed failed-restore lease, rather than claiming rollback succeeded.
                val restored=writeVerified(key,current)
                val actual=read(key)
                if(restored){if(lease==null)owned.remove(key) else owned[key]=lease;blocked[key]=GeckoState.REFUSED;result[key]=row(GeckoState.REFUSED,actual,baseline)}
                else {if(actual!=null)owned[key]=Ownership(baseline,actual) else owned[key]=Ownership(baseline,desired);blocked[key]=GeckoState.RESTORE_FAILED;result[key]=row(GeckoState.RESTORE_FAILED,actual,baseline)}
            }
        }
        return result
    }
}
