package io.github.mikeyphw.iceravenx.foundation

/** Overrides of existing browser preferences only. No writes to Fenix preferences. */
enum class AppearanceToggle { STOCK, ON, OFF;
    fun resolve(original: Boolean): Boolean = when(this) { STOCK -> original; ON -> true; OFF -> false }
}
enum class ToolbarPlacement { STOCK, TOP, BOTTOM }
enum class ToolbarDensity { STOCK, SIMPLE, EXPANDED }
enum class TrayLayout { STOCK, GRID, LIST, COMPACT }
enum class BrowserTheme { STOCK, SYSTEM, LIGHT, DARK, OLED }
enum class NativePalette { STOCK, MATERIAL_YOU, CUSTOM }
enum class NativeMenuItem(val native: String) { BACK("Back"), FORWARD("Forward"), REFRESH("Refresh"), SHARE("Share"), BOOKMARK("Bookmark"), FIND("FindInPage"), HISTORY("History"), BOOKMARKS("Bookmarks"), DOWNLOADS("Downloads") }
enum class NativeToolbarButton(val native: String) { NEW_TAB("NewTab"), BACK("Back"), SHARE("Share"), BOOKMARK("Bookmark"), EDIT_BOOKMARK("EditBookmark"), HOME("Homepage"), TRANSLATE("Translate"), SUMMARIZE("Summarize"), TABS("TabCounter"), MENU("Menu") }
enum class ToolbarShortcut(val key: String?) { STOCK(null), NEW_TAB("new_tab"), SHARE("share"), BOOKMARK("bookmark"), TRANSLATE("translate"), HOMEPAGE("homepage"), BACK("back"), SUMMARIZE("summarize"), NONE("none") }

data class AppearanceSettings(
    val placement: ToolbarPlacement = ToolbarPlacement.STOCK,
    val density: ToolbarDensity = ToolbarDensity.STOCK,
    val tray: TrayLayout = TrayLayout.STOCK,
    val theme: BrowserTheme = BrowserTheme.STOCK,
    val shortcuts: AppearanceToggle = AppearanceToggle.STOCK,
    val recentTabs: AppearanceToggle = AppearanceToggle.STOCK,
    val bookmarks: AppearanceToggle = AppearanceToggle.STOCK,
    val dynamicToolbar: AppearanceToggle = AppearanceToggle.STOCK,
    val tabSwipe: AppearanceToggle = AppearanceToggle.STOCK,
    val refreshSwipe: AppearanceToggle = AppearanceToggle.STOCK,
    val traySwipe: AppearanceToggle = AppearanceToggle.STOCK,
    val simpleShortcut: ToolbarShortcut = ToolbarShortcut.STOCK,
    val expandedShortcut: ToolbarShortcut = ToolbarShortcut.STOCK,
    val stripShortcut: ToolbarShortcut = ToolbarShortcut.STOCK,
    val menuOrder: List<NativeMenuItem> = emptyList(),
    val hiddenMenu: Set<NativeMenuItem> = emptySet(),
    val toolbarOrder: List<NativeToolbarButton> = emptyList(),
    val palette: NativePalette = NativePalette.STOCK,
    val accent: String = "#6750A4",
    val fontPercent: Int = 0,
    val heightExtraDp: Int = 0,
    val tabLongPress: AppearanceToggle = AppearanceToggle.STOCK,
    val immersive: Boolean = false,
) {
    init {
        require(heightExtraDp in 0..16 && heightExtraDp%4==0 && tabLongPress!=AppearanceToggle.ON)
        require(menuOrder.distinct()==menuOrder && toolbarOrder.distinct()==toolbarOrder && accent.matches(Regex("#[0-9A-F]{6}")) && (fontPercent==0 || fontPercent in 75..200))
        require(listOf(dynamicToolbar,tabSwipe,refreshSwipe,traySwipe).none { it == AppearanceToggle.ON })
        require(expandedShortcut in setOf(ToolbarShortcut.STOCK, ToolbarShortcut.BOOKMARK, ToolbarShortcut.TRANSLATE, ToolbarShortcut.HOMEPAGE, ToolbarShortcut.BACK))
        require(stripShortcut != ToolbarShortcut.NEW_TAB)
    }
    fun toolbarHeight(original:Float):Float = if(original==48f||original==56f)original+heightExtraDp else original
    fun gridAspect(original:Float):Float=if(tray==TrayLayout.COMPACT)maxOf(original,1f)else original
    fun disablesTabLongPress(privateMask:Boolean)=tabLongPress==AppearanceToggle.OFF&&!privateMask
    /** Pure production decision used by the exact, independently resolved getters. */
    fun override(method: String, original: Any?): Any? = when(method) {
        "getShouldUseBottomToolbar" -> if (placement == ToolbarPlacement.STOCK) original else placement == ToolbarPlacement.BOTTOM
        "getShouldUseExpandedToolbar" -> if (density == ToolbarDensity.STOCK) original else density == ToolbarDensity.EXPANDED
        "getGridTabView" -> if (tray == TrayLayout.STOCK) original else tray in setOf(TrayLayout.GRID,TrayLayout.COMPACT)
        "getShouldFollowDeviceTheme" -> if (theme == BrowserTheme.STOCK) original else theme == BrowserTheme.SYSTEM
        "getShouldUseLightTheme" -> if (theme == BrowserTheme.STOCK) original else theme == BrowserTheme.LIGHT
        "getShouldUseDarkTheme" -> if (theme == BrowserTheme.STOCK) original else theme == BrowserTheme.DARK
        "getShouldUseOledTheme" -> if (theme == BrowserTheme.STOCK) original else theme == BrowserTheme.OLED
        "getShowTopSitesFeature" -> shortcuts.resolve(original as Boolean)
        "getShowRecentTabsFeature" -> recentTabs.resolve(original as Boolean)
        "getShowBookmarksHomeFeature" -> bookmarks.resolve(original as Boolean)
        // Respect the stock eligibility check: a user choice may disable, not bypass, accessibility or browser safety checks.
        "isDynamicToolbarEnabled" -> (original as Boolean) && dynamicToolbar != AppearanceToggle.OFF
        "isSwipeToolbarToSwitchTabsEnabled" -> (original as Boolean) && tabSwipe != AppearanceToggle.OFF
        "isPullToRefreshEnabledInBrowser" -> (original as Boolean) && refreshSwipe != AppearanceToggle.OFF
        "getToolbarSimpleShortcutKey" -> simpleShortcut.key ?: original
        "getToolbarExpandedShortcutKey" -> expandedShortcut.key ?: original
        "getToolbarTabStripShortcutKey" -> stripShortcut.key ?: original
        else -> original
    }
}

object AppearanceCodec {
    private inline fun <reified T:Enum<T>> decodeList(raw:String):List<T> = if(raw.isEmpty()) emptyList() else raw.split('+').map{enumValueOf<T>(it)}.also{require(it.distinct()==it)}
    fun encode(s: AppearanceSettings): String = listOf("1",s.placement.name,s.density.name,s.tray.name,s.theme.name,s.shortcuts.name,s.recentTabs.name,s.bookmarks.name,s.dynamicToolbar.name,s.tabSwipe.name,s.refreshSwipe.name,s.traySwipe.name,s.simpleShortcut.name,s.expandedShortcut.name,s.stripShortcut.name,s.menuOrder.joinToString("+"){it.name},s.hiddenMenu.sortedBy{it.name}.joinToString("+"){it.name},s.toolbarOrder.joinToString("+"){it.name},s.palette.name,s.accent,s.fontPercent.toString(),s.heightExtraDp.toString(),s.tabLongPress.name,if(s.immersive)"1" else "0").joinToString(",")
    fun decode(raw: String): AppearanceSettings {
        require(raw.length <= 1024)
        val p = raw.split(','); require(p.size == 24 && p[0] == "1")
        val s = AppearanceSettings(ToolbarPlacement.valueOf(p[1]), ToolbarDensity.valueOf(p[2]), TrayLayout.valueOf(p[3]), BrowserTheme.valueOf(p[4]),
            AppearanceToggle.valueOf(p[5]), AppearanceToggle.valueOf(p[6]), AppearanceToggle.valueOf(p[7]), AppearanceToggle.valueOf(p[8]), AppearanceToggle.valueOf(p[9]), AppearanceToggle.valueOf(p[10]), AppearanceToggle.valueOf(p[11]), ToolbarShortcut.valueOf(p[12]), ToolbarShortcut.valueOf(p[13]), ToolbarShortcut.valueOf(p[14]), decodeList<NativeMenuItem>(p[15]),decodeList<NativeMenuItem>(p[16]).toSet(),decodeList<NativeToolbarButton>(p[17]),NativePalette.valueOf(p[18]),p[19],p[20].toInt(),p[21].toInt(),AppearanceToggle.valueOf(p[22]),when(p[23]){"0"->false;"1"->true;else->error("invalid flag")})
        require(encode(s) == raw); return s
    }
}

/** Stable ordering of only known, explicitly selected items; unknown/security controls keep their relative slots. */
fun <T,K> appearanceOrder(items:List<T>, order:List<K>, hidden:Set<K> = emptySet(), key:(T)->K?):List<T> {
    val visible=items.filterNot{key(it) in hidden}
    if(order.isEmpty())return visible
    val movable=visible.filter{key(it) in order}.sortedBy{order.indexOf(key(it))}.iterator()
    return visible.map{if(key(it) in order)movable.next() else it}
}
/** sRGB color arithmetic independent of Android and Compose class loaders. */
object AppearanceColor {
    fun rgb(s:String):Int {require(s.matches(Regex("#[0-9A-F]{6}")));return s.substring(1).toInt(16)}
    fun luminance(c:Int):Double {
        fun lin(v:Int):Double {val x=v/255.0;return if(x<=0.04045)x/12.92 else Math.pow((x+0.055)/1.055,2.4)}
        return 0.2126*lin(c shr 16 and 255)+0.7152*lin(c shr 8 and 255)+0.0722*lin(c and 255)
    }
    fun contrast(a:Int,b:Int):Double {val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+.05)/(minOf(x,y)+.05)}
    fun foreground(rgb:Int):Int = if(contrast(rgb,0)>=contrast(rgb,0xffffff))0 else 0xffffff
    fun blend(a:Int,b:Int,percent:Int):Int {require(percent in 0..100);return listOf(16,8,0).sumOf{shift->(((a shr shift and 255)*(100-percent)+(b shr shift and 255)*percent)/100) shl shift}}
    fun accessibleAccent(rgb:Int,surface:Int):Int {val target=foreground(surface);return (0..100 step 5).map{blend(rgb,target,it)}.first{contrast(it,surface)>=4.5}}
    fun packed(rgb:Int):Long = ((0xff000000L or (rgb.toLong() and 0xffffffL)) shl 32)
    fun unpack(color:Long):Int? = if(color and 0xffffffffL == 0L && (color ushr 56)==255L)(color ushr 32).toInt() and 0xffffff else null
}
