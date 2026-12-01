package io.github.mikeyphw.iceravenx.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*

/** Preview describes the exact requested preferences; it is not a browser screenshot. */
@Composable fun AppearanceSettingsScreen(settings: SettingsController, config: Config) {
    var expanded by remember { mutableStateOf(false) }
    val a=config.appearance
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Native appearance", style=MaterialTheme.typography.titleLarge)
            Text("Appearance is bound to the browser process at startup. Restart Iceraven after enabling this feature or changing settings. Stock restores browser ownership.")
            OutlinedButton(onClick={expanded=!expanded}) { Text(if(expanded) "Hide appearance settings" else "Customize appearance") }
            if(expanded) {
                fun update(next: AppearanceSettings) { settings.update { it.edit(appearance=next) } }
                AppearanceChoice("Toolbar position",a.placement,ToolbarPlacement.entries){update(a.copy(placement=it))}
                AppearanceChoice("Toolbar density",a.density,ToolbarDensity.entries){update(a.copy(density=it))}
                AppearanceChoice("Tab tray",a.tray,TrayLayout.entries){update(a.copy(tray=it))}
                AppearanceChoice("Theme",a.theme,BrowserTheme.entries){update(a.copy(theme=it))}
                AppearanceChoice("Homepage shortcuts",a.shortcuts,AppearanceToggle.entries){update(a.copy(shortcuts=it))}
                AppearanceChoice("Homepage recent tabs",a.recentTabs,AppearanceToggle.entries){update(a.copy(recentTabs=it))}
                AppearanceChoice("Homepage bookmarks",a.bookmarks,AppearanceToggle.entries){update(a.copy(bookmarks=it))}
                val disableOnly=listOf(AppearanceToggle.STOCK,AppearanceToggle.OFF)
                AppearanceChoice("Dynamic toolbar scrolling",a.dynamicToolbar,disableOnly){update(a.copy(dynamicToolbar=it))}
                AppearanceChoice("Toolbar tab swipe",a.tabSwipe,disableOnly){update(a.copy(tabSwipe=it))}
                AppearanceChoice("Pull to refresh",a.refreshSwipe,disableOnly){update(a.copy(refreshSwipe=it))}
                AppearanceChoice("Vertical tray swipe",a.traySwipe,disableOnly){update(a.copy(traySwipe=it))}
                AppearanceChoice("Simple toolbar shortcut",a.simpleShortcut,ToolbarShortcut.entries){update(a.copy(simpleShortcut=it))}
                AppearanceChoice("Expanded toolbar shortcut",a.expandedShortcut,listOf(ToolbarShortcut.STOCK,ToolbarShortcut.BOOKMARK,ToolbarShortcut.TRANSLATE,ToolbarShortcut.HOMEPAGE,ToolbarShortcut.BACK)){update(a.copy(expandedShortcut=it))}
                AppearanceChoice("Tab strip shortcut",a.stripShortcut,ToolbarShortcut.entries.filter{it!=ToolbarShortcut.NEW_TAB}){update(a.copy(stripShortcut=it))}
                AppearanceChoice("Accent palette",a.palette,NativePalette.entries){update(a.copy(palette=it))}
                var accent by remember(a.accent){mutableStateOf(a.accent)}
                OutlinedTextField(value=accent,onValueChange={accent=it.uppercase().take(7)},label={Text("Custom accent (#RRGGBB)")},singleLine=true)
                OutlinedButton(enabled=accent.matches(Regex("#[0-9A-F]{6}")),onClick={update(a.copy(accent=accent,palette=NativePalette.CUSTOM))}){Text("Save custom accent")}
                val color=AppearanceColor.rgb(a.accent)
                Surface(color=Color((0xff000000L or color.toLong()).toInt()),contentColor=Color((0xff000000L or AppearanceColor.foreground(color).toLong()).toInt())){Text("Accent preview",Modifier.padding(12.dp))}
                Text("Address bar height: +${a.heightExtraDp} dp (never below stock)")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(enabled=a.heightExtraDp>0,onClick={update(a.copy(heightExtraDp=a.heightExtraDp-4))}){Text("−4 dp")}
                    OutlinedButton(enabled=a.heightExtraDp<16,onClick={update(a.copy(heightExtraDp=a.heightExtraDp+4))}){Text("+4 dp")}
                }
                AppearanceChoice("Normal tab-counter long press",a.tabLongPress,disableOnly){update(a.copy(tabLongPress=it))}
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Switch(checked=a.immersive,onCheckedChange={update(a.copy(immersive=it))});Text("Immersive normal browsing (Android 11+, swipe to reveal bars)")}
                Text("Page text scale: ${if(a.fontPercent==0)"Stock" else "${a.fontPercent}%"}")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={update(a.copy(fontPercent=(if(a.fontPercent==0)100 else a.fontPercent-5).coerceAtLeast(75)))}){Text("−5%")}
                    OutlinedButton(onClick={update(a.copy(fontPercent=(if(a.fontPercent==0)100 else a.fontPercent+5).coerceAtMost(200)))}){Text("+5%")}
                    OutlinedButton(onClick={update(a.copy(fontPercent=0))}){Text("Stock")}
                }
                AppearanceOrderEditor("Menu priority within each stock section",NativeMenuItem.entries,a.menuOrder){update(a.copy(menuOrder=it))}
                Text("Optional menu items to hide (core controls stay available)")
                NativeMenuItem.entries.forEach{item->Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Checkbox(checked=item in a.hiddenMenu,onCheckedChange={hide->update(a.copy(hiddenMenu=if(hide)a.hiddenMenu+item else a.hiddenMenu-item))});Text(item.name.replace('_',' '))}}
                AppearanceOrderEditor("Toolbar button priority within native slots",NativeToolbarButton.entries,a.toolbarOrder){update(a.copy(toolbarOrder=it))}
                HorizontalDivider()
                Text("Requested: ${a.placement.name.lowercase()} · ${a.density.name.lowercase()} · ${a.tray.name.lowercase()} · ${a.theme.name.lowercase()}")
                Text("Gesture settings can disable stock gestures, but cannot bypass native accessibility or safety checks. W02 gestures use a separate on-page handle; native gestures remain browser-owned. Desktop-mode site rules are in General URL routing above.")
                OutlinedButton(onClick={update(AppearanceSettings())}){Text("Reset appearance overrides")}
            }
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
