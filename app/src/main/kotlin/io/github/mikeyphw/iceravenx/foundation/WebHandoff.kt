package io.github.mikeyphw.iceravenx.foundation

/** Clipboard is untrusted input, not a signed or authenticated native message.
 * The companion only imports into a visible review form; the existing queue owns admission. */
enum class WebHandoffKind(val wire:String){BATCH("batch"),ROUTE("route")}
data class WebHandoff(val kind:WebHandoffKind,val urls:List<String>){
    init{require(urls.size in 1..(if(kind==WebHandoffKind.BATCH)32 else 1));require(urls.distinct().size==urls.size)
        require(urls.all{it.length in 1..4096&&it==it.trim()&&PublicTransfer.target(it)!=null})}
    fun encode():String=("ICX-W01/1 ${kind.wire}\n"+urls.joinToString("\n")).also{require(it.length<=32000)}
    companion object{
        fun decode(raw:String,expected:WebHandoffKind):WebHandoff{
            require(raw.length in 1..32000&&raw.none{it.isISOControl()&&it!='\n'})
            val lines=raw.split('\n');require(lines.first()=="ICX-W01/1 ${expected.wire}")
            return WebHandoff(expected,lines.drop(1)).also{require(it.encode()==raw)}
        }
    }
}
