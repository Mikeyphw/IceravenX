package io.github.mikeyphw.iceravenx.foundation

/** Native state contains no exportable URL or credential. A controller request is valid only for the reviewed session. */
enum class MediaAction(val flag:Long) { PLAY(1), PAUSE(2), STOP(4), SEEK(8), NEXT(128), PREVIOUS(256) }
enum class MediaPlayback { UNKNOWN, STOPPED, PAUSED, PLAYING }
data class MediaIdentity(val tabId:String,val createdAt:Long,val generation:Long) {
    init { require(tabId.isNotBlank()&&tabId.length<=256&&createdAt>=0&&generation>0) }
}
data class MediaObservation(val identity:MediaIdentity,val playback:MediaPlayback,val features:Long,val duration:Double?,val position:Double?,val rate:Double?,val width:Long?,val height:Long?,val audioTracks:Int?,val videoTracks:Int?,val fullscreen:Boolean,val pip:Boolean) {
    init { require(listOf(duration,position,rate).all{it==null||it.isFinite()&&it>=0});require(listOf(width,height).all{it==null||it in 1..65536});require(listOf(audioTracks,videoTracks).all{it==null||it in 0..1024}) }
    fun supports(action:MediaAction) = features and action.flag != 0L
    fun permits(action:MediaAction,seconds:Double?=null):Boolean = supports(action)&&when(action){
        MediaAction.SEEK->seconds!=null&&seconds.isFinite()&&seconds>=0&&duration!=null&&seconds<=duration
        else->seconds==null
    }
    fun canPip(platform:Boolean) = platform&&fullscreen&&!pip&&playback==MediaPlayback.PLAYING&&videoTracks?.let{it>0}==true
    fun audioOnly()=audioTracks?.let{it>0}==true&&videoTracks==0
}
/** No raw source, URL, title or position is written to diagnostics. */
enum class MediaResult { REQUESTED, STALE, UNSUPPORTED, REFUSED, UNKNOWN }
object MediaGate {
    fun request(reviewed:MediaObservation,current:MediaObservation?,action:MediaAction,seconds:Double?=null):MediaResult = when {
        current==null||reviewed.identity!=current.identity -> MediaResult.STALE
        !reviewed.permits(action,seconds)||!current.permits(action,seconds) -> MediaResult.UNSUPPORTED
        else -> MediaResult.REQUESTED
    }
    fun pip(reviewed:MediaObservation,current:MediaObservation?,platform:Boolean):Boolean = current!=null&&reviewed.identity==current.identity&&reviewed.canPip(platform)&&current.canPip(platform)
}
/** Explicit user-mediated direct-file routing only. Native Gecko metadata lacks a protection attestation. */
data class MediaHandoff(val url:String) {
    val mime:String get()=requireNotNull(mimeFor(url))
    init { require(mimeFor(url)!=null) }
    fun encode()="ICX-W03/1\n$url"
    companion object {
        private val formats=mapOf("mp4" to "video/mp4","m4v" to "video/mp4","webm" to "video/webm","ogv" to "video/ogg","mp3" to "audio/mpeg","m4a" to "audio/mp4","aac" to "audio/aac","ogg" to "audio/ogg","oga" to "audio/ogg","opus" to "audio/ogg","wav" to "audio/wav","flac" to "audio/flac")
        fun mimeFor(raw:String):String? {
            if(raw.length !in 1..4096||raw!=raw.trim())return null
            val t=PublicTransfer.target(raw)?:return null
            val h=t.host.lowercase(java.util.Locale.ROOT)
            if(java.net.URI(raw).host?.endsWith(".")!=false||java.net.URI(raw).port==0||!h.contains('.')||h.matches(Regex("[0-9.]+"))||h.endsWith(".local")||h.endsWith(".localhost")||h.endsWith(".internal")||h.endsWith(".onion"))return null
            return formats[t.rawPath.substringAfterLast('.').lowercase(java.util.Locale.ROOT)]
        }
        fun decode(raw:String):MediaHandoff {
            require(raw.length in 1..4110&&raw.startsWith("ICX-W03/1\n")&&raw.count{it=='\n'}==1)
            return MediaHandoff(raw.substringAfter('\n')).also{require(it.encode()==raw)}
        }
    }
}
/** An orientation change belongs to the reviewed fullscreen session and is restored only if still owned. */
data class MediaOrientationLease(val identity:MediaIdentity,val previous:Int,val requested:Int) {
    fun restore(current:Int):Int?=previous.takeIf{current==requested}
    fun belongs(observation:MediaObservation?):Boolean=observation?.identity==identity&&observation.fullscreen&&!observation.pip
}
