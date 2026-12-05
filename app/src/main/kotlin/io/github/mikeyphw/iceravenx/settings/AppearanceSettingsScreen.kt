package io.github.mikeyphw.iceravenx.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*

/** Preview describes the exact requested preferences; it is not a browser screenshot. */
@Composable fun AppearanceSettingsScreen(settings: SettingsController, config: Config) {
    var base by remember { mutableStateOf(config.appearance) }
    var draft by remember { mutableStateOf(config.appearance) }
    var section by remember { mutableStateOf(AppearanceEditorSection.TOOLBAR) }
    var review by remember { mutableStateOf<Pair<Config,AppearanceSettings>?>(null) }
    var message by remember { mutableStateOf("") }
    var landscape by remember { mutableStateOf(false) }
    var accent by remember(draft.accent){mutableStateOf(draft.accent)}
    val dirty=draft!=base
    val conflict=config.appearance!=base
    LaunchedEffect(config.appearance) { if (!dirty) { base=config.appearance; draft=config.appearance } }
    val a=draft
    IcxHeading("Native appearance")
    IcxNotice("Restart required", "Overrides take effect at browser startup. Stock releases our override. The preview is illustrative, not a screenshot or a browser readback.")
    IcxToggleRow("Landscape preview", "Preview only; does not rotate Iceraven.", landscape, true) { landscape=it }
    AppearancePreview(a,landscape)
    if(conflict) IcxNotice("Settings changed", "Another editor changed appearance. Reload before applying; your draft has not been written.")
    if(message.isNotBlank()) Text(message)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick={base=config.appearance;draft=base;message="Loaded stored appearance."},modifier=Modifier.weight(1f)){Text("Reload stored")}
        Button(onClick={review=config to draft},enabled=dirty&&!conflict,modifier=Modifier.weight(1f)){Text("Review apply")}
    }
    IcxEditorTabs(AppearanceEditorSection.entries,section,{it.label}){section=it}
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            fun update(next: AppearanceSettings) { draft=next }
            when(section) {
                AppearanceEditorSection.TOOLBAR -> {
                AppearanceChoice("Toolbar position",a.placement,ToolbarPlacement.entries){update(a.copy(placement=it))}
                AppearanceChoice("Toolbar density",a.density,ToolbarDensity.entries){update(a.copy(density=it))}
                AppearanceChoice("Simple toolbar shortcut",a.simpleShortcut,ToolbarShortcut.entries){update(a.copy(simpleShortcut=it))}
                AppearanceChoice("Expanded toolbar shortcut",a.expandedShortcut,listOf(ToolbarShortcut.STOCK,ToolbarShortcut.BOOKMARK,ToolbarShortcut.TRANSLATE,ToolbarShortcut.HOMEPAGE,ToolbarShortcut.BACK)){update(a.copy(expandedShortcut=it))}
                AppearanceChoice("Tab strip shortcut",a.stripShortcut,ToolbarShortcut.entries.filter{it!=ToolbarShortcut.NEW_TAB}){update(a.copy(stripShortcut=it))}
                Text("Address bar height: +${a.heightExtraDp} dp (never below stock)")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(enabled=a.heightExtraDp>0,onClick={update(a.copy(heightExtraDp=a.heightExtraDp-4))}){Text("−4 dp")}
                    OutlinedButton(enabled=a.heightExtraDp<16,onClick={update(a.copy(heightExtraDp=a.heightExtraDp+4))}){Text("+4 dp")}
                }
                AppearanceOrderEditor("Toolbar button priority within native slots",NativeToolbarButton.entries,a.toolbarOrder){update(a.copy(toolbarOrder=it))}
                }
                AppearanceEditorSection.LAYOUT -> {
                AppearanceChoice("Tab tray",a.tray,TrayLayout.entries){update(a.copy(tray=it))}
                AppearanceChoice("Homepage shortcuts",a.shortcuts,AppearanceToggle.entries){update(a.copy(shortcuts=it))}
                AppearanceChoice("Homepage recent tabs",a.recentTabs,AppearanceToggle.entries){update(a.copy(recentTabs=it))}
                AppearanceChoice("Homepage bookmarks",a.bookmarks,AppearanceToggle.entries){update(a.copy(bookmarks=it))}
                }
                AppearanceEditorSection.COLORS -> {
                AppearanceChoice("Theme",a.theme,BrowserTheme.entries){update(a.copy(theme=it))}
                AppearanceChoice("Accent palette",a.palette,NativePalette.entries){update(a.copy(palette=it))}
                OutlinedTextField(value=accent,onValueChange={accent=it.uppercase().take(7)},label={Text("Custom accent (#RRGGBB)")},singleLine=true)
                OutlinedButton(enabled=accent.matches(Regex("#[0-9A-F]{6}")),onClick={update(a.copy(accent=accent,palette=NativePalette.CUSTOM))}){Text("Stage custom accent")}
                val color=AppearanceColor.rgb(a.accent)
                Surface(color=Color((0xff000000L or color.toLong()).toInt()),contentColor=Color((0xff000000L or AppearanceColor.foreground(color).toLong()).toInt())){Text("Accent preview",Modifier.padding(12.dp))}
                Text("Page text scale: ${if(a.fontPercent==0)"Stock" else "${a.fontPercent}%"}")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={update(a.copy(fontPercent=(if(a.fontPercent==0)100 else a.fontPercent-5).coerceAtLeast(75)))}){Text("−5%")}
                    OutlinedButton(onClick={update(a.copy(fontPercent=(if(a.fontPercent==0)100 else a.fontPercent+5).coerceAtMost(200)))}){Text("+5%")}
                    OutlinedButton(onClick={update(a.copy(fontPercent=0))}){Text("Stock")}
                }
                }
                AppearanceEditorSection.GESTURES -> {
                val disableOnly=listOf(AppearanceToggle.STOCK,AppearanceToggle.OFF)
                AppearanceChoice("Dynamic toolbar scrolling",a.dynamicToolbar,disableOnly){update(a.copy(dynamicToolbar=it))}
                AppearanceChoice("Toolbar tab swipe",a.tabSwipe,disableOnly){update(a.copy(tabSwipe=it))}
                AppearanceChoice("Pull to refresh",a.refreshSwipe,disableOnly){update(a.copy(refreshSwipe=it))}
                AppearanceChoice("Vertical tray swipe",a.traySwipe,disableOnly){update(a.copy(traySwipe=it))}
                AppearanceChoice("Normal tab-counter long press",a.tabLongPress,disableOnly){update(a.copy(tabLongPress=it))}
                IcxToggleRow("Immersive normal browsing", "Android 11+; swipe to reveal bars", a.immersive, true){update(a.copy(immersive=it))}
                    Text("Gestures can disable stock actions, not bypass accessibility or browser safety. Desktop-mode site rules remain in Downloads & routing.")
                }
                AppearanceEditorSection.MENU -> {
                AppearanceOrderEditor("Menu priority within each stock section",NativeMenuItem.entries,a.menuOrder){update(a.copy(menuOrder=it))}
                Text("Optional menu items to hide (core controls stay available)")
                NativeMenuItem.entries.forEach{item->Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Checkbox(checked=item in a.hiddenMenu,onCheckedChange={hide->update(a.copy(hiddenMenu=if(hide)a.hiddenMenu+item else a.hiddenMenu-item))});Text(item.name.replace('_',' '))}}
                }
            }
            OutlinedButton(onClick={draft=AppearanceSettings()}) { Text("Stage stock appearance") }
        }
    }
    review?.let { (expected,proposed) ->
        IcxEditorReview("Apply appearance?", "${AppearancePresentation.changed(expected.appearance,proposed).joinToString()} will change. Restart the browser to observe the result. Stock options release overrides.", {
            val ok=settings.update { current -> require(current==expected);current.edit(appearance=proposed) }
            if(ok){base=proposed;draft=proposed;message="Appearance stored. Restart Iceraven."}else message="Appearance changed or write failed. Reload and review again."
            review=null
        }, {review=null})
    }
}

@Composable private fun AppearancePreview(a:AppearanceSettings,landscape:Boolean) {
    val p=AppearancePresentation.preview(a,landscape)
    val colors=MaterialTheme.colorScheme
    val dark=when(a.theme){BrowserTheme.DARK,BrowserTheme.OLED->true;BrowserTheme.LIGHT->false;else->androidx.compose.foundation.isSystemInDarkTheme()}
    val background=if(a.theme==BrowserTheme.OLED)Color.Black else if(dark)Color(0xff202124) else Color(0xfff5f5f5)
    val foreground=if(dark)Color.White else Color(0xff202124)
    val accent=if(a.palette==NativePalette.CUSTOM)Color((0xff000000L or AppearanceColor.rgb(a.accent).toLong()).toInt())else colors.primary
    val onAccent=if(a.palette==NativePalette.CUSTOM)Color((0xff000000L or AppearanceColor.foreground(AppearanceColor.rgb(a.accent)).toLong()).toInt())else colors.onPrimary
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Requested appearance preview",style=MaterialTheme.typography.titleMedium)
            Text(p.summary)
            Surface(Modifier.fillMaxWidth(),color=background,contentColor=foreground,shape=RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(!p.bottom) PreviewToolbar(accent,onAccent,p)
                    Text("Example page",style=MaterialTheme.typography.titleMedium)
                    val previewRgb=if(a.palette==NativePalette.CUSTOM)AppearanceColor.rgb(a.accent)else if(a.palette==NativePalette.MATERIAL_YOU){(accent.red*255).toInt() shl 16 or ((accent.green*255).toInt() shl 8) or (accent.blue*255).toInt()}else null
                    if(previewRgb!=null){
                        val surfaceRgb=if(a.theme==BrowserTheme.OLED)0 else if(dark)0x202124 else 0xf5f5f5
                        val stops=AccentEngine.preview(previewRgb,surfaceRgb).map{Color((0xff000000L or it.toLong()).toInt())}
                        Box(Modifier.fillMaxWidth().height(4.dp).background(Brush.horizontalGradient(stops),RoundedCornerShape(2.dp)))
                        Text("Illustrative loading accent",style=MaterialTheme.typography.bodySmall)
                    }

                    Text("Read a sample paragraph at the requested text scale.",fontSize=(14f*p.textScale).sp)
                    Text("Homepage: ${p.homeSummary}")
                    if(p.trayColumns==1) repeat(2){ Surface(color=foreground.copy(alpha=.10f),shape=RoundedCornerShape(8.dp),modifier=Modifier.fillMaxWidth()){Text("Sample tab ${it+1}",Modifier.padding(8.dp))} }
                    else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) { repeat(p.trayColumns){ Surface(color=foreground.copy(alpha=.10f),shape=RoundedCornerShape(8.dp),modifier=Modifier.weight(1f)){Text("Tab ${it+1}",Modifier.padding(4.dp))} } }
                    if(p.bottom) PreviewToolbar(accent,onAccent,p)
                }
            }
            Text("Illustrative optional menu order: ${p.menu.joinToString { it.name.lowercase().replace('_',' ') }}")
            Text("Stock values are illustrative until observed in the browser.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable private fun PreviewToolbar(accent:Color,onAccent:Color,p:AppearancePreviewModel) {
    Surface(color=accent,contentColor=onAccent,shape=RoundedCornerShape(8.dp),modifier=Modifier.fillMaxWidth().heightIn(min=p.toolbarHeight.dp)) {
        Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("example.org",style=MaterialTheme.typography.bodyMedium)
            Text(p.buttons.joinToString(" · "){it.name.lowercase().replace('_',' ')},style=MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable private fun <T:Enum<T>> AppearanceChoice(label:String,value:T,choices:List<T>,onChange:(T)->Unit) {
    var open by remember { mutableStateOf(false) }
    Text(label, style=MaterialTheme.typography.labelLarge)
    Box { OutlinedButton(onClick={open=true}){Text(value.name.replace('_',' ').lowercase())}
        DropdownMenu(expanded=open,onDismissRequest={open=false}) { choices.forEach{choice->DropdownMenuItem(text={Text(choice.name.replace('_',' ').lowercase())},onClick={open=false;onChange(choice)})} }
    }
}

@Composable private fun <T:Enum<T>> AppearanceOrderEditor(label:String,choices:List<T>,order:List<T>,onChange:(List<T>)->Unit){
    var open by remember{mutableStateOf(false)}
    OutlinedButton(onClick={open=!open}){Text(label)}
    if(open){
        val rows=order+choices.filterNot{it in order}
        rows.forEachIndexed{i,item->Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
            Text(item.name.replace('_',' '),Modifier.weight(1f))
            OutlinedButton(enabled=i>0,onClick={onChange(rows.toMutableList().also{it.add(i-1,it.removeAt(i))})}){Text("Up")}
            OutlinedButton(enabled=i<rows.lastIndex,onClick={onChange(rows.toMutableList().also{it.add(i+1,it.removeAt(i))})}){Text("Down")}
        }}
        OutlinedButton(onClick={onChange(emptyList())}){Text("Restore stock order")}
    }
}
