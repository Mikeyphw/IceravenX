package io.github.mikeyphw.iceravenx.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikeyphw.iceravenx.foundation.*

/** No clipboard read until the user pastes or enters a reviewed W03 envelope. No automatic bridge. */
@Composable internal fun MediaSettingsScreen(config:Config){
    val context=LocalContext.current
    var text by remember{mutableStateOf("")};var approved by remember{mutableStateOf(false)};var status by remember{mutableStateOf("")}
    var reviewed by remember{mutableStateOf<MediaHandoff?>(null)};var handlers by remember{mutableStateOf<List<ExternalRouteHandler>>(emptyList())};var selected by remember{mutableStateOf<ExternalRouteHandler?>(null)}
    LaunchedEffect(config.revision){if(!config.allows(Feature.MEDIA)){reviewed=null;handlers=emptyList();selected=null;approved=false;text=""}}
    Text("Media",style=MaterialTheme.typography.titleLarge)
    Text("Enable Native media dashboard to show foreground controls when a regular browser tab has an observable media session. Background playback, audio focus and protection remain browser-owned.")
    OutlinedTextField(value=text,onValueChange={v->if(v.length<=4110){text=v;reviewed=null;handlers=emptyList();selected=null;approved=false;status=""}},label={Text("Review W03 handoff (paste manually)")},modifier=Modifier.fillMaxWidth())
    Row{Checkbox(checked=approved,onCheckedChange={approved=it;reviewed=null;handlers=emptyList();selected=null});Text("I have reviewed this direct HTTPS media URL and recognize it as public and unprotected. No browser credentials are transferred.")}
    Button(onClick={val h=try{MediaHandoff.decode(text)}catch(_:Exception){null};if(h==null){status="Invalid, opaque or sensitive media source";return@Button};reviewed=h;handlers=try{MediaPlayers.discover(context,h)}catch(_:Exception){emptyList()};status=if(handlers.isEmpty())"No eligible installed player" else "Select a player (VLC/mpv prioritized)"},enabled=config.allows(Feature.MEDIA)&&approved&&text.isNotEmpty()){Text("Discover installed players")}
    for(handler in handlers){OutlinedButton(onClick={selected=handler},modifier=Modifier.fillMaxWidth()){Text("${handler.label} · ${handler.app.pkg}")}}
    if(status.isNotEmpty())Text(status)
    val h=reviewed;val player=selected
    if(h!=null&&player!=null)AlertDialog(onDismissRequest={selected=null},title={Text("Open in ${player.label}?")},text={Text("${h.url}\n\n${player.component.flattenToShortString()}\n\nThe external app may contact the media server; browser cookies and headers are not transferred.")},confirmButton={TextButton(onClick={selected=null;handlers=emptyList();reviewed=null;approved=false;text="";status=if(config.allows(Feature.MEDIA))MediaPlayers.launch(context,h,player).name else "REFUSED"}){Text("Open")}},dismissButton={TextButton(onClick={selected=null}){Text("Cancel")}})
}
