package io.github.mikeyphw.iceravenx.runtime

import android.content.Context
import android.os.Build
import io.github.mikeyphw.iceravenx.foundation.*
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Modifier

/** Exact target-only UI adapters. Never mutate original Compose models or browser preferences. */
internal class AppearanceSurfaces(private val loader:ClassLoader) {
    private fun type(name:String)=Class.forName(name,false,loader)
    private val section=type("org.mozilla.fenix.components.menu.MenuSectionConfiguration")
    private val registry=type("org.mozilla.fenix.components.menu.MenuItemsRegistry")
    private val mode=type("org.mozilla.fenix.components.menu.MenuPresentationMode")
    private val configConstructor=section.getDeclaredConstructor(String::class.java,mode,List::class.java,Boolean::class.javaPrimitiveType).also{require(Modifier.isPublic(it.modifiers))}
    val menuConstructor:Constructor<*> =registry.getDeclaredConstructor(List::class.java,type("org.mozilla.fenix.components.menu.MenuFragment\$buildMenuItemsRegistry\$1")).also{require(Modifier.isPublic(it.modifiers))}
    private val sectionId=section.getDeclaredField("id")
    private val sectionMode=section.getDeclaredField("presentationMode")
    private val sectionItems=section.getDeclaredField("items")
    private val sticky=section.getDeclaredField("isSticky")
    private val settings=type("org.mozilla.fenix.utils.Settings")
    private val font=settings.getDeclaredField("fontSizeFactor\$delegate")
    private val autoBattery=settings.getDeclaredField("shouldUseAutoBatteryTheme\$delegate")
    private val stripEnabled=settings.getDeclaredMethod("isTabStripEnabled")
    private val tabCounter=type("mozilla.components.compose.browser.toolbar.concept.Action\$TabCounterAction")
    private val tabCount=tabCounter.getDeclaredField("count")
    private val tabDescription=tabCounter.getDeclaredField("contentDescription")
    private val privacyMask=tabCounter.getDeclaredField("showPrivacyMask")
    private val tabClick=tabCounter.getDeclaredField("onClick")
    private val counterConstructor=tabCounter.getDeclaredConstructor(Int::class.javaPrimitiveType,String::class.java,Boolean::class.javaPrimitiveType,tabClick.type,type("mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction\$CombinedEventAndMenu"))
    fun activeShortcut(receiver:Any?,original:Any?,appearance:AppearanceSettings):Any? {
        if(receiver?.javaClass!==settings)return original
        return (if(stripEnabled.invoke(receiver)==true)appearance.stripShortcut else appearance.simpleShortcut).key ?: original
    }
    fun batteryTheme(receiver:Any?,args:List<Any?>,original:Any?,appearance:AppearanceSettings):Any? {
        val target=args.firstOrNull() ?: return original
        return if(appearance.theme!=BrowserTheme.STOCK && original is Boolean && target.javaClass===settings && autoBattery.get(target)===receiver)false else original
    }
    fun longPress(original:Any?,appearance:AppearanceSettings):Any? {
        if(original?.javaClass!==tabCounter||!appearance.disablesTabLongPress(privacyMask.getBoolean(original)))return original
        return counterConstructor.newInstance(tabCount.getInt(original),tabDescription.get(original),false,tabClick.get(original),null)
    }
    private val heightCallers=setOf("mozilla.components.compose.browser.toolbar.BrowserEditToolbarKt\$\$ExternalSyntheticLambda0","mozilla.components.compose.browser.toolbar.ui.FullDisplayToolbarKt\$\$ExternalSyntheticLambda1")
    fun heightArgs(args:List<Any?>,appearance:AppearanceSettings):Array<Any?>? {
        if(appearance.heightExtraDp==0||args.size!=2)return null
        val value=args[1] as? Float ?: return null
        if(value!=48f&&value!=56f)return null
        // Only the two DEX-verified direct toolbar call sites may change an exact size.
        val caller=Thread.currentThread().stackTrace.firstOrNull { f -> (f.className.startsWith("mozilla.components.") || f.className.startsWith("org.mozilla.fenix.") || f.className.startsWith("androidx.compose.")) && f.className!="androidx.compose.foundation.layout.SizeKt" } ?: return null
        if(caller.className !in heightCallers || caller.methodName!="invoke")return null
        return arrayOf(args[0],appearance.toolbarHeight(value))
    }
    fun compensatedHeight(args:List<Any?>,original:Any?,appearance:AppearanceSettings):Any? {
        val ctx=args.singleOrNull() as? Context ?: return original
        return if(original is Int&&appearance.heightExtraDp>0)original+Math.round(appearance.heightExtraDp*ctx.resources.displayMetrics.density) else original
    }
    private val colorScheme=type("androidx.compose.material3.ColorScheme")
    // This order is verified from the exact DEX constructor's iput-wide sequence, not reflection enumeration order.
    private val colorNames="primary onPrimary primaryContainer onPrimaryContainer inversePrimary secondary onSecondary secondaryContainer onSecondaryContainer tertiary onTertiary tertiaryContainer onTertiaryContainer background onBackground surface onSurface surfaceVariant onSurfaceVariant surfaceTint inverseSurface inverseOnSurface error onError errorContainer onErrorContainer outline outlineVariant scrim surfaceBright surfaceDim surfaceContainer surfaceContainerHigh surfaceContainerHighest surfaceContainerLow surfaceContainerLowest primaryFixed primaryFixedDim onPrimaryFixed onPrimaryFixedVariant secondaryFixed secondaryFixedDim onSecondaryFixed onSecondaryFixedVariant tertiaryFixed tertiaryFixedDim onTertiaryFixed onTertiaryFixedVariant".split(' ')
    private val colorFields=colorNames.map {colorScheme.getDeclaredField(it).also{f->require(f.type==Long::class.javaPrimitiveType && Modifier.isFinal(f.modifiers))}}
    private val colorConstructor=colorScheme.getDeclaredConstructor(*Array(colorFields.size){Long::class.javaPrimitiveType!!})
    private val known=ArrayDeque<Pair<WeakReference<Any>,NativeToolbarButton>>()
    fun fontValue(receiver:Any?,args:List<Any?>,original:Any?,appearance:AppearanceSettings):Any? {
        if(appearance.fontPercent==0||original !is Float||args.size!=2)return original
        val target=args[0] ?: return original
        return if(target.javaClass===settings && font.get(target)===receiver)appearance.fontPercent/100f else original
    }
    fun menuSections(original:Any?,appearance:AppearanceSettings):Any? {
        if(appearance.menuOrder.isEmpty()&&appearance.hiddenMenu.isEmpty())return original
        val groups=original as? List<*> ?: return original
        if(groups.size>32||groups.any{it==null||it.javaClass!==section})return original
        return groups.mapNotNull { group ->
            group!!
            val items=sectionItems.get(group) as? List<*> ?: return original
            if(items.size>64||items.any{it==null})return original
            val id=sectionId.get(group) as String
            if(id !in setOf("browser_navigation","browser_group_1","browser_group_2","browser_group_3","browser_group_4","browser_group_5","browser_group_6"))return@mapNotNull group
            val next=appearanceOrder(items,appearance.menuOrder,appearance.hiddenMenu){item->NativeMenuItem.entries.firstOrNull{item?.javaClass?.name=="org.mozilla.fenix.components.menu.FenixMenuItem\$"+it.native}}
            if(next==items)group else if(next.isEmpty())null else configConstructor.newInstance(id,sectionMode.get(group),next,sticky.getBoolean(group))
        }
    }
    @Synchronized fun capture(action:Any?,value:Any?) {
        val key=(action as? Enum<*>)?.takeIf{it.javaClass.name=="org.mozilla.fenix.components.toolbar.BrowserToolbarMiddleware\$ToolbarAction"}?.name ?: return
        val id=NativeToolbarButton.entries.firstOrNull{it.native==key} ?: return
        if(value==null)return
        while(known.size>=256)known.removeFirst()
        known.addLast(WeakReference(value) to id)
    }
    @Synchronized fun reorder(original:Any?,appearance:AppearanceSettings):Any? {
        if(appearance.toolbarOrder.isEmpty()||original !is List<*>||original.size>32)return original
        val next=appearanceOrder(original,appearance.toolbarOrder){item->known.lastOrNull{it.first.get()===item}?.second}
        return if(next==original)original else ArrayList(next)
    }
    private fun accentRgb(appearance:AppearanceSettings,context:Context?,dark:Boolean):Int? = when(appearance.palette){
        NativePalette.STOCK->null
        NativePalette.CUSTOM->AppearanceColor.rgb(appearance.accent)
        NativePalette.MATERIAL_YOU->{if(Build.VERSION.SDK_INT<31||context==null)null else {val resource=if(dark)android.R.color.system_accent1_200 else android.R.color.system_accent1_700;context.getColor(resource) and 0xffffff}}
    }
    // Resolve only when requested. No class initialization or palette substitution for Stock.
    private val gradientAdapter = lazy { AcornAccentAdapter(::type) }
    private val gradients by gradientAdapter
    private fun stockSurface(factory:String):Int? {
        val native=type("mozilla.components.compose.base.theme.AcornColorsKt").getDeclaredMethod(factory).invoke(null)
        require(native?.javaClass===colorScheme)
        return AppearanceColor.unpack(colorFields[colorNames.indexOf("surface")].getLong(native))
    }
    private val lightSurface by lazy { stockSurface("acornLightColorScheme") }
    private val darkSurface by lazy { stockSurface("acornDarkColorScheme") }
    fun gradientArgs(args:List<Any?>,appearance:AppearanceSettings,context:Context?,active:Boolean):Array<Any?>? {
        if(args.size!=6)return null
        if((!active || appearance.palette==NativePalette.STOCK) && !gradientAdapter.isInitialized())return null
        val palette=args[1];val original=args[2]
        val theme=gradients.theme(palette,original) ?: return null
        val rgb=if(active)accentRgb(appearance,context,theme!=AccentTheme.LIGHT)else null
        val surface=if(rgb==null)null else when(theme){AccentTheme.LIGHT->lightSurface;AccentTheme.DARK->darkSurface;AccentTheme.OLED->0}
        val replacement=gradients.replace(palette,original,rgb,surface)
        if(replacement===original)return null
        // Third composable parameter (gradient) has three dirty bits at 7..9.
        // Clear them so the native composer re-evaluates the replacement identity.
        val dirty=args[5] as? Int ?: return null
        return args.toTypedArray().also{it[2]=replacement;it[5]=dirty and 0x380.inv()}
    }
    fun palette(original:Any?,appearance:AppearanceSettings,context:Context?,dark:Boolean):Any? {
        if(appearance.palette==NativePalette.STOCK||original?.javaClass!==colorScheme)return original
        val rgb=accentRgb(appearance,context,dark) ?: return original
        val values=colorFields.map{it.getLong(original)}.toMutableList()
        val surface=AppearanceColor.unpack(values[colorNames.indexOf("surface")])?:return original
        val inverse=AppearanceColor.unpack(values[colorNames.indexOf("inverseSurface")])?:return original
        val accent=AppearanceColor.accessibleAccent(rgb,surface)
        val container=AppearanceColor.blend(accent,surface,72)
        val fixed=AppearanceColor.blend(rgb,0xffffff,75)
        val fixedDim=AppearanceColor.blend(rgb,0xffffff,55)
        val replacements=mapOf("primary" to accent,"onPrimary" to AppearanceColor.foreground(accent),"primaryContainer" to container,"onPrimaryContainer" to AppearanceColor.foreground(container),"inversePrimary" to AppearanceColor.accessibleAccent(rgb,inverse),"primaryFixed" to fixed,"primaryFixedDim" to fixedDim,"onPrimaryFixed" to AppearanceColor.foreground(fixed),"onPrimaryFixedVariant" to AppearanceColor.foreground(fixedDim))
        for((name,c) in replacements)values[colorNames.indexOf(name)]=AppearanceColor.packed(c)
        return colorConstructor.newInstance(*values.toTypedArray())
    }
}
