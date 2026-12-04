package io.github.mikeyphw.iceravenx.foundation

/** UI projection only: stock values are explicitly illustrative, never runtime readback. */
enum class AppearanceEditorSection(val label:String) {
    TOOLBAR("Toolbar"), LAYOUT("Tabs & home"), COLORS("Theme & text"), GESTURES("Gestures"), MENU("Menu")
}
data class AppearancePreviewModel(val bottom:Boolean,val toolbarHeight:Int,val trayColumns:Int,val textScale:Float,
                                  val buttons:List<NativeToolbarButton>,val menu:List<NativeMenuItem>,
                                  val homeSummary:String,val summary:String)
object AppearancePresentation {
    fun preview(a:AppearanceSettings,landscape:Boolean):AppearancePreviewModel {
        val columns=when(a.tray){TrayLayout.STOCK,TrayLayout.LIST->1;TrayLayout.GRID->if(landscape)3 else 2;TrayLayout.COMPACT->if(landscape)4 else 3}
        val height=a.toolbarHeight(if(a.density==ToolbarDensity.EXPANDED)56f else 48f).toInt()
        return AppearancePreviewModel(a.placement==ToolbarPlacement.BOTTOM,height,columns,
            if(a.fontPercent==0)1f else a.fontPercent/100f,
            appearanceOrder(NativeToolbarButton.entries,a.toolbarOrder,key={it}),
            appearanceOrder(NativeMenuItem.entries,a.menuOrder,a.hiddenMenu){it},
            listOf("Shortcuts" to a.shortcuts,"Recent tabs" to a.recentTabs,"Bookmarks" to a.bookmarks).joinToString(" · "){(label,state)->"$label: ${state.name.lowercase()}"},
            "${a.placement.name.lowercase()} toolbar · ${a.density.name.lowercase()} density · ${a.tray.name.lowercase()} tabs · ${a.theme.name.lowercase()} theme · ${a.palette.name.lowercase()} palette")
    }
    fun changed(before:AppearanceSettings,after:AppearanceSettings):List<String> = buildList {
        if(before.placement!=after.placement || before.density!=after.density || before.heightExtraDp!=after.heightExtraDp || before.simpleShortcut!=after.simpleShortcut || before.expandedShortcut!=after.expandedShortcut || before.stripShortcut!=after.stripShortcut || before.toolbarOrder!=after.toolbarOrder) add("Toolbar")
        if(before.tray!=after.tray || before.shortcuts!=after.shortcuts || before.recentTabs!=after.recentTabs || before.bookmarks!=after.bookmarks) add("Tabs and home")
        if(before.theme!=after.theme || before.palette!=after.palette || before.accent!=after.accent || before.fontPercent!=after.fontPercent) add("Theme and text")
        if(before.dynamicToolbar!=after.dynamicToolbar || before.tabSwipe!=after.tabSwipe || before.refreshSwipe!=after.refreshSwipe || before.traySwipe!=after.traySwipe || before.tabLongPress!=after.tabLongPress || before.immersive!=after.immersive) add("Gestures")
        if(before.menuOrder!=after.menuOrder || before.hiddenMenu!=after.hiddenMenu) add("Menu")
    }
}

enum class GeckoEditorSection(val label:String) { PROFILES("Profiles"), RUNTIME("Runtime"), SESSION("Selected tab"), DEBUG("Debugging"), DIAGNOSTICS("Diagnostics") }
object GeckoPresentation {
    fun keys(scope:GeckoScope,query:String):List<GeckoKey> = GeckoKey.entries.filter {
        it.scope==scope && it!=GeckoKey.REMOTE_DEBUG && query.trim().let { q -> q.isEmpty() || it.label.contains(q,ignoreCase=true) || it.name.replace('_',' ').contains(q,ignoreCase=true) }
    }
    /** Never display stale observations as effective settings or claim preview is readback. */
    fun reading(c:Config,report:AdvancedReport?,key:GeckoKey,now:Long):GeckoReading? {
        if(report==null || report.revision!=c.revision || now<0 || now-report.received !in -5000L..30000L) return null
        return report.readings[key]
    }
    fun font(raw:String):Float?=raw.toFloatOrNull()?.takeIf{it.isFinite()&&it in .5f..3f}
}
