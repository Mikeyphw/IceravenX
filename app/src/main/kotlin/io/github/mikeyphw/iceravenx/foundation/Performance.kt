package io.github.mikeyphw.iceravenx.foundation

/** Diagnostics contain counters and durations only, never browsing identifiers or error text. */
data class PerformanceSettings(val suspendOnPressure:Boolean=false,val inactiveMinutes:Int=10){init{require(inactiveMinutes in 5..120)}}
enum class DiagnosticArea { GECKO, ROUTING, DOWNLOADS, MEDIA, EXTENSIONS, WORKSPACES, FOUNDATION }
data class DiagnosticCount(val events:Long=0,val samples:Long=0,val totalNanos:Long=0,val maxNanos:Long=0) {
    init {require(events in 0..1000000000 && samples in 0..1000000000 && totalNanos>=0 && maxNanos in 0..totalNanos && (samples!=0L || totalNanos==0L))}
}
class DiagnosticMeter {
    private val counts=mutableMapOf<DiagnosticArea,DiagnosticCount>()
    @Synchronized fun event(code:String) {
        val area=when {
            code.startsWith("LINK_")||code.startsWith("ROUTE_")||code.startsWith("APP_LINKS:")||code.startsWith("URL_ROUTING:")->DiagnosticArea.ROUTING
            code.startsWith("DOWNLOAD_")||code.startsWith("TRANSFER_")||code.startsWith("DOWNLOADS:")->DiagnosticArea.DOWNLOADS
            code.startsWith("MEDIA_")||code.startsWith("MEDIA:")->DiagnosticArea.MEDIA
            code.startsWith("EXTENSION_")||code.startsWith("EXTENSIONS:")->DiagnosticArea.EXTENSIONS
            code.startsWith("WORKSPACE_")||code.startsWith("WORKSPACES:")->DiagnosticArea.WORKSPACES
            code.startsWith("GECKO_")||code.startsWith("GECKO:")->DiagnosticArea.GECKO
            else->DiagnosticArea.FOUNDATION
        }
        val old=counts[area]?:DiagnosticCount();counts[area]=old.copy(events=(old.events+1).coerceAtMost(1000000000))
    }
    @Synchronized fun duration(area:DiagnosticArea,nanos:Long) {
        if(nanos<0)return
        val old=counts[area]?:DiagnosticCount();val total=if(Long.MAX_VALUE-old.totalNanos<nanos)Long.MAX_VALUE else old.totalNanos+nanos
        counts[area]=old.copy(samples=(old.samples+1).coerceAtMost(1000000000),totalNanos=total,maxNanos=maxOf(old.maxNanos,nanos))
    }
    @Synchronized fun snapshot()=DiagnosticArea.entries.associateWith{counts[it]?:DiagnosticCount()}
    @Synchronized fun clear(){counts.clear()}
}
data class PressureResult(val eligible:Int,val requested:Boolean,val observed:Boolean){init{require(eligible in -1..4096&&(!observed||requested))}}
object PressurePolicy {
    fun isPressure(level:Int)=level in setOf(10,15,40,60,80)
    fun candidate(book:WorkspaceBook,tabs:List<WorkspaceTab>,now:Long,minutes:Int):WorkspaceTab? {
        require(minutes in 5..120 && now>=0)
        return tabs.filter{it.regular&&!it.privateTab&&book.member(it.key)!=null&&book.suspendable(it)&&it.lastAccess in 1..now&&now-it.lastAccess>=minutes*60000L}.minWithOrNull(compareBy<WorkspaceTab>{it.lastAccess}.thenBy{it.key.id})
    }
    fun canRequest(previous:Long,now:Long)=now>=0&&(previous<0||now>=previous&&now-previous>=60000L)
}
data class PerformanceSample(val heapUsed:Long=0,val heapMax:Long=0,val availableMemory:Long=-1,val totalMemory:Long=-1,val lowMemory:Boolean=false,
    val trimLevel:Int=-1,val pressureEvents:Long=0,val exitCrashes:Int=-1,val eligibleTabs:Int=-1,val suspendRequests:Long=0,val suspendObserved:Long=0) {
    init {require(heapUsed in 0..heapMax && availableMemory>=-1 && totalMemory>=-1 && (availableMemory<0||totalMemory<0||availableMemory<=totalMemory) && trimLevel in -1..100 && pressureEvents in 0..1000000000 && exitCrashes in -1..16 && eligibleTabs in -1..4096 && suspendRequests in 0..1000000000 && suspendObserved in 0..suspendRequests)}
}
data class AdvancedReport(val revision:Long,val received:Long,val readings:Map<GeckoKey,GeckoReading>,val performance:PerformanceSample?,val counts:Map<DiagnosticArea,DiagnosticCount>) {
    init {require(revision>=0&&received>=0&&readings.size<=GeckoKey.entries.size&&counts.size<=DiagnosticArea.entries.size&&readings.all{(k,r)->(r.stock==null||k.admits(r.stock,false))&&(r.requested==null||k.admits(r.requested,true))&&(r.effective==null||k.admits(r.effective,false))}&& (performance!=null||counts.isEmpty()))}
}
object AdvancedReportCodec {
    const val MAX=16384
    private fun value(v:GeckoValue?)=v?.wire()?:"-"
    fun encode(r:AdvancedReport):String {
        val readings=r.readings.entries.sortedBy{it.key.ordinal}.joinToString(";"){(k,v)->listOf(k.name,value(v.stock),value(v.requested),value(v.effective),v.state.name).joinToString(",")}
        val sample=r.performance?.let{p->listOf(p.heapUsed,p.heapMax,p.availableMemory,p.totalMemory,if(p.lowMemory)1 else 0,p.trimLevel,p.pressureEvents,p.exitCrashes,p.eligibleTabs,p.suspendRequests,p.suspendObserved).joinToString(",")}?:"-"
        val counts=r.counts.entries.sortedBy{it.key.ordinal}.joinToString(";"){(k,v)->listOf(k.name,v.events,v.samples,v.totalNanos,v.maxNanos).joinToString(",")}
        return listOf("1",r.revision,r.received,readings,sample,counts).joinToString("#").also{require(it.length<=MAX)}
    }
    fun decode(raw:String):AdvancedReport {
        require(raw.length<=MAX);val p=raw.split('#');require(p.size==6&&p[0]=="1")
        val readings=if(p[3].isEmpty())emptyList()else p[3].split(';').map{row ->
            val v=row.split(',');require(v.size==5);val k=GeckoKey.valueOf(v[0])
            fun read(i:Int,request:Boolean=false):GeckoValue? = v[i].takeUnless{it=="-"}?.let{k.parse(it,request)}
            k to GeckoReading(read(1),read(2,true),read(3),GeckoState.valueOf(v[4]))
        }
        val s=if(p[4]=="-")null else p[4].split(',').let{v->require(v.size==11&&v[4] in setOf("0","1"));PerformanceSample(v[0].toLong(),v[1].toLong(),v[2].toLong(),v[3].toLong(),v[4]=="1",v[5].toInt(),v[6].toLong(),v[7].toInt(),v[8].toInt(),v[9].toLong(),v[10].toLong())}
        val counts=if(p[5].isEmpty())emptyList()else p[5].split(';').map{row->val v=row.split(',');require(v.size==5);DiagnosticArea.valueOf(v[0]) to DiagnosticCount(v[1].toLong(),v[2].toLong(),v[3].toLong(),v[4].toLong())}
        require(readings.map{it.first}.distinct().size==readings.size&&counts.map{it.first}.distinct().size==counts.size)
        return AdvancedReport(p[1].toLong(),p[2].toLong(),readings.toMap(),s,counts.toMap()).also{require(encode(it)==raw)}
    }
}
