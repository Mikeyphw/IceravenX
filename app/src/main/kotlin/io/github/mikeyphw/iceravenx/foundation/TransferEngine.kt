package io.github.mikeyphw.iceravenx.foundation

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Owned-file transfer. No CookieHandler, browser headers, arbitrary shell, or opaque responses. */
data class TransferSpec(val id: String, val url: String, val filename: String, val directory: String,
                        val mime: String? = null, val maxBytes: Long = 0L, val wifiOnly: Boolean = false,
                        val earliest: Long = 0L) {
    init {
        require(id.matches(Regex("[a-f0-9]{64}")) && PublicTransfer.target(url)!=null)
        require(PublicTransfer.filename(filename)!=null && PublicTransfer.directory(directory)!=null)
        require(mime==null || PublicTransfer.mime(mime)==mime)
        require(maxBytes in 0..(1L shl 50) && earliest>=0)
    }
    val duplicateKey get() = digest(url + "\u0000" + directory + "\u0000" + filename)
    companion object {
        fun digest(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).hex()
    }
}
enum class TransferPhase { QUEUED, RUNNING, PAUSED, COMPLETE, FAILED, CANCELLED }
data class TransferRecord(val spec: TransferSpec,val phase:TransferPhase=TransferPhase.QUEUED,
                          val received:Long=0,val total:Long?=null,val etag:String?=null,
                          val reason:String="",val attempts:Int=0,val commitHash:String?=null) {
    init { require(received>=0 && (total==null || total>=received) && attempts in 0..100 && reason.length<=64 && (commitHash==null || commitHash.matches(Regex("[a-f0-9]{64}"))) && (etag==null || TransferEngine.strongTag(etag))) }
    fun transition(next:TransferPhase):TransferRecord {
        val valid=when(phase){
            TransferPhase.QUEUED->setOf(TransferPhase.RUNNING,TransferPhase.PAUSED,TransferPhase.CANCELLED)
            TransferPhase.RUNNING->setOf(TransferPhase.QUEUED,TransferPhase.COMPLETE,TransferPhase.FAILED,TransferPhase.PAUSED,TransferPhase.CANCELLED)
            TransferPhase.PAUSED,TransferPhase.FAILED->setOf(TransferPhase.QUEUED,TransferPhase.CANCELLED)
            else->emptySet()
        }
        require(next in valid);return copy(phase=next,attempts=if(next==TransferPhase.RUNNING)attempts+1 else attempts,reason="")
    }
}
class TransferRefused(val reasonCode:String):IOException(reasonCode)
class TransferInterrupted:IOException("INTERRUPTED")
data class TransferProgress(val received:Long,val total:Long?,val etag:String?)

/** TLS-only GET with explicit redirect/range validation and a byte limit checked before every write. */
object TransferEngine {
    fun strongTag(s:String)=s.length in 2..512 && s.startsWith('"') && s.endsWith('"') && s.drop(1).dropLast(1).none { it.isISOControl() || it=='"' }
    private fun requireTransfer(ok:Boolean,reason:String){if(!ok)throw TransferRefused(reason)}
    private fun length(c:HttpURLConnection):Long?=c.getHeaderField("Content-Length")?.let { v->v.toLongOrNull()?.takeIf { it>=0 } ?: throw TransferRefused("INVALID_LENGTH") }
    fun execute(spec:TransferSpec,part:File,record:TransferRecord,active:()->Boolean,
                progress:(TransferProgress)->Unit, connect:(String)->HttpURLConnection={raw->
                    // URLConnection can use a process-wide CookieHandler. The Android companion never
                    // configures one; refuse a nonempty handler rather than exporting any cookie.
                    if(java.net.CookieHandler.getDefault()!=null) throw TransferRefused("AMBIENT_AUTH")
                    (URI(raw).toURL().openConnection(java.net.Proxy.NO_PROXY) as HttpsURLConnection)
                }):TransferProgress {
        requireTransfer(spec==record.spec,"IDENTITY_MISMATCH")
        requireTransfer(!java.nio.file.Files.isSymbolicLink(part.toPath()),"UNSAFE_PART")
        var offset=if(part.isFile && record.etag!=null && record.received<=part.length())record.received else 0L
        var validator=record.etag.takeIf { offset>0 }
        var url=spec.url;var hops=0
        if(spec.maxBytes>0 && offset>spec.maxBytes)throw TransferRefused("SIZE_LIMIT")
        while(true){
            if(!active())throw TransferInterrupted()
            requireTransfer(PublicTransfer.target(url)!=null,"UNSAFE_REDIRECT")
            val c=connect(url)
            try {
                c.instanceFollowRedirects=false;c.connectTimeout=15000;c.readTimeout=15000;c.requestMethod="GET"
                c.useCaches=false;c.setRequestProperty("Accept-Encoding","identity")
                if(offset>0){c.setRequestProperty("Range","bytes=$offset-");c.setRequestProperty("If-Range",validator!!)}
                val status=c.responseCode
                if(status in setOf(301,302,303,307,308)){
                    val location=c.getHeaderField("Location") ?: throw TransferRefused("INVALID_REDIRECT")
                    requireTransfer(++hops<=5,"REDIRECT_LIMIT")
                    // A resumed transfer is tied to a representation, not an arbitrary redirect target.
                    if(offset>0){offset=0;validator=null}
                    url=try{URI(url).resolve(location).toString()}catch(_:Exception){throw TransferRefused("INVALID_REDIRECT")};continue
                }
                if(status==416 && offset>0){offset=0;validator=null;continue}
                requireTransfer(status==200 || status==206,"HTTP_${status.coerceIn(0,999)}")
                val coding=c.getHeaderField("Content-Encoding")
                requireTransfer(coding==null || coding.equals("identity",true),"CONTENT_ENCODING")
                val tag=c.getHeaderField("ETag")?.takeIf(::strongTag)
                val bodyLength=length(c)
                val total=if(status==206){
                    requireTransfer(offset>0 && tag==validator,"RANGE_VALIDATOR")
                    val m=Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(c.getHeaderField("Content-Range") ?: "") ?: throw TransferRefused("CONTENT_RANGE")
                    val start=m.groupValues[1].toLongOrNull();val end=m.groupValues[2].toLongOrNull();val size=m.groupValues[3].toLongOrNull()
                    requireTransfer(start==offset && end!=null && size!=null && end>=offset && end==size-1 && (bodyLength==null || bodyLength==size-offset),"CONTENT_RANGE")
                    size
                }else{offset=0;bodyLength}
                if(spec.maxBytes>0 && total!=null && total>spec.maxBytes)throw TransferRefused("SIZE_LIMIT")
                var received=offset
                RandomAccessFile(part,"rw").use { out ->
                    out.setLength(offset);out.seek(offset)
                    progress(TransferProgress(received,total,tag))
                    c.inputStream.use { input ->
                        val buf=ByteArray(64*1024);var checkpoint=received
                        while(true){
                            if(!active())throw TransferInterrupted()
                            val n=input.read(buf);if(n<0)break;if(n==0)continue
                            requireTransfer(received<=Long.MAX_VALUE-n && (spec.maxBytes==0L || received+n<=spec.maxBytes),"SIZE_LIMIT")
                            requireTransfer(total==null || received+n<=total,"BODY_LENGTH")
                            out.write(buf,0,n);received+=n
                            if(received-checkpoint>=1024*1024){out.fd.sync();progress(TransferProgress(received,total,tag));checkpoint=received}
                        }
                    }
                    out.fd.sync()
                    requireTransfer(total==null || received==total,"INCOMPLETE_BODY")
                }
                if(!active())throw TransferInterrupted()
                return TransferProgress(received,total ?: received,tag).also(progress)
            }finally{c.disconnect()}
        }
    }
}

/** W01 versioned value contract. Actual cross-extension transport/authentication belongs to W00/W01. */
data class BatchTransferRequest(val version:Int=1,val requestId:String,val urls:List<String>,val directory:String,
                               val maxBytes:Long=0,val wifiOnly:Boolean=false,val delayMinutes:Int=0){
    init{require(version==1&&requestId.matches(Regex("[a-f0-9-]{36}"))&&urls.size in 1..32&&urls.distinct().size==urls.size&&urls.all{PublicTransfer.target(it)!=null}&&PublicTransfer.directory(directory)!=null&&maxBytes in 0..(1L shl 50)&&delayMinutes in 0..10080)}
    fun specs(now:Long):List<TransferSpec>{require(now in 0..Long.MAX_VALUE-604800000L);return urls.mapIndexed{i,u->TransferSpec(TransferSpec.digest("batch\u0000$requestId\u0000$i\u0000$u"),u,PublicTransfer.inferredName(u),directory,null,maxBytes,wifiOnly,now+delayMinutes*60000L)}}
    companion object{fun create(urls:List<String>,directory:String,maxBytes:Long,wifiOnly:Boolean,delayMinutes:Int)=BatchTransferRequest(requestId=UUID.randomUUID().toString(),urls=urls,directory=directory,maxBytes=maxBytes,wifiOnly=wifiOnly,delayMinutes=delayMinutes)}
}
