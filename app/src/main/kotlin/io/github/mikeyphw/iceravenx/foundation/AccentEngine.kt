package io.github.mikeyphw.iceravenx.foundation

import java.lang.reflect.Modifier
import java.lang.ref.WeakReference

/** Only semantic Acorn accent gradients. Preserve the target stop positions, alpha and neutral fades. */
internal enum class AccentRole { CFR, ACCENT, SUBTLE, TAB_OUTLINE }
internal enum class AccentTheme { LIGHT, DARK, OLED }
internal data class AccentStop(val position:Float,val packed:Long)
internal object AccentEngine {
    fun stops(role:AccentRole,stock:List<AccentStop>,rgb:Int,surface:Int):List<AccentStop> {
        require(rgb in 0..0xffffff && surface in 0..0xffffff)
        require(stock.size in 2..16 && stock.all{it.position.isFinite() && it.position in 0f..1f && it.packed and 0x3fL==0L})
        require(stock.zipWithNext().all{(a,b)->a.position<=b.position})
        val base=AppearanceColor.accessibleAccent(rgb,surface)
        val ink=AppearanceColor.foreground(surface)
        return stock.mapIndexed { i,stop ->
            val original=(stop.packed ushr 32).toInt()
            val alpha=original ushr 24
            val r=original shr 16 and 255;val g=original shr 8 and 255;val b=original and 255
            // Retain neutral transitions (including fully transparent stops) and all opacity.
            if(alpha==0 || (r==g && g==b))stop else {
                val step=(i*100)/(stock.size-1)
                val adjusted=when(role){
                    AccentRole.ACCENT,AccentRole.TAB_OUTLINE -> tone(base,ink,surface,step/4)
                    AccentRole.CFR -> tone(base,ink,surface,step/5)
                    AccentRole.SUBTLE -> AppearanceColor.blend(rgb,surface,if(alpha==255)80+step/10 else step/5)
                }
                stop.copy(packed=((alpha.toLong() shl 24 or adjusted.toLong()) shl 32))
            }
        }
    }
    private fun tone(base:Int,ink:Int,surface:Int,amount:Int):Int {
        // At black/white extremes preserve a tonal gradient without losing contrast.
        val target=if(base==ink)surface else ink
        return (amount downTo 0).map{AppearanceColor.blend(base,target,it)}.first{AppearanceColor.contrast(it,surface)>=4.5}
    }
    /** Representative progress pair for the companion preview, not an assertion of browser rendering. */
    fun preview(rgb:Int,surface:Int):List<Int> {
        val base=AppearanceColor.accessibleAccent(rgb,surface)
        return listOf(base,tone(base,AppearanceColor.foreground(surface),surface,25))
    }
}

/** Target-side objects are created through the exact APK constructors; no field is written. */
internal class AcornAccentAdapter(private val type:(String)->Class<*>) {
    private val prefix="mozilla.components.compose.base.theme."
    private val utils="mozilla.components.compose.base.utils."
    private val gradient=type(prefix+"AcornGradient")
    private val scheme=type(prefix+"AcornGradientScheme")
    private val schemeKt=type(prefix+"AcornGradientSchemeKt")
    private val colors=type(prefix+"AcornColors")
    private val colorsKt=type(prefix+"AcornColorsKt")
    private val gradientType=type(prefix+"AcornGradientType")
    private val stop=type(utils+"ColorStop")
    private val position=type(utils+"Position")
    private val color=type("androidx.compose.ui.graphics.Color")
    private val pair=type("kotlin.Pair")
    private fun field(owner:Class<*>,name:String,expected:Class<*>,static:Boolean=false)=owner.getDeclaredField(name).also {
        require(it.type===expected && Modifier.isPublic(it.modifiers) && Modifier.isFinal(it.modifiers) && Modifier.isStatic(it.modifiers)==static)
    }
    private val schemeFields=listOf("cfr","accent","accentSubtle","tabOutline","privacyMask").map{field(scheme,it,gradient)}
    private val gradientStops=field(gradient,"colorStops",List::class.java)
    private val gradientKind=field(gradient,"type",gradientType)
    private val stopPair=field(stop,"colorStop",pair)
    private val first=field(pair,"first",Any::class.java)
    private val second=field(pair,"second",Any::class.java)
    private val positionValue=field(position,"position",Float::class.javaPrimitiveType!!)
    private val colorValue=field(color,"value",Long::class.javaPrimitiveType!!)
    private val schemeCtor=scheme.getDeclaredConstructor(*Array(5){gradient}).also{require(Modifier.isPublic(it.modifiers))}
    private val gradientCtor=gradient.getDeclaredConstructor(gradientType,List::class.java).also{require(Modifier.isPublic(it.modifiers))}
    private val stopCtor=stop.getDeclaredConstructor(pair).also{require(Modifier.isPublic(it.modifiers))}
    private val pairCtor=pair.getDeclaredConstructor(Any::class.java,Any::class.java).also{require(Modifier.isPublic(it.modifiers))}
    private val colorCtor=color.getDeclaredConstructor(Long::class.javaPrimitiveType).also{require(Modifier.isPublic(it.modifiers))}
    private val paletteFields=listOf("light","dark","oled","private").map{field(colorsKt,it+"ColorPalette",colors,true)}
    private val stockFields=listOf("light","dark","oled","private").map{field(schemeKt,it+"AcornGradientScheme",scheme,true)}
    private data class Cached(val theme:AccentTheme,val rgb:Int,val surface:Int,val original:Any,val replacement:WeakReference<Any>)
    private val cache=ArrayList<Cached>()
    /** Check both identity dimensions: private/unknown/mixed palettes are never transformed. */
    @Synchronized fun theme(palette:Any?,candidate:Any?):AccentTheme? {
        if(palette?.javaClass!==colors || candidate?.javaClass!==scheme)return null
        val index=paletteFields.indexOfFirst{it.get(null)===palette}
        if(index !in 0..2)return null
        val stock=stockFields[index].get(null)
        val expected=AccentTheme.entries[index]
        return expected.takeIf{candidate===stock || cache.any{it.theme==expected && it.original===stock && it.replacement.get()===candidate}}
    }
    @Synchronized fun replace(palette:Any?,candidate:Any?,rgb:Int?,surface:Int?):Any? {
        val theme=theme(palette,candidate) ?: return candidate
        val stock=stockFields[theme.ordinal].get(null)
        if(rgb==null || surface==null)return stock
        cache.removeAll{it.replacement.get()==null}
        cache.firstOrNull{it.theme==theme && it.rgb==rgb && it.surface==surface && it.original===stock}?.replacement?.get()?.let{return it}
        // A bounded cache never trades an unrecognized live replacement for a different scheme.
        if(cache.size>=24)return stock
        val original=schemeFields.map{it.get(stock)}
        val mapped=original.mapIndexed{i,g->if(i==4)g else recolor(g,AccentRole.entries[i],rgb,surface)}
        val result=schemeCtor.newInstance(*mapped.toTypedArray())
        cache+=Cached(theme,rgb,surface,stock,WeakReference(result))
        return result
    }
    private fun recolor(original:Any,role:AccentRole,rgb:Int,surface:Int):Any {
        require(original.javaClass===gradient)
        val source=gradientStops.get(original) as? List<*> ?: error("Unsupported gradient stops")
        require(source.size in 2..16)
        val parts=source.map {
            require(it?.javaClass===stop)
            val p=stopPair.get(it);require(p.javaClass===pair)
            val at=first.get(p);val shade=second.get(p)
            require(at.javaClass===position && shade.javaClass===color)
            at to AccentStop(positionValue.getFloat(at),colorValue.getLong(shade))
        }
        val mapped=AccentEngine.stops(role,parts.map{it.second},rgb,surface)
        val next=mapped.mapIndexed{i,value->if(value==parts[i].second)source[i] else stopCtor.newInstance(pairCtor.newInstance(parts[i].first,colorCtor.newInstance(value.packed)))}
        if(mapped==parts.map{it.second})return original
        return gradientCtor.newInstance(gradientKind.get(original),next)
    }
}
