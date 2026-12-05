package io.github.mikeyphw.iceravenx.foundation

import java.io.File
import java.nio.file.Files

/** Actual common JVM behavior, invoked both by hosted JUnit and direct kotlinc qualification. */
object FoundationCases {
    private class GeckoFixture(override val scope:GeckoScope=GeckoScope.RUNTIME):GeckoPort {
        override val identity=Any();var live=true;var fail=false;var failRestore=false;var writes=0
        val values=mutableMapOf<GeckoKey,GeckoValue>(GeckoKey.FONT_INFLATION to GeckoValue.Flag(false),GeckoKey.REMOTE_DEBUG to GeckoValue.Flag(false),GeckoKey.FONT_SCALE to GeckoValue.Font(true,1.2f),GeckoKey.VIEWPORT to GeckoValue.Choice("MOBILE"))
        override fun alive()=live
        override fun read(key:GeckoKey)=values[key]
        override fun write(key:GeckoKey,value:GeckoValue){writes++;values[key]=value;if(failRestore||fail){fail=false;error("fixture write failure")}}
    }
    private val enabled = Config(1, true, false, 0, setOf(Feature.LIFECYCLE, Feature.RELOAD))
    private val permitted = RouteContext(true, false, false, true)
    private fun legacy7(c:Config)=ConfigCodec.encode(c).split('|').take(9).joinToString("|").replaceFirst("8|","7|")
    private fun checkEq(expected: Any?, actual: Any?) { check(expected == actual) { "expected=$expected actual=$actual" } }
    private fun refusal(block: () -> Unit) { var refused = false; try { block() } catch (_: Exception) { refused = true }; check(refused) }
    private class MemoryStore : RecoveryStore {
        val entries = mutableMapOf<Feature, RecoveryState>()
        override fun read(feature: Feature) = entries[feature]
        override fun write(feature: Feature, state: RecoveryState) { entries[feature] = state }
    }
    private class Fixture(private val fail: Set<Feature> = emptySet(), private val unsupported: Set<Feature> = emptySet(), val store: MemoryStore = MemoryStore()) {
        val installed = mutableListOf<Feature>(); val removed = mutableListOf<Feature>()
        val registry = HookRegistry(HookInstaller { feature ->
            installed += feature
            if (feature in fail) error("injected install failure")
            if (feature in unsupported) null else HookHandle { removed += feature }
        }, store) { _, _ -> }
    }
    class ReflectionFixture { fun exact(value: String): String = value; fun exact(): Int = 1 }
    private val rule = RouteRule("sample", "example.org", true, "/watch", 10, RouteAction.EXTERNAL)
    private fun decision(url: String, rules: List<RouteRule> = listOf(rule), context: RouteContext = permitted) = Routing.decide(url, rules, context)
    private val appA=LinkApp("com.example.video","a".repeat(64))
    private val appB=LinkApp("com.example.alt","b".repeat(64))
    private val linksUrl="https://example.org/watch/1?token=a%2Bb#f"
    private val linkReq=LinkRequest(linksUrl,listOf(appA),appA,true,false,true,false,false,now=1000)
    private val always=LinkProfile(global=LinkMode.ALWAYS)
    private fun links(p: LinkProfile, request: LinkRequest=linkReq)=AppLinksPolicy.decide(p,request)
    private val publicUrl="https://example.org/files/movie.mp4"
    private val selector=UrlSelector("https","example.org",true,path="/files")
    private val request=NavigationRequest(publicUrl,null,true,false,true,false,false,false)
    private val downloadRequest=DownloadRequest(publicUrl,"video/mp4","movie.mp4",4,false,true,false)
    private val downloadRule=DownloadRule("managed",selector,DownloadDestination.MANAGED)
    private fun route(action:NavigationAction,argument:String="",confirm:Boolean=true,app:LinkApp?=null)=NavigationRule("route",selector,action,argument=argument,confirm=confirm,app=app)
    private fun nav(rule:NavigationRule,r:NavigationRequest=request)=NavigationPolicy.decide(B03Profile(routes=listOf(rule)),r)
    private fun dl(rule:DownloadRule=downloadRule,r:DownloadRequest=downloadRequest)=DownloadPolicy.decide(B03Profile(downloads=listOf(rule)),r)
    private class Response(url:String,private val status:Int,private val body:ByteArray,private val headers:Map<String,String>):java.net.HttpURLConnection(java.net.URI(url).toURL()){
        val sent=mutableMapOf<String,String>()
        override fun connect(){};override fun disconnect(){};override fun usingProxy()=false
        override fun getResponseCode()=status
        override fun getHeaderField(name:String?)=headers[name]
        override fun getInputStream():java.io.InputStream=java.io.ByteArrayInputStream(body)
        override fun setRequestProperty(key:String,value:String){sent[key]=value}
    }
    private fun transfer(max:Long=0,block:(TransferSpec,File)->Unit){val dir=Files.createTempDirectory("icx-b03").toFile();try{block(TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Downloads",maxBytes=max),File(dir,"part"))}finally{dir.deleteRecursively()}}
    private fun reason(expected:String,block:()->Unit){try{block();error("expected refusal") }catch(e:TransferRefused){checkEq(expected,e.reasonCode)}}
    private fun wt(id:String="one",created:Long=1,url:String=publicUrl,secret:Boolean=false,selected:Boolean=false,busy:Boolean=false,suspended:Boolean=false,last:Long=100,regular:Boolean=true,title:String=id)=WorkspaceTab(TabKey(id,created),secret,regular,url,title,last,selected,busy,suspended)
    private val workspaceGroup=WorkspaceGroup("work","Work",GroupColor.GREEN,"example.org",true,24)
    private fun book(vararg tabs:WorkspaceTab)=WorkspaceBook().upsert(workspaceGroup).reconcile(tabs.toList(),true)
    private fun ext(id:String="test",on:Boolean=false)=ExtensionInfo(ExtensionKey(id,"1",1),id,on,false,false,false,0,0)
    private fun mediaObs(generation:Long=1,flags:Long=399L,fullscreen:Boolean=true,pip:Boolean=false,playback:MediaPlayback=MediaPlayback.PLAYING)=MediaObservation(MediaIdentity("tab",10,generation),playback,flags,120.0,30.0,1.0,1920,1080,1,1,fullscreen,pip)
    // Public fields and constructor order model the exact APK reflection surface; no Android claims.
    class AccentFixturePosition(@JvmField val position:Float)
    class AccentFixtureColor(@JvmField val value:Long)
    class AccentFixturePair(@JvmField val first:Any,@JvmField val second:Any)
    class AccentFixtureStop(@JvmField val colorStop:AccentFixturePair)
    class AccentFixtureType(val angle:Float)
    class AccentFixtureGradient(@JvmField val type:AccentFixtureType,@JvmField val colorStops:List<AccentFixtureStop>)
    class AccentFixtureScheme(@JvmField val cfr:AccentFixtureGradient,@JvmField val accent:AccentFixtureGradient,
        @JvmField val accentSubtle:AccentFixtureGradient,@JvmField val tabOutline:AccentFixtureGradient,@JvmField val privacyMask:AccentFixtureGradient)
    class AccentFixturePalette
    object AccentFixtureColorsKt {
        @JvmField val lightColorPalette=AccentFixturePalette()
        @JvmField val darkColorPalette=AccentFixturePalette()
        @JvmField val oledColorPalette=AccentFixturePalette()
        @JvmField val privateColorPalette=AccentFixturePalette()
    }
    object AccentFixtureGradientsKt {
        private fun gradient(angle:Float,a:Long,b:Long,start:Float=0f,end:Float=1f)=AccentFixtureGradient(AccentFixtureType(angle),listOf(
            AccentFixtureStop(AccentFixturePair(AccentFixturePosition(start),AccentFixtureColor(a))),AccentFixtureStop(AccentFixturePair(AccentFixturePosition(end),AccentFixtureColor(b)))))
        private fun scheme(light:Boolean):AccentFixtureScheme {
            val violet=0xffb393ff00000000UL.toLong();val deep=0xff764edd00000000UL.toLong()
            return AccentFixtureScheme(gradient(135f,0xff00000000000000UL.toLong(),deep),
                gradient(96f,violet,if(light)0xffff8f5d00000000UL.toLong()else deep,0f,.71f),
                gradient(if(light)150f else 146f,0x00000000ff000000L,0x00000000ff000000L,.4f,1f),
                gradient(96f,violet,deep,0f,.71f),gradient(90f,0xffcdb7ff00000000UL.toLong(),0xffffffff00000000UL.toLong()))
        }
        @JvmField val lightAcornGradientScheme=scheme(true)
        @JvmField val darkAcornGradientScheme=scheme(false)
        @JvmField val oledAcornGradientScheme=darkAcornGradientScheme
        @JvmField val privateAcornGradientScheme=scheme(false)
    }
    private fun accentAdapter()=AcornAccentAdapter { name ->
        when(name.substringAfterLast('.')) {
            "AcornGradient"->AccentFixtureGradient::class.java;"AcornGradientScheme"->AccentFixtureScheme::class.java
            "AcornGradientSchemeKt"->AccentFixtureGradientsKt::class.java;"AcornColors"->AccentFixturePalette::class.java
            "AcornColorsKt"->AccentFixtureColorsKt::class.java;"AcornGradientType"->AccentFixtureType::class.java
            "ColorStop"->AccentFixtureStop::class.java;"Position"->AccentFixturePosition::class.java
            "Color"->AccentFixtureColor::class.java;"Pair"->AccentFixturePair::class.java
            else->error("unexpected target class")
        }
    }
    private fun shades(g:AccentFixtureGradient)=g.colorStops.map{(it.colorStop.second as AccentFixtureColor).value}
    private fun positions(g:AccentFixtureGradient)=g.colorStops.map{(it.colorStop.first as AccentFixturePosition).position}
    val cases: Map<String, () -> Unit> = linkedMapOf(
        "hf01_gradient_actual_srgb_transparent_encoding" to {
            val raw=listOf(AccentStop(.4f,0x00000000ff000000L),AccentStop(1f,0x00000000ff000000L))
            checkEq(raw,AccentEngine.stops(AccentRole.SUBTLE,raw,0x21ab87,0xffffff))
        },
        "hf01_gradient_chromatic_stops_and_contrast" to {
            for(surface in listOf(0,0xffffff,0x202124,0xf5f5f5))for(rgb in listOf(0,0xffffff,0xff0000,0x21ab87,0x1245fa)){
                val raw=listOf(AccentStop(0f,0xffb393ff00000000UL.toLong()),AccentStop(.71f,0xffff8f5d00000000UL.toLong()))
                val next=AccentEngine.stops(AccentRole.ACCENT,raw,rgb,surface)
                checkEq(raw.map{it.position},next.map{it.position});check(next!=raw)
                check(next.all{AppearanceColor.contrast(AppearanceColor.unpack(it.packed)!!,surface)>=4.5})
                checkEq(2,next.map{it.packed}.distinct().size)
            }
        },
        "hf01_gradient_opacity_neutral_and_refusal" to {
            val raw=listOf(AccentStop(0f,0x80b393ff00000000UL.toLong()),AccentStop(.71f,0xffffffff00000000UL.toLong()),AccentStop(1f,0x00000000ff000000L))
            val next=AccentEngine.stops(AccentRole.CFR,raw,0x11aa33,0xffffff)
            checkEq(128L,next[0].packed ushr 56);checkEq(raw[1],next[1]);checkEq(raw[2],next[2]);check(next[0]!=raw[0])
            refusal{AccentEngine.stops(AccentRole.ACCENT,raw.reversed(),0x11aa33,0xffffff)}
            refusal{AccentEngine.stops(AccentRole.ACCENT,listOf(raw[0].copy(packed=1L),raw[1]),0x11aa33,0xffffff)}
        },
        "hf01_reflection_reconstructs_all_visible_accent_roles" to {
            val a=accentAdapter();val p=AccentFixtureColorsKt.lightColorPalette;val stock=AccentFixtureGradientsKt.lightAcornGradientScheme
            val next=a.replace(p,stock,0x21ab87,0xffffff) as AccentFixtureScheme
            check(next!==stock);check(next.privacyMask===stock.privacyMask);check(next.accentSubtle===stock.accentSubtle)
            for((x,y) in listOf(stock.accent to next.accent,stock.cfr to next.cfr,stock.tabOutline to next.tabOutline)){
                check(x.type===y.type);checkEq(positions(x),positions(y));check(shades(x)!=shades(y));check(x!==y)
            }
            checkEq(listOf(0xffb393ff00000000UL.toLong(),0xffff8f5d00000000UL.toLong()),shades(stock.accent))
        },
        "hf01_private_unknown_and_mixed_palettes_unchanged" to {
            val a=accentAdapter();val c=AccentFixtureColorsKt;val g=AccentFixtureGradientsKt
            for((p,s) in listOf(c.privateColorPalette to g.privateAcornGradientScheme,c.privateColorPalette to g.darkAcornGradientScheme,c.lightColorPalette to g.privateAcornGradientScheme,c.lightColorPalette to g.darkAcornGradientScheme,AccentFixturePalette() to g.lightAcornGradientScheme)){
                checkEq(null,a.theme(p,s));check(a.replace(p,s,0x21ab87,0xffffff)===s)
            }
        },
        "hf01_oled_shared_stock_identity_and_restore" to {
            val a=accentAdapter();val c=AccentFixtureColorsKt;val g=AccentFixtureGradientsKt
            check(g.darkAcornGradientScheme===g.oledAcornGradientScheme)
            checkEq(AccentTheme.DARK,a.theme(c.darkColorPalette,g.darkAcornGradientScheme));checkEq(AccentTheme.OLED,a.theme(c.oledColorPalette,g.oledAcornGradientScheme))
            val oled=a.replace(c.oledColorPalette,g.oledAcornGradientScheme,0x21ab87,0)!!
            val dark=a.replace(c.darkColorPalette,g.darkAcornGradientScheme,0x21ab87,0x202124)!!
            check(oled!==dark);check(a.replace(c.oledColorPalette,oled,0x21ab87,0)===oled)
            check(a.replace(c.oledColorPalette,oled,null,null)===g.oledAcornGradientScheme)
            check(a.replace(c.darkColorPalette,dark,null,null)===g.darkAcornGradientScheme)
        },
        "hf01_recomposition_does_not_drift_or_recolor_stock" to {
            val a=accentAdapter();val p=AccentFixtureColorsKt.lightColorPalette;val stock=AccentFixtureGradientsKt.lightAcornGradientScheme
            var next=a.replace(p,stock,0x21ab87,0xffffff);val first=next
            repeat(100){next=a.replace(p,next,0x21ab87,0xffffff);check(next===first)}
            val changed=a.replace(p,next,0x1122dd,0xffffff);check(changed!==next)
            check(a.replace(p,changed,null,null)===stock);check(a.replace(p,stock,null,null)===stock)
        },
        "hf01_preview_shares_accent_tones" to {
            val stops=listOf(AccentStop(0f,0xffb393ff00000000UL.toLong()),AccentStop(.71f,0xff764edd00000000UL.toLong()))
            for(surface in listOf(0,0xffffff))checkEq(AccentEngine.preview(0x21ab87,surface),AccentEngine.stops(AccentRole.ACCENT,stops,0x21ab87,surface).map{AppearanceColor.unpack(it.packed)!!})
        },
        "ux07_stock_preview_is_illustrative" to {val a=AppearanceSettings();val p=AppearancePresentation.preview(a,false);checkEq(1,p.trayColumns);checkEq(48,p.toolbarHeight);checkEq(1f,p.textScale);check("stock" in p.summary);checkEq(emptyList<String>(),AppearancePresentation.changed(a,a))},
        "ux07_preview_placement_and_height" to {val a=AppearanceSettings(placement=ToolbarPlacement.BOTTOM,density=ToolbarDensity.EXPANDED,heightExtraDp=16);val p=AppearancePresentation.preview(a,false);check(p.bottom);checkEq(72,p.toolbarHeight);checkEq(listOf("Toolbar"),AppearancePresentation.changed(AppearanceSettings(),a))},
        "ux07_preview_tray_portrait_landscape" to {for((tray,counts) in listOf(TrayLayout.GRID to (2 to 3),TrayLayout.COMPACT to (3 to 4),TrayLayout.LIST to (1 to 1))){val a=AppearanceSettings(tray=tray);checkEq(counts.first,AppearancePresentation.preview(a,false).trayColumns);checkEq(counts.second,AppearancePresentation.preview(a,true).trayColumns)}},
        "ux07_preview_menu_and_priority" to {val a=AppearanceSettings(menuOrder=listOf(NativeMenuItem.REFRESH,NativeMenuItem.BACK),hiddenMenu=setOf(NativeMenuItem.SHARE),toolbarOrder=listOf(NativeToolbarButton.BACK,NativeToolbarButton.NEW_TAB));val p=AppearancePresentation.preview(a,false);check(NativeMenuItem.SHARE !in p.menu);check(p.menu.indexOf(NativeMenuItem.REFRESH)<p.menu.indexOf(NativeMenuItem.BACK));check(p.buttons.indexOf(NativeToolbarButton.BACK)<p.buttons.indexOf(NativeToolbarButton.NEW_TAB))},
        "ux07_preview_font_and_home" to {val a=AppearanceSettings(fontPercent=200,shortcuts=AppearanceToggle.OFF);val p=AppearancePresentation.preview(a,false);checkEq(2f,p.textScale);check("Shortcuts: off" in p.homeSummary);checkEq(listOf("Tabs and home","Theme and text"),AppearancePresentation.changed(AppearanceSettings(),a))},
        "ux07_review_change_coverage" to {val a=AppearanceSettings(placement=ToolbarPlacement.TOP,tray=TrayLayout.LIST,theme=BrowserTheme.DARK,immersive=true,hiddenMenu=setOf(NativeMenuItem.BACK));checkEq(listOf("Toolbar","Tabs and home","Theme and text","Gestures","Menu"),AppearancePresentation.changed(AppearanceSettings(),a));checkEq(5,AppearancePresentation.changed(a,AppearanceSettings()).size)},
        "ux07_gecko_scope_and_search" to {val r=GeckoPresentation.keys(GeckoScope.RUNTIME,"");val s=GeckoPresentation.keys(GeckoScope.SESSION,"");check(r.all{it.scope==GeckoScope.RUNTIME});check(s.all{it.scope==GeckoScope.SESSION});check(GeckoKey.REMOTE_DEBUG !in r);check(GeckoKey.SCROLL_FACTOR in r);checkEq(listOf(GeckoKey.VIEWPORT),GeckoPresentation.keys(GeckoScope.SESSION,"  VIEWPORT "));checkEq(emptyList<GeckoKey>(),GeckoPresentation.keys(GeckoScope.RUNTIME,"viewport"))},
        "ux07_font_input_bounds" to {for(value in listOf("", "NaN", "Infinity", "-1", "3.1", ".49"))checkEq(null,GeckoPresentation.font(value));checkEq(.5f,GeckoPresentation.font("0.5"));checkEq(3f,GeckoPresentation.font("3"))},
        "ux07_gecko_readback_identity" to {val key=GeckoKey.FONT_INFLATION;val c=Config();val reading=GeckoReading(GeckoValue.Flag(false),GeckoValue.Flag(true),GeckoValue.Flag(true),GeckoState.APPLIED);val r=AdvancedReport(c.revision,100000,mapOf(key to reading),null,emptyMap());checkEq(reading,GeckoPresentation.reading(c,r,key,100000));checkEq(null,GeckoPresentation.reading(c,r.copy(revision=c.revision+1),key,100000));checkEq(null,GeckoPresentation.reading(c,r,key,130001));checkEq(null,GeckoPresentation.reading(c,r,key,94999));checkEq(reading,GeckoPresentation.reading(c,r,key,130000));checkEq(null,GeckoPresentation.reading(c,r,GeckoKey.VIEWPORT,100000))},
        "m06_config_roundtrip" to {val c=enabled.edit(features=setOf(Feature.MEDIA));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));checkEq(null,ConfigCodec.safeDecode(legacy7(c).replaceFirst("7|","6|")));checkEq(enabled,ConfigCodec.decode(legacy7(enabled).replaceFirst("7|","6|")))},
        "m06_config_legacy_refuses_media" to {checkEq(null,ConfigCodec.safeDecode("0|1|MEDIA"));checkEq(null,ConfigCodec.safeDecode("1|1|1|0|0|MEDIA"));check(!Config().allows(Feature.MEDIA))},
        "m06_media_registry_lifecycle" to {val f=Fixture();val c=enabled.edit(features=setOf(Feature.MEDIA));f.registry.reconcile(c);check(f.registry.active(Feature.MEDIA));f.registry.reconcile(c.edit(safeMode=true));check(!f.registry.active(Feature.MEDIA));check(Feature.MEDIA in f.removed)},
        "m06_native_play_request" to {val o=mediaObs();checkEq(MediaResult.REQUESTED,MediaGate.request(o,o,MediaAction.PLAY));checkEq(MediaResult.REQUESTED,MediaGate.request(o,o.copy(position=31.0),MediaAction.PAUSE))},
        "m06_native_stale_identity" to {val o=mediaObs();for(now in listOf(null,mediaObs(2),o.copy(identity=o.identity.copy(tabId="other")),o.copy(identity=o.identity.copy(createdAt=11))))checkEq(MediaResult.STALE,MediaGate.request(o,now,MediaAction.PLAY))},
        "m06_native_unsupported" to {val o=mediaObs();checkEq(MediaResult.UNSUPPORTED,MediaGate.request(o,o.copy(features=0),MediaAction.PLAY));checkEq(MediaResult.UNSUPPORTED,MediaGate.request(o.copy(features=0),o,MediaAction.PLAY));checkEq(MediaResult.UNSUPPORTED,MediaGate.request(o,o,MediaAction.PLAY,1.0))},
        "m06_seek_bounds" to {val o=mediaObs();for(n in listOf(null,-1.0,Double.NaN,Double.POSITIVE_INFINITY,121.0))checkEq(MediaResult.UNSUPPORTED,MediaGate.request(o,o,MediaAction.SEEK,n));for(n in listOf(0.0,42.0,120.0))checkEq(MediaResult.REQUESTED,MediaGate.request(o,o,MediaAction.SEEK,n));checkEq(MediaResult.UNSUPPORTED,MediaGate.request(o,o.copy(duration=10.0),MediaAction.SEEK,42.0))},
        "m06_pip_exact_gates" to {val o=mediaObs();check(MediaGate.pip(o,o,true));for(now in listOf(null,mediaObs(2),o.copy(fullscreen=false),o.copy(pip=true),o.copy(playback=MediaPlayback.PAUSED),o.copy(videoTracks=0),o.copy(videoTracks=null)))check(!MediaGate.pip(o,now,true));check(!MediaGate.pip(o,o,false))},
        "m06_audio_observation" to {val o=mediaObs();check(!o.audioOnly());check(o.copy(videoTracks=0).audioOnly());check(!o.copy(videoTracks=0,audioTracks=null).audioOnly());check(!o.copy(videoTracks=0,audioTracks=0).audioOnly())},
        "m06_media_invalid_metadata" to {val o=mediaObs();refusal{o.copy(duration=Double.NaN)};refusal{o.copy(width=Long.MAX_VALUE)};refusal{o.copy(videoTracks=-1)};refusal{o.copy(rate=-1.0)}},
        "m06_orientation_ownership" to {val o=mediaObs();val l=MediaOrientationLease(o.identity,-1,6);check(l.belongs(o));check(!l.belongs(o.copy(fullscreen=false)));check(!l.belongs(o.copy(pip=true)));check(!l.belongs(mediaObs(2)));checkEq(-1,l.restore(6));checkEq(null,l.restore(1))},
        "m06_w03_wire_roundtrip" to {val h=MediaHandoff("https://example.org/movie.mp4");checkEq("video/mp4",h.mime);checkEq(h,MediaHandoff.decode(h.encode()));checkEq("audio/mpeg",MediaHandoff("https://example.org/track.MP3").mime)},
        "m06_w03_refuse_protected_candidates" to {for(u in listOf("blob:https://example.org/v","data:video/mp4,abc","https://example.org/live.m3u8","https://example.org/live.mpd","https://example.org/a.mp4?token=x","https://example.org/a.mp4#t=1","https://user@example.org/a.mp4","http://example.org/a.mp4","https://127.0.0.1/a.mp4","https://x.local/a.mp4","https://example.org/%2e/a.mp4","https://example.org/a.mp4/"))refusal{MediaHandoff(u)}},
        "m06_w03_strict_wire" to {for(s in listOf("ICX-W03/2\nhttps://example.org/a.mp4","ICX-W03/1\nhttps://example.org/a.mp4\n","ICX-W03/1\n https://example.org/a.mp4","ICX-W01/1 route\nhttps://example.org/a.mp4","x".repeat(4200)))refusal{MediaHandoff.decode(s)}},

        "ux06_query_and_rule_filters" to { val a=RoutingPresentation.RuleRow("a","Always","Example.org","Priority 1",true);val b=RoutingPresentation.RuleRow("b","Never","else.org","Expired",false,true);checkEq(listOf(a),RoutingPresentation.filter(listOf(a,b),"example PRIORITY",RoutingPresentation.RuleFilter.ALL));checkEq(listOf(b),RoutingPresentation.filter(listOf(a,b),"",RoutingPresentation.RuleFilter.EXPIRED));checkEq(listOf(a),RoutingPresentation.filter(listOf(a,b),"",RoutingPresentation.RuleFilter.CONFLICTS));checkEq(emptyList<RoutingPresentation.RuleRow>(),RoutingPresentation.filter(listOf(a,b),"missing",RoutingPresentation.RuleFilter.ALL)) },
        "ux06_link_conflict_and_expiry" to {val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ALWAYS,domain="example.org"),LinkRule("b",LinkMode.NEVER,domain="example.org"),LinkRule("c",LinkMode.ASK,domain="example.org",expiresAt=5)));val rows=RoutingPresentation.linkRows(p,10);checkEq(setOf("a","b"),rows.filter{it.conflict}.map{it.id}.toSet());checkEq(listOf("c"),rows.filter{it.expired}.map{it.id});checkEq(3,rows.size)},
        "ux06_selector_summary" to {checkEq("https://*.example.org/files",RoutingPresentation.selector(selector));check(RoutingPresentation.selector(UrlSelector("custom")).contains("any target"))},
        "ux06_route_and_download_review" to {val r=route(NavigationAction.DESKTOP);val p=B03Profile(routes=listOf(r),downloads=listOf(downloadRule));checkEq(r.id,RoutingPresentation.routeRows(p).single().id);checkEq(downloadRule.id,RoutingPresentation.downloadRows(p).single().id);check(RoutingPresentation.routeRows(p).single().detail.contains("Review required"));checkEq(p,B03Profile(routes=listOf(r),downloads=listOf(downloadRule)))},
        "ux06_queue_filters_and_progress" to {val s=TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Downloads");val r=TransferRecord(s,TransferPhase.RUNNING,25,100);val paused=r.copy(phase=TransferPhase.PAUSED);checkEq(0.25f,RoutingPresentation.progress(r));checkEq(null,RoutingPresentation.progress(r.copy(total=null)));checkEq(listOf(r),RoutingPresentation.queue(listOf(r,paused),"MOVIE",RoutingPresentation.QueueFilter.ACTIVE));checkEq(listOf(paused),RoutingPresentation.queue(listOf(r,paused),"Downloads",RoutingPresentation.QueueFilter.WAITING))},
        "ux06_queue_actions_are_phase_bound" to {val s=TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Downloads");val r=TransferRecord(s);checkEq(listOf(RoutingPresentation.QueueAction.PAUSE,RoutingPresentation.QueueAction.CANCEL),RoutingPresentation.actions(r));checkEq(listOf(RoutingPresentation.QueueAction.DELETE),RoutingPresentation.actions(r.copy(phase=TransferPhase.COMPLETE)));checkEq(listOf(RoutingPresentation.QueueAction.FORGET),RoutingPresentation.actions(r.copy(phase=TransferPhase.CANCELLED)));checkEq(listOf(RoutingPresentation.QueueAction.CANCEL),RoutingPresentation.actions(r.copy(phase=TransferPhase.FAILED,attempts=100)));check(RoutingPresentation.QueueAction.DELETE.review&&RoutingPresentation.QueueAction.RESTART.review&&RoutingPresentation.QueueAction.CANCEL.review)},
        "ux06_queue_review_identity" to {val s=TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Downloads");val r=TransferRecord(s,TransferPhase.RUNNING,5,100,attempts=1);check(RoutingPresentation.sameTransfer(r,r.copy(received=10)));for(n in listOf(null,r.copy(phase=TransferPhase.PAUSED),r.copy(attempts=2),r.copy(spec=s.copy(id="b".repeat(64))),r.copy(commitHash="c".repeat(64))))check(!RoutingPresentation.sameTransfer(r,n))},
        "ux06_batch_preserves_reviewed_identity" to {val b=RoutingPresentation.batch("  $publicUrl\n\nhttps://example.org/a.zip  ","Downloads","500",true,"5");checkEq(2,b.urls.size);val a=b.specs(1000);checkEq(a.map{it.id},b.specs(2000).map{it.id});check(a.all{it.wifiOnly&&it.maxBytes==500L&&it.earliest==301000L});checkEq(2,a.map{it.id}.distinct().size)},
        "ux06_batch_invalid_input" to {for(s in listOf("", "$publicUrl\n$publicUrl","$publicUrl?secret=1","http://example.org/a.zip","https://user@example.org/a.zip","https://example.org/a.zip#f","x".repeat(32001)))refusal{RoutingPresentation.batch(s,"Downloads","0",false,"0")};refusal{RoutingPresentation.batch(publicUrl,"../bad","0",false,"0")};refusal{RoutingPresentation.batch(publicUrl,"Downloads","-1",false,"0")}},
        "ux06_no_implicit_destination" to {checkEq(null,RoutingPresentation.selectedIndex(-1,3));checkEq(null,RoutingPresentation.selectedIndex(0,0));checkEq(null,RoutingPresentation.selectedIndex(3,3));checkEq(0,RoutingPresentation.selectedIndex(0,3));checkEq(2,RoutingPresentation.selectedIndex(2,3))},
        "ux06_review_exact_config" to {check(RoutingPresentation.reviewCurrent(enabled,enabled,true));check(!RoutingPresentation.reviewCurrent(enabled,enabled,false));check(!RoutingPresentation.reviewCurrent(enabled,enabled.edit(safeMode=true),true));check(!RoutingPresentation.reviewCurrent(enabled,null,true))},
        "ux05_timeline_observed" to { val o=mediaObs();val t=MediaPresentation.timeline(o);checkEq(250,t.progress);check(t.seekable);checkEq(30.0,t.position);checkEq(120.0,t.duration) },
        "ux05_timeline_unknown_and_bounds" to { val o=mediaObs();checkEq(null,MediaPresentation.timeline(o.copy(duration=null)).progress);checkEq(null,MediaPresentation.timeline(o.copy(position=null)).progress);checkEq(null,MediaPresentation.timeline(o.copy(duration=0.0)).progress);checkEq(1000,MediaPresentation.timeline(o.copy(position=121.0)).progress);check(!MediaPresentation.timeline(o.copy(features=0)).seekable) },
        "ux05_seek_selection" to { val o=mediaObs();checkEq(0.0,MediaPresentation.seek(o,o,0));checkEq(60.0,MediaPresentation.seek(o,o,500));checkEq(120.0,MediaPresentation.seek(o,o,1000));checkEq(null,MediaPresentation.seek(o,o,-1));checkEq(null,MediaPresentation.seek(o,o,1001)) },
        "ux05_seek_refuses_stale_or_changed" to { val o=mediaObs();for(n in listOf(null,mediaObs(2),o.copy(duration=121.0),o.copy(features=0),o.copy(position=null)))checkEq(null,MediaPresentation.seek(o,n,500)) },
        "ux05_seek_finite_extreme" to { val o=mediaObs().copy(duration=Double.MAX_VALUE,position=Double.MAX_VALUE/2);checkEq(500,MediaPresentation.timeline(o).progress);checkEq(Double.MAX_VALUE/2,MediaPresentation.seek(o,o,500)) },
        "ux05_transport_capabilities" to { val o=mediaObs();val t=MediaPresentation.transport(o);checkEq(listOf(MediaAction.PREVIOUS,MediaAction.PAUSE,MediaAction.NEXT,MediaAction.PLAY,MediaAction.STOP),t);checkEq(listOf(MediaAction.PREVIOUS,MediaAction.PLAY,MediaAction.NEXT,MediaAction.PAUSE,MediaAction.STOP),MediaPresentation.transport(o.copy(playback=MediaPlayback.PAUSED)));checkEq(listOf(MediaAction.PLAY),MediaPresentation.transport(o.copy(features=1)));checkEq(emptyList<MediaAction>(),MediaPresentation.transport(o.copy(features=0))) },
        "ux05_responsive_control_columns" to { checkEq(1,MediaPresentation.columns(320,1f));checkEq(2,MediaPresentation.columns(360,1f));checkEq(1,MediaPresentation.columns(800,2f));checkEq(1,MediaPresentation.columns(800,Float.NaN)) },
        "ux05_clock_labels" to { checkEq("Unknown",MediaPresentation.clock(null));checkEq("Unknown",MediaPresentation.clock(Double.MAX_VALUE));checkEq("Unknown",MediaPresentation.clock(Double.NaN));checkEq("0:00",MediaPresentation.clock(0.0));checkEq("1:05",MediaPresentation.clock(65.9));checkEq("1:01:01",MediaPresentation.clock(3661.0)) },
        "ux05_menu_handoff_expiry" to { check(MediaPresentation.pendingMenuValid(1000,3000,true,true));check(!MediaPresentation.pendingMenuValid(1000,3001,true,true));check(!MediaPresentation.pendingMenuValid(1000,999,true,true));check(!MediaPresentation.pendingMenuValid(1000,1001,false,true));check(!MediaPresentation.pendingMenuValid(1000,1001,true,false)) },
        "ux05_media_navigation_only" to { checkEq(SettingsSection.MEDIA,MediaPresentationRoute.initial(MediaPresentationRoute.ACTION));checkEq(SettingsSection.OVERVIEW,MediaPresentationRoute.initial(null));checkEq(SettingsSection.OVERVIEW,MediaPresentationRoute.initial("https://example.org/movie.mp4"));checkEq(SettingsSection.OVERVIEW,CompanionPresentation.route(SettingsSection.MEDIA.id,false)) },

        "default_disabled" to { check(!Config().allows(Feature.LIFECYCLE)); check(Config().safeMode) },
        "config_roundtrip" to { checkEq(enabled, ConfigCodec.decode(ConfigCodec.encode(enabled))) },
        "config_empty_features" to { checkEq(Config(), ConfigCodec.decode(ConfigCodec.encode(Config()))) },
        "config_legacy_migration" to { val c = ConfigCodec.decode("0|1|RELOAD"); check(c.enabled && c.safeMode); checkEq(setOf(Feature.RELOAD),c.features) },
        "config_unknown_version" to { checkEq(null, ConfigCodec.safeDecode("2|0|1|0|0|RELOAD")) },
        "config_unknown_feature" to { checkEq(null, ConfigCodec.safeDecode("1|1|1|0|0|TASKER")) },
        "config_duplicate_feature" to { checkEq(null, ConfigCodec.safeDecode("1|1|1|0|0|RELOAD,RELOAD")) },
        "config_bad_flag" to { checkEq(null, ConfigCodec.safeDecode("1|1|2|0|0|RELOAD")) },
        "config_bad_revision" to { checkEq(null, ConfigCodec.safeDecode("1|-1|1|0|0|RELOAD")) },
        "config_oversize" to { checkEq(null, ConfigCodec.safeDecode("a".repeat(257))) },
        "config_reset_epoch" to { val c = enabled.edit(resetRecovery=true); checkEq(2L,c.revision); checkEq(1L,c.recoveryEpoch) },
        "target_correct" to { check(TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE,true,false)) },
        "target_wrong_package" to { check(!TargetProfile.allowsProcess("other",TargetProfile.PACKAGE,true,false)) },
        "target_secondary_process" to { check(!TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE+":tab",true,false)) },
        "target_system_server" to { check(!TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE,true,true)) },
        "target_not_first" to { check(!TargetProfile.allowsProcess(TargetProfile.PACKAGE,TargetProfile.PACKAGE,false,false)) },
        "target_digest_and_splits" to { check(TargetProfile.allowsArtifact(TargetProfile.SHA256,false));check(!TargetProfile.allowsArtifact(TargetProfile.SHA256,true));check(!TargetProfile.allowsArtifact("0".repeat(64),false)) },
        "reflection_exact_overload" to {
            val clazz=ReflectionFixture::class.java;val m=clazz.getDeclaredMethod("exact",String::class.java)
            val spec=MethodSpec(clazz.name,"exact",listOf("java.lang.String"),"java.lang.String",m.dexSignature(),m.modifiers)
            checkEq(m,spec.named(clazz.classLoader));check(!spec.accepts(clazz.getDeclaredMethod("exact")))
        },
        "reflection_reject_wrong_signature" to {
            val clazz=ReflectionFixture::class.java;val m=clazz.getDeclaredMethod("exact")
            val spec=MethodSpec(clazz.name,"exact",emptyList(),"int",m.dexSignature()+"X",m.modifiers);checkEq(null,spec.named(clazz.classLoader))
        },
        "routing_preserve_query" to { val u="https://EXAMPLE.org/watch?sig=a%2Bb&x=1#f";checkEq(u,WebTarget.parse(u)?.original);checkEq(RouteAction.EXTERNAL,decision(u).action) },
        "routing_private" to { checkEq("SECURITY_RESTRICTION",decision("https://example.org/watch",context=permitted.copy(privateContext=true)).reason) },
        "routing_emergency" to { checkEq(RouteAction.BROWSER,decision("https://example.org/watch",context=permitted.copy(emergency=true)).action) },
        "routing_denied" to { checkEq(RouteAction.BROWSER,decision("https://example.org/watch",context=permitted.copy(externalAllowed=false)).action) },
        "routing_gesture_required" to { checkEq(RouteAction.ASK,decision("https://example.org/watch",context=permitted.copy(trustedUserGesture=false)).action) },
        "routing_userinfo_rejected" to { checkEq(null,WebTarget.parse("https://example.org@evil.org/watch")) },
        "routing_non_web_rejected" to { checkEq(null,WebTarget.parse("intent://example.org/#Intent;end")) },
        "routing_encoded_control_rejected" to { checkEq(null,WebTarget.parse("https://example.org/%0a")) },
        "routing_subdomain_match" to { checkEq(RouteAction.EXTERNAL,decision("https://sub.example.org/watch/1").action) },
        "routing_domain_boundary" to { checkEq(RouteAction.BROWSER,decision("https://notexample.org/watch").action) },
        "routing_path_boundary" to { checkEq(RouteAction.BROWSER,decision("https://example.org/watchlist").action) },
        "routing_priority" to { val other=rule.copy(id="block",priority=11,action=RouteAction.BROWSER);checkEq("block",decision("https://example.org/watch",listOf(rule,other)).ruleId) },
        "routing_stable_tie" to { val other=rule.copy(id="a",action=RouteAction.ASK);checkEq("a",decision("https://example.org/watch",listOf(rule,other)).ruleId);checkEq("a",decision("https://example.org/watch",listOf(other,rule)).ruleId) },
        "routing_duplicate_id" to { checkEq("INVALID_RULE_SET",decision("https://example.org/watch",listOf(rule,rule)).reason) },
        "routing_invalid_rule" to { refusal { RouteRule("bad","example.org@evil.org") } },
        "recovery_incomplete_threshold" to { val a=RecoveryState(0).begin(0);val b=a.begin(0);val c=b.begin(0);check(a.pending&&b.pending&&c.quarantined&&!c.pending) },
        "recovery_reset_epoch" to { checkEq(RecoveryState(4,0,true),RecoveryState(3,2,false).begin(4)) },
        "recovery_epoch_rollback" to { refusal { RecoveryState(3).begin(2) } },
        "recovery_corrupt" to { refusal { RecoveryState.decode("1|0|99|1") } },
        "recovery_disk_roundtrip" to {
            val root=Files.createTempDirectory("icx-test-").toFile();try { val dir=File(root,"recovery");val store=FileRecoveryStore(dir);val s=RecoveryState(0,1,true);store.write(Feature.RELOAD,s);checkEq(s,FileRecoveryStore(dir).read(Feature.RELOAD));checkEq(null,store.read(Feature.LIFECYCLE)) } finally { root.deleteRecursively() }
        },
        "registry_independent_activation" to { val f=Fixture();f.registry.reconcile(enabled.copy(features=setOf(Feature.RELOAD)));check(!f.registry.active(Feature.LIFECYCLE));check(f.registry.active(Feature.RELOAD));checkEq(listOf(Feature.RELOAD),f.installed) },
        "registry_failure_isolation" to { val f=Fixture(fail=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);checkEq(HookStatus.FAILED,f.registry.snapshot()[Feature.LIFECYCLE]);check(f.registry.active(Feature.RELOAD)) },
        "registry_unsupported_isolation" to { val f=Fixture(unsupported=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);checkEq(HookStatus.UNSUPPORTED,f.registry.snapshot()[Feature.LIFECYCLE]);check(f.registry.active(Feature.RELOAD)) },
        "registry_disable_and_reenable" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(enabled=false));checkEq(2,f.removed.size);check(!f.registry.active(Feature.RELOAD));f.registry.reconcile(enabled.edit(enabled=false).edit(enabled=true));check(f.registry.active(Feature.RELOAD));checkEq(4,f.installed.size) },
        "registry_safe_mode" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(safeMode=true));check(!f.registry.active(Feature.RELOAD));checkEq(2,f.removed.size) },
        "registry_corrupt_config_fail_closed" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(null);check(!f.registry.active(Feature.RELOAD));checkEq(2,f.removed.size);f.registry.reconcile(enabled);check(f.registry.active(Feature.RELOAD)) },
        "registry_stale_revision" to { val f=Fixture();f.registry.reconcile(enabled.edit());f.registry.reconcile(enabled);check(!f.registry.active(Feature.RELOAD)) },
        "registry_equal_revision_tamper" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled.copy(features=emptySet()));check(!f.registry.active(Feature.RELOAD)) },
        "registry_no_duplicate_install" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.reconcile(enabled);checkEq(2,f.installed.size) },
        "registry_crash_quarantine_and_reset" to {
            val store=MemoryStore();store.entries[Feature.LIFECYCLE]=RecoveryState(0,1,true);val f=Fixture(store=store);f.registry.reconcile(enabled);checkEq(HookStatus.QUARANTINED,f.registry.snapshot()[Feature.LIFECYCLE]);check(f.registry.active(Feature.RELOAD));f.registry.reconcile(enabled.edit(resetRecovery=true));check(f.registry.active(Feature.LIFECYCLE))
        },
        "registry_unsupported_survives_toggle" to { val f=Fixture(unsupported=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(enabled=false));f.registry.reconcile(enabled.edit(enabled=false).edit(enabled=true));checkEq(HookStatus.UNSUPPORTED,f.registry.snapshot()[Feature.LIFECYCLE]);checkEq(1,f.installed.count { it==Feature.LIFECYCLE }) },
        "registry_failure_survives_toggle" to { val f=Fixture(fail=setOf(Feature.LIFECYCLE));f.registry.reconcile(enabled);f.registry.reconcile(enabled.edit(enabled=false));f.registry.reconcile(enabled.edit(enabled=false).edit(enabled=true));checkEq(HookStatus.FAILED,f.registry.snapshot()[Feature.LIFECYCLE]);checkEq(1,f.installed.count { it==Feature.LIFECYCLE }) },
        "registry_corrupt_journal_explicit_reset" to {
            val root=Files.createTempDirectory("icx-test-").toFile();try { val dir=File(root,"recovery");dir.mkdir();File(dir,"RELOAD.state").writeText("corrupt");val store=FileRecoveryStore(dir);val r=HookRegistry(HookInstaller { HookHandle {} },store){_,_->};r.reconcile(enabled);check(!r.active(Feature.RELOAD));check(r.active(Feature.LIFECYCLE));r.reconcile(enabled.edit(resetRecovery=true));check(r.active(Feature.RELOAD)) } finally { root.deleteRecursively() }
        },
        "registry_callback_failure" to { val f=Fixture();f.registry.reconcile(enabled);f.registry.callbackFailure(Feature.RELOAD);check(!f.registry.active(Feature.RELOAD));check(f.registry.active(Feature.LIFECYCLE));checkEq(1,f.store.entries[Feature.RELOAD]?.failures) },
        "registry_callback_recovery" to { val store=MemoryStore();store.entries[Feature.RELOAD]=RecoveryState(0,1,false);val f=Fixture(store=store);f.registry.reconcile(enabled);checkEq(1,store.entries[Feature.RELOAD]?.failures);f.registry.callbackSuccess(Feature.RELOAD);checkEq(0,store.entries[Feature.RELOAD]?.failures) },
        "links_global_default" to { checkEq(LinkAction.NATIVE,links(LinkProfile()).action) },
        "links_global_always" to { checkEq(LinkAction.LAUNCH,links(always).action) },
        "links_global_ask" to { checkEq(LinkAction.ASK,links(LinkProfile(global=LinkMode.ASK)).action) },
        "links_global_never" to { checkEq(LinkAction.BROWSER,links(LinkProfile(global=LinkMode.NEVER)).action) },
        "links_manual_only_auto" to { checkEq(LinkReason.MANUAL_ONLY,links(LinkProfile(global=LinkMode.MANUAL_ONLY)).reason) },
        "links_manual_only_manual" to { checkEq(LinkAction.ASK,links(LinkProfile(global=LinkMode.MANUAL_ONLY),linkReq.copy(manual=true)).action) },
        "links_manual_never" to { checkEq(LinkAction.BROWSER,links(LinkProfile(global=LinkMode.NEVER),linkReq.copy(manual=true)).action) },
        "links_private_default_block" to { checkEq(LinkReason.PRIVATE_BLOCK,links(always,linkReq.copy(privateSession=true)).reason) },
        "links_private_ask" to { val d=links(always.copy(privateMode=PrivateLinks.ASK),linkReq.copy(privateSession=true));checkEq(LinkAction.ASK,d.action);checkEq(LinkReason.PRIVATE_CONFIRM,d.reason) },
        "links_private_no_gesture" to { checkEq(LinkAction.BROWSER,links(always.copy(privateMode=PrivateLinks.ASK),linkReq.copy(privateSession=true,gesture=false)).action) },
        "links_emergency_even_manual" to { checkEq(LinkReason.EMERGENCY,links(always.copy(emergency=true),linkReq.copy(manual=true)).reason) },
        "links_unknown_session" to { checkEq(LinkReason.UNKNOWN_SESSION,links(always,linkReq.copy(knownSession=false)).reason) },
        "links_subframe" to { checkEq(LinkReason.SUBFRAME,links(always,linkReq.copy(subframe=true)).reason) },
        "links_redirect_protected" to { checkEq(LinkReason.REDIRECT_BLOCK,links(always,linkReq.copy(redirect=true)).reason) },
        "links_redirect_ask_only" to { checkEq(LinkAction.ASK,links(always.copy(redirectAsk=true),linkReq.copy(redirect=true)).action) },
        "links_redirect_gesture_required" to { checkEq(LinkAction.BROWSER,links(always.copy(redirectAsk=true),linkReq.copy(redirect=true,gesture=false)).action) },
        "links_gesture_required" to { checkEq(LinkReason.GESTURE_REQUIRED,links(always,linkReq.copy(gesture=false)).reason) },
        "links_invalid_web_target" to { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="https://name@example.org/")).reason) },
        "links_invalid_scheme" to { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="intent://example.org/#Intent;end")).reason) },
        "links_invalid_port" to { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="https://example.org:0/")).reason) },
        "links_preserve_signed_url" to { checkEq(linksUrl,WebTarget.parse(linksUrl)?.original) },
        "links_missing_handler" to { checkEq(LinkReason.NO_HANDLER,links(always,linkReq.copy(apps=emptyList())).reason) },
        "links_signer_change" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ALWAYS,app=appA)));checkEq(LinkReason.IDENTITY_CHANGED,links(p,linkReq.copy(apps=listOf(appA.copy(signer="c".repeat(64))))).reason) },
        "links_allowlist_identity" to { checkEq(LinkReason.APP_DENIED,links(always.copy(allowOnly=true,allow=setOf(appB))).reason);checkEq(LinkAction.LAUNCH,links(always.copy(allowOnly=true,allow=setOf(appA))).action) },
        "links_denylist_wins" to { checkEq(LinkReason.APP_DENIED,links(always.copy(allowOnly=true,allow=setOf(appA),deny=setOf(appA)),linkReq.copy(manual=true)).reason) },
        "links_denylist_blocks_rotated_signer" to { checkEq(LinkReason.APP_DENIED,links(always.copy(deny=setOf(appA)),linkReq.copy(apps=listOf(appA.copy(signer="c".repeat(64))))).reason) },
        "links_app_over_domain" to { val p=LinkProfile(rules=listOf(LinkRule("d",LinkMode.NEVER,domain="example.org",priority=100),LinkRule("a",LinkMode.ALWAYS,app=appA)));checkEq("a",links(p).ruleId);checkEq(LinkAction.LAUNCH,links(p).action) },
        "links_domain_app_over_app" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ALWAYS,app=appA,priority=100),LinkRule("da",LinkMode.ASK,app=appA,domain="example.org")));checkEq("da",links(p).ruleId);checkEq(LinkAction.ASK,links(p).action) },
        "links_pattern_over_domain_app" to { val p=LinkProfile(rules=listOf(LinkRule("da",LinkMode.ALWAYS,app=appA,domain="example.org",priority=100),LinkRule("p",LinkMode.ASK,domain="example.org",path="/watch")));checkEq("p",links(p).ruleId) },
        "links_pattern_segment_boundary" to { val p=LinkProfile(rules=listOf(LinkRule("p",LinkMode.ALWAYS,domain="example.org",path="/watch")));checkEq(LinkAction.NATIVE,links(p,linkReq.copy(url="https://example.org/watchlist")).action) },
        "links_pattern_domain_boundary" to { val p=LinkProfile(rules=listOf(LinkRule("p",LinkMode.ALWAYS,domain="example.org",subdomains=true)));checkEq(LinkAction.NATIVE,links(p,linkReq.copy(url="https://badexample.org/")).action);checkEq(LinkAction.LAUNCH,links(p,linkReq.copy(url="https://sub.example.org/")).action) },
        "links_scheme_port_match" to { val p=LinkProfile(rules=listOf(LinkRule("p",LinkMode.ALWAYS,domain="example.org",scheme="https",port=8443)));checkEq(LinkAction.NATIVE,links(p).action);checkEq(LinkAction.LAUNCH,links(p,linkReq.copy(url="https://example.org:8443/watch")).action) },
        "links_temporary_precedence" to { val p=always.copy(rules=listOf(LinkRule("t",LinkMode.ASK,expiresAt=2000),LinkRule("p",LinkMode.ALWAYS,domain="example.org",path="/watch")));checkEq(LinkReason.TEMPORARY,links(p).reason);checkEq("p",links(p,linkReq.copy(now=2000)).ruleId) },
        "links_temporary_private_no_bypass" to { val p=always.copy(rules=listOf(LinkRule("t",LinkMode.ALWAYS,expiresAt=2000)));checkEq(LinkReason.PRIVATE_BLOCK,links(p,linkReq.copy(privateSession=true)).reason) },
        "links_priority" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.ASK,app=appA),LinkRule("b",LinkMode.ALWAYS,app=appA,priority=1)));checkEq("b",links(p).ruleId) },
        "links_tie_deterministic_and_conflict" to { val p=LinkProfile(rules=listOf(LinkRule("b",LinkMode.ALWAYS,app=appA),LinkRule("a",LinkMode.ASK,app=appA)));checkEq("a",links(p).ruleId);checkEq(setOf("a","b"),p.conflicts());checkEq("a",links(p.copy(rules=p.rules.reversed())).ruleId) },
        "links_alternative_handler" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB)));val d=links(p,linkReq.copy(apps=listOf(appA,appB)));checkEq(LinkAction.LAUNCH,d.action);checkEq(listOf(appB),d.apps) },
        "links_alternative_uninstalled" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB)));checkEq(LinkReason.NO_HANDLER,links(p).reason) },
        "links_alternative_never" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB),LinkRule("b",LinkMode.NEVER,app=appB)));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_alternative_not_override_pattern" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB),LinkRule("p",LinkMode.NEVER,domain="example.org",path="/watch")));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_alternative_manual_only" to { val p=LinkProfile(rules=listOf(LinkRule("alt",LinkMode.ALWAYS,app=appA,preferred=appB,priority=10),LinkRule("b",LinkMode.MANUAL_ONLY,app=appB)));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_path_ambiguity" to { listOf("/watch/../other","/watch/%2e%2e/other","/watch%2fother","/watch/%252e").forEach { checkEq(LinkReason.INVALID_TARGET,links(always,linkReq.copy(url="https://example.org$it")).reason) } },
        "links_prompt_one_shot" to { val g=LinkPromptGate();val t=g.issue(100);check(g.consume(t,101));check(!g.consume(t,102)) },
        "links_prompt_expired" to { val g=LinkPromptGate(50);val t=g.issue(100);check(!g.consume(t,150));check(!g.consume(t,99)) },
        "links_prompt_replaced" to { val g=LinkPromptGate();val t=g.issue(100);val t2=g.issue(101);check(!g.consume(t,102));check(g.consume(t2,102)) },
        "links_prompt_invalidated" to { val g=LinkPromptGate();val t=g.issue(100);g.invalidate();check(!g.consume(t,101)) },
        "links_multiple_ambiguous" to { val d=links(always,linkReq.copy(apps=listOf(appA,appB)));checkEq(LinkAction.ASK,d.action);checkEq(LinkReason.AMBIGUOUS,d.reason) },
        "links_default_not_bypass_deny" to { val p=LinkProfile(rules=listOf(LinkRule("a",LinkMode.NEVER,app=appA)));checkEq(LinkAction.BROWSER,links(p,linkReq.copy(apps=listOf(appA,appB))).action) },
        "links_remember_app" to { val s=LinkSettings().remember(RememberScope.APP,WebTarget.parse(linksUrl)!!,appA);checkEq(appA,s.current.rules.single().app);checkEq(null,s.current.rules.single().domain);checkEq(LinkAction.LAUNCH,links(s.current).action) },
        "links_remember_domain" to { val s=LinkSettings().remember(RememberScope.DOMAIN,WebTarget.parse(linksUrl)!!,appA);checkEq(null,s.current.rules.single().app);checkEq("example.org",s.current.rules.single().domain);checkEq(LinkAction.LAUNCH,links(s.current).action) },
        "links_remember_both" to { val s=LinkSettings().remember(RememberScope.BOTH,WebTarget.parse(linksUrl)!!,appA);checkEq(appA,s.current.rules.single().app);checkEq("example.org",s.current.rules.single().domain);check(!LinkSettingsCodec.encode(s).contains("token")) },
        "links_remember_replaces_equivalent" to { val t=WebTarget.parse(linksUrl)!!;val s=LinkSettings().remember(RememberScope.BOTH,t,appA).remember(RememberScope.BOTH,t,appA);checkEq(1,s.current.rules.size) },
        "links_backup_roundtrip" to { val p=always.copy(rules=listOf(LinkRule("a",LinkMode.ASK,app=appA),LinkRule("d",LinkMode.NEVER,domain="example.org")),allow=setOf(appA),deny=setOf(appB));val s=LinkSettings("Work",mapOf("Default" to LinkProfile(),"Work" to p));checkEq(s,LinkSettingsCodec.decode(LinkSettingsCodec.encode(s))) },
        "links_backup_corrupt" to { refusal { LinkSettingsCodec.decode("nonsense") };refusal { LinkSettingsCodec.decode(LinkSettingsCodec.encode(LinkSettings())+"x") } },
        "links_backup_size" to { refusal { LinkSettingsCodec.decode("x".repeat(LinkSettingsCodec.MAX+1)) } },
        "links_bad_domain" to { refusal { LinkRule("x",LinkMode.ASK,domain="example.org@evil.org") } },
        "links_bad_scope" to { refusal { LinkRule("x",LinkMode.ASK,path="/a") } },
        "links_bad_signer" to { refusal { LinkApp("com.example.app","bad") } },
        "links_duplicate_rules" to { val r=LinkRule("x",LinkMode.ASK,app=appA);refusal { LinkProfile(rules=listOf(r,r)) } },
        "links_migrate_prior_schema_disabled" to { val c=ConfigCodec.decode("1|4|1|0|0|LIFECYCLE,RELOAD");check(!c.allows(Feature.APP_LINKS));checkEq(LinkSettings(),c.links);checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c))) },
        "links_prior_schema_cannot_activate" to { checkEq(null,ConfigCodec.safeDecode("1|1|1|0|0|APP_LINKS")) },
        "links_atomic_config_roundtrip" to { val c=enabled.edit(features=enabled.features+Feature.APP_LINKS,links=LinkSettings().edit(always));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));check(c.allows(Feature.APP_LINKS)) },
        "links_registry_isolation" to { val f=Fixture(fail=setOf(Feature.APP_LINKS));val c=enabled.edit(features=enabled.features+Feature.APP_LINKS);f.registry.reconcile(c);check(!f.registry.active(Feature.APP_LINKS));check(f.registry.active(Feature.LIFECYCLE));check(f.registry.active(Feature.RELOAD)) },
        "links_registry_active_config" to { val f=Fixture();val c=enabled.edit(features=enabled.features+Feature.APP_LINKS,links=LinkSettings().edit(always));f.registry.reconcile(c);checkEq(c,f.registry.activeConfig(Feature.APP_LINKS));f.registry.reconcile(c.edit(safeMode=true));checkEq(null,f.registry.activeConfig(Feature.APP_LINKS)) },
        "b03_public_https" to {check(PublicTransfer.target(publicUrl)!=null);checkEq(null,PublicTransfer.target(publicUrl.replace("https","http")))},
        "b03_query_and_fragment" to {for(suffix in listOf("?sig=x","#token","?","#"))checkEq(null,PublicTransfer.target(publicUrl+suffix))},
        "b03_filename_directory" to {for(n in listOf("../x",".hidden","a/b","a\\b","a:b",".."))checkEq(null,PublicTransfer.filename(n));for(n in listOf("../x","a/../b","/x","a//b"))checkEq(null,PublicTransfer.directory(n));checkEq("A/B",PublicTransfer.directory("A/B"))},
        "b03_selector_boundaries" to {check(selector.matches(publicUrl));check(selector.matches("https://a.example.org/files/x"));check(!selector.matches("https://evil-example.org/files/x"));check(!selector.matches("https://example.org/files2/x"));check(!selector.matches("https://example.org/files/%2e%2e/x"))},
        "b03_selector_port" to {val s=selector.copy(port=8443);check(!s.matches(publicUrl));check(s.matches("https://example.org:8443/files/x"))},
        "b03_custom_scheme" to {val s=UrlSelector("myapp","example.org",path="/open");check(s.matches("myapp://example.org/open/x"));check(!s.matches("myapp://evil.org/open/x"));refusal{NavigationRule("x",UrlSelector("intent"),NavigationAction.EXTERNAL,app=appA)}},
        "b03_route_block" to {checkEq(NavigationAction.BLOCK,nav(route(NavigationAction.BLOCK),request.copy(gesture=false,redirect=true)).action);check(!nav(route(NavigationAction.BLOCK),request.copy(gesture=false,redirect=true)).rule!!.confirm)},
        "b03_route_browser" to {checkEq(NavigationAction.BROWSER,nav(route(NavigationAction.BROWSER,confirm=false),request.copy(gesture=false,redirect=true)).action)},
        "b03_route_private_preservation" to {checkEq("SESSION_RESTRICTED",nav(route(NavigationAction.BLOCK),request.copy(privateTab=true)).reason)},
        "b03_route_external_session" to {checkEq("SESSION_RESTRICTED",nav(route(NavigationAction.BLOCK),request.copy(regular=false)).reason)},
        "b03_route_subframe" to {checkEq("SESSION_RESTRICTED",nav(route(NavigationAction.BLOCK),request.copy(subframe=true)).reason)},
        "b03_route_gesture" to {checkEq("GESTURE_REQUIRED",nav(route(NavigationAction.DOWNLOAD),request.copy(gesture=false)).reason)},
        "b03_route_redirect" to {checkEq("GESTURE_REQUIRED",nav(route(NavigationAction.EXTERNAL,app=appA),request.copy(redirect=true)).reason)},
        "b03_route_rewrite" to {checkEq("https://other.org/a",nav(route(NavigationAction.REWRITE,"https://other.org/a",false)).target)},
        "b03_route_rewrite_sensitive" to {checkEq("SENSITIVE_URL",nav(route(NavigationAction.REWRITE,"https://other.org/a"),request.copy(url=publicUrl+"?signature=1")).reason)},
        "b03_route_rewrite_loop" to {checkEq("NO_CHANGE_OR_LOOP",nav(route(NavigationAction.REWRITE,publicUrl)).reason);checkEq("NO_CHANGE_OR_LOOP",nav(route(NavigationAction.REWRITE,"https://other.org/a"),request.copy(lastUrl="https://other.org/a")).reason)},
        "b03_route_tracking" to {checkEq(publicUrl,NavigationPolicy.strip(publicUrl+"?utm_source=x&fbclid=y"));checkEq(publicUrl+"?utm_source=x&sig=abc",NavigationPolicy.strip(publicUrl+"?utm_source=x&sig=abc"))},
        "b03_route_confirmation" to {for(a in listOf(NavigationAction.DOWNLOAD,NavigationAction.PRIVATE_TAB))refusal{route(a,confirm=false)};refusal{route(NavigationAction.EXTERNAL,confirm=false,app=appA)}},
        "b03_route_workspace" to {checkEq("M02_REQUIRED",nav(route(NavigationAction.WORKSPACE,"Work")).reason)},
        "b03_route_m07a_emergency" to {check(!NavigationPolicy.externalAllowed(LinkProfile(emergency=true),appA,request));check(!NavigationPolicy.externalAllowed(LinkProfile(deny=setOf(appA)),appA,request));check(!NavigationPolicy.externalAllowed(LinkProfile(global=LinkMode.NEVER),appA,request));check(NavigationPolicy.externalAllowed(LinkProfile(),appA,request))},
        "b03_route_priority_conflict" to {val a=route(NavigationAction.BLOCK);val b=route(NavigationAction.BROWSER).copy(id="b");checkEq("CONFLICT",NavigationPolicy.decide(B03Profile(routes=listOf(a,b)),request).reason);checkEq(NavigationAction.BROWSER,NavigationPolicy.decide(B03Profile(routes=listOf(a,b.copy(priority=1))),request).action)},
        "b03_download_policy" to {checkEq(DownloadDestination.MANAGED,dl().destination);checkEq(DownloadDestination.NATIVE,dl(downloadRule.copy(extension="zip")).destination);checkEq(DownloadDestination.MANAGED,dl(downloadRule.copy(mimePrefix="video/*",extension="mp4")).destination)},
        "b03_download_private" to {checkEq("NATIVE_OWNERSHIP",dl(r=downloadRequest.copy(privateTab=true)).reason);checkEq("NATIVE_OWNERSHIP",dl(r=downloadRequest.copy(hasResponse=true)).reason);checkEq("NATIVE_OWNERSHIP",dl(r=downloadRequest.copy(url=publicUrl+"?auth=x")).reason)},
        "b03_download_size" to {checkEq("SIZE_NOT_ADMITTED",dl(downloadRule.copy(maxBytes=3)).reason);checkEq("SIZE_NOT_ADMITTED",dl(downloadRule.copy(maxBytes=3),downloadRequest.copy(bytes=null)).reason);checkEq(DownloadDestination.MANAGED,dl(downloadRule.copy(maxBytes=4)).destination)},
        "b03_download_constraints" to {refusal{downloadRule.copy(destination=DownloadDestination.EXTERNAL,app=appA,wifiOnly=true)};refusal{downloadRule.copy(destination=DownloadDestination.TERMUX,app=appA)}},
        "b03_download_duplicate" to {val s=TransferSpec("a".repeat(64),publicUrl,"movie.mp4","Files");checkEq(s.duplicateKey,s.copy(id="b".repeat(64)).duplicateKey);check(s.duplicateKey!=s.copy(filename="other.mp4").duplicateKey)},
        "b03_profile_roundtrip" to {val c=Config(8,true,false,0,setOf(Feature.DOWNLOADS,Feature.URL_ROUTING),b03=B03Settings().edit(B03Profile(listOf(route(NavigationAction.EXTERNAL,app=appA)),listOf(downloadRule.copy(maxBytes=20,wifiOnly=true,delayMinutes=15)))));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));refusal{B03Codec.decode(B03Codec.encode(c.b03)+"x")}},
        "b03_migration_disabled" to {val c=ConfigCodec.decode("1|4|1|0|0|APP_LINKS".replace("APP_LINKS","RELOAD"));check(!c.allows(Feature.DOWNLOADS));check(!c.allows(Feature.URL_ROUTING));checkEq(B03Settings(),c.b03);checkEq(null,ConfigCodec.safeDecode("1|1|1|0|0|DOWNLOADS"))},
        "b03_registry_isolation" to {val f=Fixture(fail=setOf(Feature.DOWNLOADS));f.registry.reconcile(enabled.edit(features=enabled.features+Feature.DOWNLOADS+Feature.URL_ROUTING+Feature.APP_LINKS));check(!f.registry.active(Feature.DOWNLOADS));check(f.registry.active(Feature.URL_ROUTING));check(f.registry.active(Feature.APP_LINKS))},
        "b03_transfer_state" to {transfer{spec,_->val r=TransferRecord(spec).transition(TransferPhase.RUNNING);checkEq(1,r.attempts);checkEq(TransferPhase.QUEUED,r.transition(TransferPhase.PAUSED).transition(TransferPhase.QUEUED).phase);refusal{r.transition(TransferPhase.COMPLETE).transition(TransferPhase.QUEUED)}}},
        "b03_transfer_full" to {transfer{spec,file->val c=Response(spec.url,200,"abcd".toByteArray(),mapOf("Content-Length" to "4","ETag" to "\"v1\""));val p=TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{c});checkEq(4L,p.received);checkEq("abcd",file.readText());checkEq("identity",c.sent["Accept-Encoding"]);checkEq(null,c.sent["Cookie"]);checkEq(null,c.sent["Authorization"])}},
        "b03_transfer_resume" to {transfer{spec,file->file.writeText("abOLD");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");val c=Response(spec.url,206,"cd".toByteArray(),mapOf("Content-Length" to "2","Content-Range" to "bytes 2-3/4","ETag" to "\"v1\""));TransferEngine.execute(spec,file,r,{true},{},{c});checkEq("abcd",file.readText());checkEq("bytes=2-",c.sent["Range"]);checkEq(r.etag,c.sent["If-Range"])}},
        "b03_transfer_server_ignores_range" to {transfer{spec,file->file.writeText("ab");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");TransferEngine.execute(spec,file,r,{true},{},{Response(spec.url,200,"wxyz".toByteArray(),mapOf("Content-Length" to "4"))});checkEq("wxyz",file.readText())}},
        "b03_transfer_bad_range" to {transfer{spec,file->file.writeText("ab");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");reason("RANGE_VALIDATOR"){TransferEngine.execute(spec,file,r,{true},{},{Response(spec.url,206,"cd".toByteArray(),mapOf("ETag" to "\"v2\""))})};checkEq("ab",file.readText())}},
        "b03_transfer_limit" to {transfer(3){spec,file->reason("SIZE_LIMIT"){TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{Response(spec.url,200,"abcd".toByteArray(),emptyMap())})};check(file.length()<=3)}},
        "b03_transfer_truncation" to {transfer{spec,file->reason("INCOMPLETE_BODY"){TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{Response(spec.url,200,"ab".toByteArray(),mapOf("Content-Length" to "4"))})}}},
        "b03_transfer_redirect_sensitive" to {transfer{spec,file->var count=0;reason("UNSAFE_REDIRECT"){TransferEngine.execute(spec,file,TransferRecord(spec),{true},{},{count++;Response(spec.url,302,byteArrayOf(),mapOf("Location" to "https://other.org/x?token=y"))})};checkEq(1,count);check(!file.exists())}},
        "b03_transfer_cancel" to {transfer{spec,file->var connected=false;try{TransferEngine.execute(spec,file,TransferRecord(spec),{false},{},{connected=true;error("unexpected")});error("not interrupted")}catch(_:TransferInterrupted){};check(!connected)}},
        "b03_batch_contract" to {val r=BatchTransferRequest.create(listOf(publicUrl,"https://other.org/next"),"Files",10,true,5);val a=r.specs(1000);checkEq(2,a.size);checkEq(a,r.specs(1000));check(a.all{it.wifiOnly&&it.maxBytes==10L&&it.earliest==301000L});refusal{r.copy(version=2)};refusal{r.copy(urls=listOf(publicUrl,publicUrl))};refusal{r.copy(urls=listOf(publicUrl+"?sig=x"))}},
        "b03_download_conflict" to {val a=downloadRule.copy(mimePrefix="video/*");val b=a.copy(id="b",maxBytes=8);checkEq("CONFLICT",DownloadPolicy.decide(B03Profile(downloads=listOf(a,b)),downloadRequest).reason)},
        "b03_http_rewrite" to {val rule=route(NavigationAction.REWRITE,publicUrl).copy(selector=selector.copy(scheme="http"));checkEq(publicUrl,nav(rule,request.copy(url=publicUrl.replace("https","http"))).target)},
        "b03_download_xdm_variants" to {for(pkg in listOf("com.mikeyphw.xdm.android","com.mikeyphw.xdm.android.debug","com.mikeyphw.xdm.android.devunsigned"))checkEq(DownloadDestination.XDM,dl(downloadRule.copy(destination=DownloadDestination.XDM,app=LinkApp(pkg,"c".repeat(64)))).destination)},
        "b03_transfer_416_restart" to {transfer{spec,file->file.writeText("ab");val r=TransferRecord(spec,received=2,total=4,etag="\"v1\"");val first=Response(spec.url,416,byteArrayOf(),emptyMap());val second=Response(spec.url,200,"abcd".toByteArray(),mapOf("Content-Length" to "4"));var n=0;TransferEngine.execute(spec,file,r,{true},{},{if(n++==0)first else second});checkEq(2,n);checkEq("bytes=2-",first.sent["Range"]);checkEq(null,second.sent["Range"]);checkEq("abcd",file.readText())}},
        "w01_batch_handoff" to {val raw="ICX-W01/1 batch\n$publicUrl\nhttps://other.org/a.zip";val h=WebHandoff.decode(raw,WebHandoffKind.BATCH);checkEq(raw,h.encode());val request=BatchTransferRequest.create(h.urls,"Files",20,true,1);checkEq(2,request.specs(1000).size)},
        "w01_route_handoff" to {val h=WebHandoff.decode("ICX-W01/1 route\n$publicUrl",WebHandoffKind.ROUTE);checkEq(NavigationAction.BLOCK,nav(route(NavigationAction.BLOCK),request.copy(url=h.urls.single())).action)},
        "w01_refuse_sensitive" to {for(u in listOf("$publicUrl?token=x","$publicUrl#token","http://example.org/file","https://user@example.org/file","https://example.org/a%2fb"))refusal{WebHandoff.decode("ICX-W01/1 batch\n$u",WebHandoffKind.BATCH)}},
        "w01_refuse_protocol" to {for(raw in listOf("ICX-W01/2 batch\n$publicUrl","ICX-W01/1 route\n$publicUrl","ICX-W01/1 batch\n$publicUrl\n","ICX-W01/1 batch\n$publicUrl\r","ICX-W01/1 batch\n$publicUrl\n$publicUrl"))refusal{WebHandoff.decode(raw,WebHandoffKind.BATCH)}},
        "w01_refuse_count" to {refusal{WebHandoff(WebHandoffKind.BATCH,(1..33).map{"https://example.org/$it"})};refusal{WebHandoff(WebHandoffKind.ROUTE,listOf(publicUrl,"https://other.org/x"))}},
        "w01_size_bound" to {refusal{WebHandoff.decode("ICX-W01/1 batch\n"+"x".repeat(32001),WebHandoffKind.BATCH)}},
        "m02_native_identity" to {val a=wt();val b=book(a).pin(setOf(a.key),true);val reused=a.copy(key=TabKey(a.key.id,2));val next=b.reconcile(listOf(reused),true);check(!next.protected(reused.key));checkEq(null,next.member(a.key))},
        "m02_incomplete_restore" to {val a=wt();val b=book(a).pin(setOf(a.key),true);checkEq(b,b.reconcile(emptyList(),false));checkEq(emptyList<TabMembership>(),b.reconcile(emptyList(),true).members)},
        "m02_auto_domain" to {val b=book(wt());checkEq("work",b.groupFor(wt(url="https://a.example.org/")));checkEq("inbox",b.groupFor(wt(url="https://example.org.evil.net/")));checkEq("inbox",b.groupFor(wt(url="https://example.org@evil.net/")))},
        "m02_group_specificity" to {val b=book(wt()).upsert(WorkspaceGroup("specific","Specific",domain="a.example.org"));checkEq("specific",b.groupFor(wt(url="https://a.example.org/")))},
        "m02_manual_assignment" to {val a=wt();val b=book(a).assign(setOf(a.key),"inbox");checkEq("inbox",b.reconcile(listOf(a),true).member(a.key)?.group)},
        "m02_pin_survives_navigation" to {val a=wt();val b=book(a).pin(setOf(a.key),true);val moved=a.copy(url="https://other.org/");checkEq("work",b.reconcile(listOf(moved),true).member(a.key)?.group);check(!b.canClose(a))},
        "m02_group_remove" to {val a=wt();val b=book(a).pin(setOf(a.key),true).save("work","Saved",listOf(a),100,"snap").remove("work");checkEq("inbox",b.member(a.key)?.group);check(b.protected(a.key));checkEq("inbox",b.snapshots.single().group);refusal{b.remove("inbox")}},
        "m02_group_validation" to {refusal{workspaceGroup.copy(expireHours=1)};refusal{workspaceGroup.copy(domain="evil.org/path")};refusal{book(wt()).upsert(WorkspaceGroup("duplicate","WORK"))}},
        "m02_private_separation" to {val a=wt();val p=wt("private",secret=true);checkEq(listOf(a.key),book(a,p).members.map{it.key});val b=WorkspaceBook.privateSession().reconcile(listOf(a,p),true);checkEq(listOf(p.key),b.members.map{it.key});refusal{WorkspaceCodec.encode(b)};refusal{b.save("inbox","Saved",listOf(p),100)};check(!b.expired(p,999999999));check(!b.suspendable(p))},
        "m02_custom_session_excluded" to {val a=wt(regular=false);check(book(a).members.isEmpty());check(!book(a).canClose(a));check(!book(a).suspendable(a))},
        "m02_duplicates_exact" to {val a=wt();val b=wt("two");val c=wt("three",url=publicUrl+"?token=x");val model=book(a,b,c);checkEq(setOf(a.key,b.key),model.visible(listOf(a,b,c),null,"",WorkspaceSort.TITLE,true).map{it.key}.toSet());checkEq(null,WorkspaceBook.duplicateKey("about:config"))},
        "m02_search_sort" to {val a=wt(title="Zebra");val b=wt("two",title="Alpha");val model=book(a,b);checkEq(listOf(b.key,a.key),model.visible(listOf(a,b),null,"",WorkspaceSort.TITLE,false).map{it.key});checkEq(listOf(a.key),model.visible(listOf(a,b),"work","zebra",WorkspaceSort.RECENT,false).map{it.key})},
        "m02_pins_first" to {val a=wt(title="Zebra");val b=wt("two",title="Alpha");val model=book(a,b).pin(setOf(a.key),true);checkEq(a.key,model.visible(listOf(a,b),null,"",WorkspaceSort.TITLE,false).first().key)},
        "m02_busy_and_selected" to {val a=wt();val b=book(a);check(b.suspendable(a));check(!b.suspendable(a.copy(selected=true)));check(!b.suspendable(a.copy(suspended=true)));check(!b.suspendable(a.copy(busy=true)));check(!b.canClose(a.copy(busy=true)));check(!b.suspendable(a.copy(url=publicUrl+"?session=x")))},
        "m02_expiry_opt_in" to {val a=wt();val b=book(a);val now=24*3600000L+100;check(b.expired(a,now));check(!b.expired(a,now-1));check(!b.expired(a.copy(selected=true),now));check(!b.expired(a.copy(busy=true),now));check(!b.pin(setOf(a.key),true).expired(a,now));check(!WorkspaceBook().reconcile(listOf(a),true).expired(a,now))},
        "m02_snapshot_safe" to {val a=wt();val b=wt("two",url=publicUrl+"?secret=x");val c=wt("private",secret=true);val model=book(a,b,c).pin(setOf(a.key),true).save("work","Saved",listOf(a,b,c),100,"snap");checkEq(listOf(SavedTab(a.url,true)),model.snapshots.single().tabs)},
        "m02_snapshot_capacity" to {val a=wt();var b=book(a);repeat(16){b=b.save("work","Saved",listOf(a),100,"snap$it")};refusal{b.save("work","Saved",listOf(a),100,"overflow")};checkEq(16,b.snapshots.size)},
        "m02_persistence_roundtrip" to {val a=wt();val b=book(a).pin(setOf(a.key),true).save("work","Saved",listOf(a),100,"snap");val raw=WorkspaceCodec.encode(b);val dir=Files.createTempDirectory("icx-m02");try{val f=dir.resolve("metadata");Files.writeString(f,raw);val restored=WorkspaceCodec.decode(Files.readString(f));checkEq(raw,WorkspaceCodec.encode(restored));check(restored.reconcile(listOf(a),true).protected(a.key))}finally{dir.toFile().deleteRecursively()}},
        "m02_recent_native_disappearance" to {val a=wt();val p=wt("secret",secret=true);val b=book(a,p).reconcile(emptyList(),true,listOf(a,p),500);checkEq(listOf(ClosedWorkspaceTab(a.url,"work",500)),b.closed)},
        "m02_export_no_native_identity" to {val a=wt();val b=book(a).save("work","Saved",listOf(a),100,"snap").copy(closed=listOf(ClosedWorkspaceTab(a.url,"work",100)));val raw=WorkspaceCodec.encode(b,true);val exported=WorkspaceCodec.decode(raw,true);check(exported.members.isEmpty()&&exported.closed.isEmpty());checkEq(1,exported.snapshots.size);val imported=WorkspaceCodec.importLayout(WorkspaceBook(),raw);checkEq(0,imported.group("work")?.expireHours);checkEq(imported,WorkspaceCodec.importLayout(imported,raw))},
        "m02_import_collision" to {val b=book(wt());val raw=WorkspaceCodec.encode(b.upsert(workspaceGroup.copy(name="Other")),true);refusal{WorkspaceCodec.importLayout(b,raw)};refusal{WorkspaceCodec.decode(WorkspaceCodec.encode(b),true)}},
        "m02_codec_refusals" to {val raw=WorkspaceCodec.encode(book(wt()));for(bad in listOf(raw+"\n",raw.replace("/1 state","/9 state"),raw+"\nT|b25l|1|inbox|0|0","x".repeat(WorkspaceCodec.MAX+1)))refusal{WorkspaceCodec.decode(bad)}},
        "m02_route_admitted" to {val p=B03Profile(routes=listOf(route(NavigationAction.WORKSPACE,"Work")));checkEq("M02_REQUIRED",NavigationPolicy.decide(p,request).reason);val d=NavigationPolicy.decide(p,request,true);checkEq(NavigationAction.WORKSPACE,d.action);checkEq(publicUrl,d.target)},
        "m02_route_restrictions" to {val p=B03Profile(routes=listOf(route(NavigationAction.WORKSPACE,"Work")));for(r in listOf(request.copy(privateTab=true),request.copy(subframe=true),request.copy(regular=false),request.copy(redirect=true),request.copy(url=publicUrl+"?token=x"),request.copy(gesture=false,direct=false)))checkEq(NavigationAction.NATIVE,NavigationPolicy.decide(p,r,true).action)},
        "m02_config_migration" to {val c=enabled.copy(features=setOf(Feature.WORKSPACES));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));checkEq(null,ConfigCodec.safeDecode(legacy7(c).substringBeforeLast('|').replaceFirst("7|","3|")))},
        "m02_membership_capacity" to {val tabs=(1..513).map{wt("tab$it")};val b=book(*tabs.takeLast(512).toTypedArray()).pin(setOf(tabs.last().key),true);val next=b.reconcile(tabs,true);checkEq(512,next.members.size);check(next.protected(tabs.last().key))},
        "m02_route_lease" to {val key=wt().key;val gate=WorkspaceRouteGate();val store=Any();gate.arm(key,store,publicUrl,100);check(!gate.consume(key.copy(created=2),store,publicUrl,101));check(!gate.consume(key,Any(),publicUrl,101));check(!gate.consume(key,store,publicUrl+"/other",101));check(gate.consume(key,store,publicUrl,101));check(!gate.consume(key,store,publicUrl,102))},
        "m04_config_migration" to {val c=enabled.copy(features=setOf(Feature.EXTENSIONS));val raw=ConfigCodec.encode(c);checkEq(c,ConfigCodec.decode(raw));checkEq(null,ConfigCodec.safeDecode(legacy7(c).replaceFirst("7|","5|")));val old=legacy7(enabled).replaceFirst("7|","5|");checkEq(enabled,ConfigCodec.decode(old))},
        "m04_identity_limits" to {refusal{ExtensionKey("a\n","1",1)};refusal{ExtensionKey("a","",1)};refusal{ExtensionKey("a".repeat(513),"1",1)}},
        "m04_profiles_roundtrip" to {val e=ext();val b=ExtensionBook().save(ExtensionProfile("Work",listOf(ExtensionChoice(e.key,true)))).favorite(e.key.id);checkEq(b,ExtensionBookCodec.decode(ExtensionBookCodec.encode(b)));checkEq(emptySet<String>(),b.favorite(e.key.id).favorites);checkEq(emptyList<ExtensionProfile>(),b.remove("Work").profiles)},
        "m04_profiles_corruption" to {val b=ExtensionBook().favorite("a");val raw=ExtensionBookCodec.encode(b);for(v in listOf(raw+"\n",raw+"\n"+raw.substringAfter('\n'),"ICX-EXTENSIONS-2",raw+"\nE|YQ|MQ|1|1"))refusal{ExtensionBookCodec.decode(v)}},
        "m04_duplicate_ids_refused" to {val c=ExtensionChoice(ext().key,true);refusal{ExtensionProfile("Duplicate",listOf(c,c))};refusal{ExtensionPlan.prepare(listOf(c,c),listOf(ext()),2)};refusal{ExtensionPlan.prepare(listOf(c),listOf(ext(),ext()),2)}},
        "m04_profile_changed_or_missing" to {val e=ext();val c=ExtensionChoice(e.key,true);refusal{ExtensionPlan.prepare(listOf(c),emptyList(),2)};refusal{ExtensionPlan.prepare(listOf(c),listOf(e.copy(key=e.key.copy(version="2"))),2)};refusal{ExtensionPlan.prepare(listOf(c),listOf(e.copy(key=e.key.copy(signedState=0))),2)}},
        "m04_builtin_temporary_protected" to {for(e in listOf(ext().copy(builtIn=true),ext().copy(temporary=true))){check(!e.canChange(true,2));check(!e.canChange(false,2));refusal{ExtensionPlan.prepare(listOf(ExtensionChoice(e.key,true)),listOf(e),2)}}},
        "m04_native_disable_reasons_preserved" to {val e=ext();check(e.copy(disabledFlags=2).canChange(true,2));for(f in listOf(1,3,4,8,16,32,Int.MIN_VALUE))check(!e.copy(disabledFlags=f).canChange(true,2));check(!e.copy(blocklistState=2).canChange(true,2));check(!e.canChange(true,0))},
        "m04_profile_changes_only_reviewed" to {val a=ext("a",true);val b=ext("b");val c=ext("c");val plan=ExtensionPlan.prepare(listOf(ExtensionChoice(b.key,true),ExtensionChoice(a.key,false)),listOf(a,b,c),2);checkEq(listOf(ExtensionChoice(a.key,false),ExtensionChoice(b.key,true)),plan);checkEq(emptyList<ExtensionChoice>(),ExtensionPlan.prepare(listOf(ExtensionChoice(a.key,true)),listOf(a,b,c),2))},
        "m04_quick_disable_protected" to {val a=ext("a",true);checkEq(listOf(ExtensionChoice(a.key,false)),ExtensionPlan.disable(listOf(a,ext("b"),ext("c",true).copy(builtIn=true),ext("d",true).copy(temporary=true))))},
        "m04_snapshot_does_not_enroll_builtins" to {val a=ext("a");checkEq(listOf(ExtensionChoice(a.key,false)),ExtensionPlan.snapshot(listOf(a,ext("b").copy(builtIn=true))))},
        "m04_gate_serial_completion" to {val gate=ExtensionOperationGate();val t=gate.begin();refusal{gate.begin()};check(gate.current(t));check(gate.complete(t,true));check(!gate.complete(t,true));val next=gate.begin();check(next!=t);check(!gate.current(t));check(gate.complete(next,true))},
        "m04_gate_uncertain_no_replay" to {val gate=ExtensionOperationGate();val t=gate.begin();check(gate.complete(t,false));checkEq(ExtensionOperationGate.State.UNCERTAIN,gate.state);refusal{gate.begin()};check(!gate.complete(t,true))},
        "m04_private_permission_not_in_profile" to {val e=ext().copy(privateAllowed=true,permissions=mapOf("requiredOrigins" to listOf("https://private.example/*")));val b=ExtensionBook().save(ExtensionProfile("Work",ExtensionPlan.snapshot(listOf(e))));val raw=ExtensionBookCodec.encode(b);check(!raw.contains("private"));checkEq(listOf(ExtensionChoice(e.key,false)),ExtensionBookCodec.decode(raw).profiles.single().choices)},
        "m04_storage_import_no_dispatch" to {val e=ext();val before=ExtensionBook();val after=ExtensionBookCodec.decode(ExtensionBookCodec.encode(before.save(ExtensionProfile("Test",listOf(ExtensionChoice(e.key,true))))));check(!e.enabled);check(after.profiles.single().choices.single().enabled)},
        "m04_review_exact_preimage" to {val a=ext();val c=ExtensionChoice(a.key,true);val r=ExtensionReview.prepare(listOf(c),listOf(a),2)!!;check(r.before(c,a,2));for(v in listOf(a.copy(enabled=true),a.copy(privateAllowed=true),a.copy(updateDate="new"),a.copy(permissions=mapOf("requiredPermissions" to listOf("tabs"))),a.copy(blocklistState=1),a.copy(key=a.key.copy(version="2"))))check(!r.before(c,v,2))},
        "m04_verified_postimage_no_permission_drift" to {val a=ext().copy(disabledFlags=2);val c=ExtensionChoice(a.key,true);val r=ExtensionReview.prepare(listOf(c),listOf(a),2)!!;val b=a.copy(enabled=true,disabledFlags=0);check(r.after(c,b,2));for(v in listOf(b.copy(privateAllowed=true),b.copy(permissions=mapOf("optionalPermissions" to listOf("tabs"))),b.copy(updateDate="later"),b.copy(disabledFlags=4),b.copy(key=b.key.copy(signedState=0)),b.copy(enabled=false)))check(!r.after(c,v,2))},
        "m04_disable_review_and_flag_preservation" to {val a=ext(on=true);val c=ExtensionChoice(a.key,false);val r=ExtensionReview.prepare(listOf(c),listOf(a),2)!!;check(r.after(c,a.copy(enabled=false,disabledFlags=2),2));check(!r.after(c,a.copy(enabled=false,disabledFlags=6),2));checkEq(null,ExtensionReview.prepare(listOf(ExtensionChoice(a.key,true)),listOf(a),2))},
        "m04_callback_first_outcome_only" to {val l=ExtensionCallbackLatch();val hits=java.util.concurrent.atomic.AtomicInteger();val threads=(1..16).map{Thread{if(l.accept())hits.incrementAndGet()}};threads.forEach{it.start()};threads.forEach{it.join()};checkEq(1,hits.get());check(!l.accept());check(ExtensionCallbackLatch().accept())},
        "m04_update_tracking_native_observation" to {val a=ext();val t=ExtensionUpdateTracker();t.observe(listOf(a));check(!t.changed(a.key.id));t.observe(listOf(a.copy(enabled=true)));check(!t.changed(a.key.id));t.observe(listOf(a.copy(updateDate="new")));check(t.changed(a.key.id));t.observe(emptyList());check(!t.changed(a.key.id));t.observe(listOf(a));check(!t.changed(a.key.id));t.observe(listOf(a.copy(key=a.key.copy(version="2"))));check(t.changed(a.key.id));t.clear();check(!t.changed(a.key.id))},
        "m04_permission_size_bound" to {refusal{ext().copy(permissions=mapOf("requiredPermissions" to List(64){"x".repeat(4096)}))};checkEq(1,ext().copy(permissions=mapOf("requiredPermissions" to listOf("tabs"))).permissions.size)},
        "m05_config_migrate" to {val c=enabled.copy(features=setOf(Feature.WORKSPACES));val legacy=legacy7(c).substringBeforeLast('|').replaceFirst("7|","4|");checkEq(c,ConfigCodec.decode(legacy));checkEq(null,ConfigCodec.safeDecode(legacy.replace("WORKSPACES","APPEARANCE")))},
        "m05_config_roundtrip" to {val c=enabled.copy(features=setOf(Feature.APPEARANCE),appearance=AppearanceSettings(placement=ToolbarPlacement.TOP,theme=BrowserTheme.OLED,tabSwipe=AppearanceToggle.OFF));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));checkEq(null,ConfigCodec.safeDecode(ConfigCodec.encode(c)+",bad"))},
        "m05_stock_identity" to {val a=AppearanceSettings();for(k in listOf("getShouldUseBottomToolbar","getShouldUseExpandedToolbar","getGridTabView","getShouldFollowDeviceTheme","getShouldUseLightTheme","getShouldUseDarkTheme","getShouldUseOledTheme","getShowTopSitesFeature","getShowRecentTabsFeature","getShowBookmarksHomeFeature","isDynamicToolbarEnabled","isSwipeToolbarToSwitchTabsEnabled","isPullToRefreshEnabledInBrowser"))for(v in listOf(false,true))checkEq(v,a.override(k,v));checkEq("new_tab",a.override("getToolbarSimpleShortcutKey","new_tab"))},
        "m05_position_density_tray" to {val a=AppearanceSettings(placement=ToolbarPlacement.TOP,density=ToolbarDensity.EXPANDED,tray=TrayLayout.LIST);checkEq(false,a.override("getShouldUseBottomToolbar",true));checkEq(true,a.override("getShouldUseExpandedToolbar",false));checkEq(false,a.override("getGridTabView",true))},
        "m05_theme_exclusive" to {val keys=listOf("getShouldFollowDeviceTheme","getShouldUseLightTheme","getShouldUseDarkTheme","getShouldUseOledTheme");for((i,theme) in listOf(BrowserTheme.SYSTEM,BrowserTheme.LIGHT,BrowserTheme.DARK,BrowserTheme.OLED).withIndex())checkEq(keys.indices.map{it==i},keys.map{AppearanceSettings(theme=theme).override(it,true)})},
        "m05_homepage_overrides" to {val a=AppearanceSettings(shortcuts=AppearanceToggle.OFF,recentTabs=AppearanceToggle.ON,bookmarks=AppearanceToggle.OFF);checkEq(false,a.override("getShowTopSitesFeature",true));checkEq(true,a.override("getShowRecentTabsFeature",false));checkEq(false,a.override("getShowBookmarksHomeFeature",true))},
        "m05_gesture_preserves_native_gate" to {val a=AppearanceSettings(tabSwipe=AppearanceToggle.OFF,dynamicToolbar=AppearanceToggle.OFF,refreshSwipe=AppearanceToggle.OFF);for(k in listOf("isDynamicToolbarEnabled","isSwipeToolbarToSwitchTabsEnabled","isPullToRefreshEnabledInBrowser"))for(v in listOf(true,false))checkEq(false,a.override(k,v));refusal{a.copy(tabSwipe=AppearanceToggle.ON)};refusal{a.copy(traySwipe=AppearanceToggle.ON)}},
        "m05_shortcut_exact_keys" to {val a=AppearanceSettings(simpleShortcut=ToolbarShortcut.NEW_TAB,expandedShortcut=ToolbarShortcut.BACK,stripShortcut=ToolbarShortcut.NONE);checkEq("new_tab",a.override("getToolbarSimpleShortcutKey","stock"));checkEq("back",a.override("getToolbarExpandedShortcutKey","stock"));checkEq("none",a.override("getToolbarTabStripShortcutKey","stock"));refusal{a.copy(expandedShortcut=ToolbarShortcut.NONE)};refusal{a.copy(stripShortcut=ToolbarShortcut.NEW_TAB)}},
        "m05_codec_refusals" to {val raw=AppearanceCodec.encode(AppearanceSettings());checkEq(AppearanceSettings(),AppearanceCodec.decode(raw));for(v in listOf(raw+",STOCK",raw.replaceFirst("1,","2,"),raw.replaceFirst("STOCK","unknown"),"x".repeat(257)))refusal{AppearanceCodec.decode(v)}},
        "m05_menu_order_protected_slots" to {val rows=listOf("Back","Security","Share","Settings","Bookmark");checkEq(listOf("Share","Security","Back","Settings"),appearanceOrder(rows,listOf(NativeMenuItem.SHARE,NativeMenuItem.BACK),setOf(NativeMenuItem.BOOKMARK)){x->NativeMenuItem.entries.firstOrNull{it.native==x}})},
        "m05_toolbar_order_unknown_retained" to {val rows=listOf("NewTab","Unknown","Menu","TabCounter");checkEq(listOf("Menu","Unknown","TabCounter","NewTab"),appearanceOrder(rows,listOf(NativeToolbarButton.MENU,NativeToolbarButton.TABS,NativeToolbarButton.NEW_TAB)){x->NativeToolbarButton.entries.firstOrNull{it.native==x}})},
        "m05_accessible_accent" to {for(surface in listOf(0,0xffffff,0x888888,0x101010))for(rgb in listOf(0x123456,0xaaaaaa,0xffffff,0)){val accent=AppearanceColor.accessibleAccent(rgb,surface);check(AppearanceColor.contrast(accent,surface)>=4.5);check(AppearanceColor.contrast(accent,AppearanceColor.foreground(accent))>=4.5);checkEq(accent,AppearanceColor.unpack(AppearanceColor.packed(accent)))}},
        "m05_height_and_grid" to { val a=AppearanceSettings(heightExtraDp=8,tray=TrayLayout.COMPACT);checkEq(56f,a.toolbarHeight(48f));checkEq(64f,a.toolbarHeight(56f));checkEq(20f,a.toolbarHeight(20f));checkEq(1f,a.gridAspect(.75f));checkEq(1.2f,a.gridAspect(1.2f));refusal{a.copy(heightExtraDp=-4)};refusal{a.copy(heightExtraDp=3)};refusal{a.copy(heightExtraDp=20)} },
        "m05_long_press_and_immersive_settings" to { val a=AppearanceSettings(tabLongPress=AppearanceToggle.OFF,immersive=true);check(a.disablesTabLongPress(false));check(!a.disablesTabLongPress(true));checkEq(a,AppearanceCodec.decode(AppearanceCodec.encode(a)));check(!AppearanceSettings().immersive);refusal{a.copy(tabLongPress=AppearanceToggle.ON)} },
        "m05_custom_preferences_roundtrip" to {val a=AppearanceSettings(menuOrder=listOf(NativeMenuItem.DOWNLOADS,NativeMenuItem.FIND),hiddenMenu=setOf(NativeMenuItem.SHARE),toolbarOrder=listOf(NativeToolbarButton.TABS,NativeToolbarButton.MENU),palette=NativePalette.CUSTOM,accent="#123ABC",fontPercent=125);checkEq(a,AppearanceCodec.decode(AppearanceCodec.encode(a)));refusal{a.copy(menuOrder=listOf(NativeMenuItem.FIND,NativeMenuItem.FIND))};refusal{a.copy(fontPercent=201)};refusal{a.copy(accent="#FFFFFF00")}},
        "m09_typed_registry" to {val f=GeckoKey.FONT_SCALE;check(f.admits(GeckoValue.Font(false,2f),true));refusal{GeckoProfile("bad",mapOf(f to GeckoValue.Font(true,1f)))};refusal{GeckoProfile("bad",mapOf(GeckoKey.SCROLL_FACTOR to GeckoValue.Flag(true)))};refusal{GeckoProfile("bad",mapOf(GeckoKey.EXTENSION_PROCESS to GeckoValue.Flag(false)))};refusal{GeckoProfile("bad",mapOf(GeckoKey.USER_AGENT to GeckoValue.Choice("VR")))}},
        "m09_profiles_roundtrip" to {val a=GeckoConfiguration().edit(GeckoKey.VIEWPORT,GeckoValue.Choice("DESKTOP")).add("Reading").edit(GeckoKey.FONT_SCALE,GeckoValue.Font(false,1.5f));checkEq(a,GeckoCodec.decode(GeckoCodec.encode(a)));checkEq(a,GeckoCodec.import(GeckoCodec.export(a.copy(debugUntil=800000))));checkEq("Default",a.remove().selected);check(a.reset().current.values.isEmpty());refusal{a.add("Default")};refusal{GeckoCodec.decode(GeckoCodec.encode(a)+"#junk")}},
        "m09_debug_expiration" to {val c=GeckoConfiguration(debugUntil=700000);check(GeckoKey.REMOTE_DEBUG !in c.requested(99999));check(GeckoKey.REMOTE_DEBUG in c.requested(100000));check(GeckoKey.REMOTE_DEBUG !in c.requested(700000));refusal{GeckoProfile("bad",mapOf(GeckoKey.REMOTE_DEBUG to GeckoValue.Flag(true)))};refusal{GeckoCodec.import("ICX-M09/1\n"+GeckoCodec.encode(c))}},
        "m09_schema8_and_pause" to {val c=Config(enabled=true,safeMode=false,features=setOf(Feature.GECKO,Feature.DIAGNOSTICS),gecko=GeckoConfiguration(debugUntil=500000),performance=PerformanceSettings(true,30));checkEq(c,ConfigCodec.decode(ConfigCodec.encode(c)));val p=c.edit(pausedFeatures=setOf(Feature.GECKO));check(!p.allows(Feature.GECKO)&&p.allows(Feature.DIAGNOSTICS));checkEq(0L,p.gecko.debugUntil);check(p.edit(features=setOf(Feature.DIAGNOSTICS)).pausedFeatures.isEmpty());checkEq(null,ConfigCodec.safeDecode(legacy7(c)));checkEq(GeckoConfiguration(),ConfigCodec.decode(legacy7(enabled)).gecko)},
        "m09_lease_apply_restore" to {val p=GeckoFixture();val l=GeckoLease(p);val k=GeckoKey.FONT_INFLATION;val wanted=mapOf(k to GeckoValue.Flag(true));val r=l.reconcile(wanted,1).getValue(k);checkEq(GeckoState.APPLIED,r.state);checkEq(GeckoValue.Flag(false),r.stock);checkEq(GeckoValue.Flag(true),r.effective);l.reconcile(wanted,1);checkEq(1,p.writes);check(l.owns(k));checkEq(GeckoState.STOCK,l.reconcile(emptyMap(),2).getValue(k).state);checkEq(GeckoValue.Flag(false),p.values[k]);check(!l.pendingRestoration())},
        "m09_lease_stock_drift" to {val p=GeckoFixture();val k=GeckoKey.FONT_INFLATION;val l=GeckoLease(p);val wanted=mapOf(k to GeckoValue.Flag(false));checkEq(GeckoState.MATCHES_STOCK,l.reconcile(wanted,1).getValue(k).state);p.values[k]=GeckoValue.Flag(true);checkEq(GeckoState.CONFLICT,l.reconcile(wanted,1).getValue(k).state);checkEq(0,p.writes);checkEq(GeckoState.APPLIED,l.reconcile(wanted,2).getValue(k).state)},
        "m09_lease_external_change" to {val p=GeckoFixture();val k=GeckoKey.FONT_SCALE;val l=GeckoLease(p);val wanted=mapOf(k to GeckoValue.Font(false,2f));l.reconcile(wanted,1);p.values[k]=GeckoValue.Font(false,1.3f);checkEq(GeckoState.CONFLICT,l.reconcile(wanted,1).getValue(k).state);l.reconcile(emptyMap(),2);checkEq(GeckoValue.Font(false,1.3f),p.values[k]);checkEq(1,p.writes)},
        "m09_partial_setter_rollback" to {val p=GeckoFixture();val k=GeckoKey.FONT_INFLATION;val l=GeckoLease(p);p.fail=true;val wanted=mapOf(k to GeckoValue.Flag(true));checkEq(GeckoState.REFUSED,l.reconcile(wanted,1).getValue(k).state);checkEq(GeckoValue.Flag(false),p.values[k]);l.reconcile(wanted,1);checkEq(2,p.writes);p.failRestore=true;checkEq(GeckoState.RESTORE_FAILED,l.reconcile(wanted,2).getValue(k).state);check(l.pendingRestoration());p.failRestore=false;l.reconcile(emptyMap(),3);check(!l.pendingRestoration())},
        "m09_unavailable_and_scope" to {val p=GeckoFixture();val l=GeckoLease(p);checkEq(GeckoState.UNAVAILABLE,l.reconcile(mapOf(GeckoKey.ACCESSIBILITY to GeckoValue.Flag(true)),1).getValue(GeckoKey.ACCESSIBILITY).state);checkEq(0,p.writes);refusal{l.reconcile(mapOf(GeckoKey.VIEWPORT to GeckoValue.Choice("DESKTOP")),1)};p.live=false;check(l.reconcile(emptyMap(),2).isEmpty())},
        "m09_debug_release" to {val p=GeckoFixture();val l=GeckoLease(p);val g=GeckoConfiguration(debugUntil=600010);l.reconcile(g.requested(10),1);check(l.owns(GeckoKey.REMOTE_DEBUG));l.reconcile(g.requested(600010),1);checkEq(GeckoValue.Flag(false),p.values[GeckoKey.REMOTE_DEBUG]);check(!l.owns(GeckoKey.REMOTE_DEBUG))},
        "m10_pressure_boundaries" to {val a=wt("old",last=1);val b=wt("new",last=290000);val selected=wt("selected",selected=true,last=1);val busy=wt("busy",busy=true,last=1);val private=wt("private",secret=true,last=1);val unknown=wt("unknown",last=1);val book=book(a,b,selected,busy);checkEq(a,PressurePolicy.candidate(book,listOf(a,b,selected,busy,private,unknown),400000,5));checkEq(null,PressurePolicy.candidate(book,listOf(b,selected,busy,private,unknown),400000,5));check(!PressurePolicy.isPressure(20));check(PressurePolicy.isPressure(80));check(!PressurePolicy.canRequest(100,60099));check(PressurePolicy.canRequest(100,60100))},
        "m10_pressure_pinned_and_suspended" to {val a=wt("pinned",last=1);val b=wt("suspended",suspended=true,last=1);val book=book(a,b);val pinned=book.copy(members=book.members.map{if(it.key==a.key)it.copy(pinned=true)else it});checkEq(null,PressurePolicy.candidate(pinned,listOf(a,b),600001,5));refusal{PerformanceSettings(true,4)};refusal{PressureResult(0,false,true)}},
        "m10_report_sanitized" to {val meter=DiagnosticMeter();meter.event("MEDIA_private=https://example.org?token=secret");meter.duration(DiagnosticArea.MEDIA,100);meter.duration(DiagnosticArea.MEDIA,200);val counts=meter.snapshot();checkEq(DiagnosticCount(1,2,300,200),counts[DiagnosticArea.MEDIA]);val r=AdvancedReport(2,100,mapOf(GeckoKey.FONT_SCALE to GeckoReading(GeckoValue.Font(true,1f),GeckoValue.Font(false,1.2f),GeckoValue.Font(false,1.2f),GeckoState.APPLIED)),PerformanceSample(1,2,3,4),counts);val raw=AdvancedReportCodec.encode(r);check(!raw.contains("secret")&&!raw.contains("https"));checkEq(r,AdvancedReportCodec.decode(raw));refusal{AdvancedReportCodec.decode(raw+"#bad")};refusal{PerformanceSample(suspendRequests=1,suspendObserved=2)};meter.clear();checkEq(0L,meter.snapshot().getValue(DiagnosticArea.MEDIA).events)},
        "m10_independent_quarantine" to {val f=Fixture();val c=Config(enabled=true,safeMode=false,features=setOf(Feature.GECKO,Feature.DIAGNOSTICS));f.registry.reconcile(c);checkEq(setOf(Feature.GECKO,Feature.DIAGNOSTICS),f.installed.toSet());f.registry.reconcile(c.edit(pausedFeatures=setOf(Feature.GECKO)));checkEq(listOf(Feature.GECKO),f.removed);check(f.registry.activeConfig(Feature.DIAGNOSTICS)!=null)},
        "ux01_navigation_complete" to {
            val all=SettingsNavigation.sections(true)
            checkEq(listOf("overview","activation","features","app-links","transfers","appearance","media","advanced","recovery"),all.map{it.id})
            checkEq(all.size,all.map{it.label}.distinct().size)
            checkEq(listOf(SettingsSection.OVERVIEW,SettingsSection.ACTIVATION,SettingsSection.FEATURES,SettingsSection.RECOVERY),SettingsNavigation.sections(false))
        },
        "ux01_navigation_offsets" to {
            val offsets=mapOf(SettingsSection.OVERVIEW to -5,SettingsSection.MEDIA to 250,SettingsSection.RECOVERY to 1200)
            checkEq(0,SettingsNavigation.targetOffset(SettingsSection.OVERVIEW,true,offsets,900))
            checkEq(250,SettingsNavigation.targetOffset(SettingsSection.MEDIA,true,offsets,900))
            checkEq(900,SettingsNavigation.targetOffset(SettingsSection.RECOVERY,true,offsets,900))
            checkEq(0,SettingsNavigation.targetOffset(SettingsSection.RECOVERY,true,offsets,0))
            checkEq(null,SettingsNavigation.targetOffset(SettingsSection.MEDIA,false,offsets,900))
            checkEq(null,SettingsNavigation.targetOffset(SettingsSection.APPEARANCE,true,offsets,900))
            refusal{SettingsNavigation.targetOffset(SettingsSection.OVERVIEW,true,offsets,-1)}
        },
        "ux01_connection_states" to {
            checkEq(ConnectionPresentation.CONNECTED,ConnectionPresentation.from(true,true))
            checkEq(ConnectionPresentation.INVALID_CONFIGURATION,ConnectionPresentation.from(true,false))
            checkEq(ConnectionPresentation.DISCONNECTED,ConnectionPresentation.from(false,false))
            checkEq(ConnectionPresentation.DISCONNECTED,ConnectionPresentation.from(false,true))
            check(ConnectionPresentation.entries.none{it.title.contains("active",true)})
        },
        "ux01_accessible_metrics" to {
            checkEq(listOf(4,8,12,16,20,24,48),listOf(UiMetrics.SMALL,UiMetrics.COMPACT,UiMetrics.CORNER,UiMetrics.CONTENT,UiMetrics.PAGE,UiMetrics.SECTION,UiMetrics.TOUCH))
            check(UiMetrics.TOUCH>=48)
        },
        "ux03_search_complete" to {
            val all = CompanionPresentation.search("", true)
            checkEq(SettingsNavigation.sections(true).drop(1), all.map { it.section })
            checkEq(all.size, all.map { it.section }.distinct().size)
            checkEq(listOf(SettingsSection.ACTIVATION, SettingsSection.FEATURES, SettingsSection.RECOVERY), CompanionPresentation.search("", false).map { it.section })
        },
        "ux03_search_keywords" to {
            checkEq(listOf(SettingsSection.TRANSFERS), CompanionPresentation.search("  TERMUX  QUEUE ", true).map { it.section })
            checkEq(listOf(SettingsSection.ADVANCED), CompanionPresentation.search("gecko compatibility", true).map { it.section })
            checkEq(emptyList<CompanionPresentation.Destination>(), CompanionPresentation.search("gecko compatibility", false))
            checkEq(emptyList<CompanionPresentation.Destination>(), CompanionPresentation.search("unmatchable", true))
        },
        "ux03_route_invalidated" to {
            for (section in SettingsSection.entries) {
                checkEq(section, CompanionPresentation.route(section.id, true))
                checkEq(if (section.requiresConfiguration) SettingsSection.OVERVIEW else section, CompanionPresentation.route(section.id, false))
            }
            checkEq(SettingsSection.OVERVIEW, CompanionPresentation.route("unknown", true))
            checkEq(SettingsSection.OVERVIEW, CompanionPresentation.route(null, true))
        },
        "ux03_feature_routes" to {
            checkEq(SettingsSection.APP_LINKS, CompanionPresentation.destination(Feature.APP_LINKS))
            checkEq(SettingsSection.TRANSFERS, CompanionPresentation.destination(Feature.URL_ROUTING))
            checkEq(SettingsSection.TRANSFERS, CompanionPresentation.destination(Feature.DOWNLOADS))
            checkEq(SettingsSection.APPEARANCE, CompanionPresentation.destination(Feature.APPEARANCE))
            checkEq(SettingsSection.MEDIA, CompanionPresentation.destination(Feature.MEDIA))
            checkEq(SettingsSection.ADVANCED, CompanionPresentation.destination(Feature.WORKSPACES))
            checkEq(SettingsSection.ADVANCED, CompanionPresentation.destination(Feature.EXTENSIONS))
            check(Feature.entries.all { CompanionPresentation.destination(it) in SettingsNavigation.sections(true) })
        },
        "ux03_stored_status" to {
            val f = Feature.MEDIA; val selected = Config(features=setOf(f)); val state = CompanionPresentation.StoredState.entries
            checkEq(state[0], CompanionPresentation.storedState(null, f))
            checkEq(CompanionPresentation.StoredState.OFF, CompanionPresentation.storedState(Config(), f))
            checkEq(CompanionPresentation.StoredState.SAFE_MODE, CompanionPresentation.storedState(selected, f))
            checkEq(CompanionPresentation.StoredState.DISABLED, CompanionPresentation.storedState(selected.copy(safeMode=false), f))
            checkEq(CompanionPresentation.StoredState.REQUESTED, CompanionPresentation.storedState(selected.copy(safeMode=false, enabled=true), f))
            checkEq(CompanionPresentation.StoredState.PAUSED, CompanionPresentation.storedState(selected.copy(pausedFeatures=setOf(f)), f))
        },
        "ux03_runtime_report" to {
            val c = Config(revision=4); val f = Feature.MEDIA
            val report = mapOf("revision" to 4L, "received" to 1L, f.name to "ACTIVE")
            checkEq(HookStatus.ACTIVE, CompanionPresentation.runtimeState(c, f, report))
            checkEq(null, CompanionPresentation.runtimeState(c.edit(), f, report))
            checkEq(null, CompanionPresentation.runtimeState(null, f, report))
            checkEq(null, CompanionPresentation.runtimeState(c, f, report + (f.name to "private text")))
            checkEq(null, CompanionPresentation.runtimeState(c, f, report - "received"))
            checkEq(null, CompanionPresentation.runtimeState(c, f, report + ("received" to -1L)))
            check(CompanionPresentation.runtimeLabel(HookStatus.ACTIVE).startsWith("Last browser report:"))
        },
        "ux02_disabled_config_read" to {
            val c=Config(revision=7, enabled=false, safeMode=true)
            checkEq(NativeSettingsResult(NativeSettingsStatus.READY, NativeSettingsSnapshot.from(c)), NativeSettingsTransactions.read{c})
            checkEq(NativeSettingsStatus.UNAVAILABLE, NativeSettingsTransactions.read{null}.status)
            checkEq(NativeSettingsStatus.UNAVAILABLE, NativeSettingsTransactions.read{error("disconnected")}.status)
        },
        "ux02_write_readback" to {
            var c=Config(revision=7, enabled=false, safeMode=true, features=setOf(Feature.MEDIA,Feature.APP_LINKS),pausedFeatures=setOf(Feature.MEDIA))
            val before=c;var writes=0
            val edit=NativeSettingsEdit(7,true,false,setOf(Feature.MEDIA,Feature.WORKSPACES))
            val result=NativeSettingsTransactions.apply(edit,{c}){writes++;c=it;true}
            checkEq(NativeSettingsStatus.APPLIED,result.status);checkEq(1,writes);checkEq(8L,c.revision)
            checkEq(before.links,c.links);checkEq(before.b03,c.b03);checkEq(before.appearance,c.appearance);checkEq(before.gecko,c.gecko);checkEq(before.performance,c.performance);checkEq(before.recoveryEpoch,c.recoveryEpoch);checkEq(setOf(Feature.MEDIA),c.pausedFeatures)
            checkEq(result,NativeSettingsTransactions.validateResponse(edit,NativeSettingsSnapshot.from(before),result))
        },
        "ux02_stale_and_unchanged_never_write" to {
            val c=Config(revision=8);var writes=0
            val stale=NativeSettingsEdit(7,true,false,setOf(Feature.MEDIA))
            val result=NativeSettingsTransactions.apply(stale,{c}){writes++;true}
            checkEq(NativeSettingsStatus.STALE,result.status);checkEq(NativeSettingsSnapshot.from(c),result.snapshot);checkEq(0,writes)
            val unchanged=NativeSettingsEdit(8,false,true,emptySet())
            checkEq(NativeSettingsStatus.UNCHANGED,NativeSettingsTransactions.apply(unchanged,{c}){writes++;true}.status);checkEq(0,writes)
            checkEq(NativeSettingsStatus.UNAVAILABLE,NativeSettingsTransactions.apply(unchanged,{null}){writes++;true}.status);checkEq(0,writes)
        },
        "ux02_uncertain_write_never_retries" to {
            val c=Config(revision=8);val edit=NativeSettingsEdit(8,true,false,setOf(Feature.MEDIA));var writes=0
            checkEq(NativeSettingsStatus.UNCERTAIN,NativeSettingsTransactions.apply(edit,{c}){writes++;false}.status);checkEq(1,writes)
            checkEq(NativeSettingsStatus.UNCERTAIN,NativeSettingsTransactions.apply(edit,{c}){writes++;true}.status);checkEq(2,writes)
            checkEq(NativeSettingsStatus.UNCERTAIN,NativeSettingsTransactions.apply(edit,{c}){writes++;error("write result lost")}.status);checkEq(3,writes)
            val limit=Config(revision=Long.MAX_VALUE-1);checkEq(NativeSettingsStatus.REFUSED,NativeSettingsTransactions.apply(NativeSettingsEdit(limit.revision,true,false,emptySet()),{limit}){writes++;true}.status);checkEq(3,writes)
        },
        "ux02_wire_feature_roster" to {
            val flags=setOf(Feature.APP_LINKS,Feature.MEDIA);checkEq(flags,NativeSettingsProtocol.decodeFeatures(NativeSettingsProtocol.encodeFeatures(flags)))
            checkEq(emptySet<Feature>(),NativeSettingsProtocol.decodeFeatures(""))
            for(raw in listOf("MEDIA,APP_LINKS","MEDIA,MEDIA","MEDIA,","UNKNOWN","x".repeat(513)))refusal{NativeSettingsProtocol.decodeFeatures(raw)}
            refusal{NativeSettingsEdit(-1,true,false,emptySet())};refusal{NativeSettingsSnapshot(0,false,true,emptySet(),flags)}
            refusal{NativeSettingsResult(NativeSettingsStatus.APPLIED,null)}
        },
        "ux02_readback_mismatch_is_uncertain" to {
            val c=Config(revision=8, features=setOf(Feature.MEDIA),pausedFeatures=setOf(Feature.MEDIA));val before=NativeSettingsSnapshot.from(c)
            val edit=NativeSettingsEdit(8,true,false,setOf(Feature.MEDIA))
            val good=NativeSettingsSnapshot(9,true,false,setOf(Feature.MEDIA),setOf(Feature.MEDIA))
            for(bad in listOf(good.copy(revision=8),good.copy(enabled=false),good.copy(paused=emptySet())))checkEq(NativeSettingsStatus.UNCERTAIN,NativeSettingsTransactions.validateResponse(edit,before,NativeSettingsResult(NativeSettingsStatus.APPLIED,bad)).status)
            checkEq(NativeSettingsStatus.UNCERTAIN,NativeSettingsTransactions.validateResponse(edit,before,NativeSettingsResult(NativeSettingsStatus.STALE,before)).status)
            checkEq(NativeSettingsStatus.APPLIED,NativeSettingsTransactions.validateResponse(edit,before,NativeSettingsResult(NativeSettingsStatus.APPLIED,good)).status)
        },
        "ux04_workspace_group_rows" to {
            val a=wt("a");val b=wt("b",url="https://other.org/");val bk=book(a,b).pin(setOf(a.key),true)
            val view=ManagerPresentation.workspaces(bk,listOf(a,b),null,"",WorkspaceSort.RECENT,false,emptySet(),0,emptySet())
            checkEq(listOf("inbox","work"),view.sections.map{it.id});checkEq(listOf(b),view.sections[0].rows);checkEq(listOf(a),view.sections[1].rows);checkEq(GroupColor.GREEN,view.sections[1].color)
        },
        "ux04_workspace_collapse_keeps_selection" to {
            val a=wt("a");val b=wt("b",url="https://other.org/");val bk=book(a,b)
            val view=ManagerPresentation.workspaces(bk,listOf(a,b),null,"",WorkspaceSort.TITLE,false,setOf("work"),0,setOf(a.key,b.key))
            checkEq(2,view.matching.size);checkEq(1,view.hiddenSelected);checkEq(1,view.sections[1].count);check(!view.sections[1].expanded);check(view.sections[1].rows.isEmpty())
        },
        "ux04_workspace_page_bounds" to {
            val tabs=(0..89).map{wt("tab$it",last=it.toLong())};val bk=book(*tabs.toTypedArray());val selected=setOf(tabs.first().key)
            val pages=(0..2).map{ManagerPresentation.workspaces(bk,tabs,null,"",WorkspaceSort.RECENT,false,emptySet(),it,selected)}
            checkEq(listOf(40,40,10),pages.map{v->v.sections.sumOf{it.rows.size}});checkEq(90,pages.flatMap{v->v.sections.flatMap{it.rows}}.map{it.key}.distinct().size)
            checkEq(1,pages.first().hiddenSelected);checkEq(0,pages.last().hiddenSelected);checkEq(2,ManagerPresentation.workspaces(bk,tabs,null,"",WorkspaceSort.RECENT,false,emptySet(),99,selected).page)
        },
        "ux04_workspace_private_filter" to {
            val a=wt("a",secret=true);val b=wt("b");val c=wt("c",secret=true,regular=false);val tabs=listOf(a,b,c)
            val bk=WorkspaceBook.privateSession().reconcile(tabs,true)
            val view=ManagerPresentation.workspaces(bk,tabs,null,"",WorkspaceSort.RECENT,false,emptySet(),0,setOf(b.key,c.key))
            checkEq(listOf(a.key),view.matching);checkEq(0,view.hiddenSelected);checkEq("Private",view.sections.single().name)
        },
        "ux04_workspace_unassigned_visible" to {
            val a=wt("a");val b=wt("b",url="https://other.org/");val bk=book(a)
            val view=ManagerPresentation.workspaces(bk,listOf(a,b),null,"",WorkspaceSort.RECENT,false,emptySet(),0,emptySet())
            checkEq(listOf(b),view.sections.single{it.id==ManagerPresentation.UNASSIGNED}.rows)
            checkEq(listOf(a.key),ManagerPresentation.workspaces(bk,listOf(a,b),"work","",WorkspaceSort.RECENT,false,emptySet(),0,setOf(b.key)).matching)
        },
        "ux04_workspace_search_duplicates" to {
            val a=wt("a",title="Read ME");val b=wt("b",title="read me too");val c=wt("c",url="https://other.org/");val bk=book(a,b,c).pin(setOf(b.key),true)
            val view=ManagerPresentation.workspaces(bk,listOf(a,b,c),null,"READ ME",WorkspaceSort.TITLE,true,emptySet(),0,emptySet())
            checkEq(listOf(b.key,a.key),view.matching);checkEq(listOf(b,a),view.sections.single{it.id=="work"}.rows)
        },
        "ux04_workspace_stale_selection" to {
            val a=wt("a",created=2);val bk=book(a)
            val view=ManagerPresentation.workspaces(bk,listOf(a),null,"",WorkspaceSort.RECENT,false,setOf("work"),0,setOf(TabKey("a",1),a.key))
            checkEq(1,view.hiddenSelected);checkEq(1,view.pages);check(view.sections.all{it.rows.isEmpty()})
        },
        "ux04_extension_filter_and_search" to {
            val a=ext("alpha",true);val b=ext("beta");val c=ext("gamma",true).copy(builtIn=true);val live=listOf(a,b,c);val bk=ExtensionBook(favorites=setOf("gamma","beta"))
            checkEq(listOf(c),ManagerPresentation.extensions(live,bk,"GAM",true,ManagerPresentation.ExtensionFilter.ENABLED,0).entries)
            checkEq(listOf(b),ManagerPresentation.extensions(live,bk,"",false,ManagerPresentation.ExtensionFilter.DISABLED,0).entries)
            checkEq(listOf(c),ManagerPresentation.extensions(live,bk,"",false,ManagerPresentation.ExtensionFilter.PROTECTED,0).entries)
        },
        "ux04_extension_pagination_and_favorites" to {
            val live=(0..44).map{ext("addon$it")};val bk=ExtensionBook(favorites=setOf("addon44"))
            val pages=(0..2).map{ManagerPresentation.extensions(live,bk,"",false,ManagerPresentation.ExtensionFilter.ALL,it)}
            checkEq(listOf(20,20,5),pages.map{it.entries.size});checkEq("addon44",pages.first().entries.first().key.id);checkEq(45,pages.flatMap{it.entries}.map{it.key}.distinct().size)
            checkEq(0,ManagerPresentation.extensions(live,bk,"nonexistent",false,ManagerPresentation.ExtensionFilter.ALL,100).page)
        },
        "ux04_extension_profile_exact_state" to {
            val a=ext("a",true);val p=ExtensionProfile("Reading",listOf(ExtensionChoice(a.key,true)))
            checkEq(ManagerPresentation.ProfileState.MATCHES,ManagerPresentation.profileState(p,listOf(a,ext("b"))))
            checkEq(ManagerPresentation.ProfileState.CHANGES,ManagerPresentation.profileState(p,listOf(a.copy(enabled=false))))
            for(live in listOf(emptyList(),listOf(a.copy(key=a.key.copy(version="2"))),listOf(a.copy(key=a.key.copy(signedState=2))),listOf(a.copy(temporary=true))))checkEq(ManagerPresentation.ProfileState.STALE,ManagerPresentation.profileState(p,live))
        },
        "ux04_swipe_threshold" to {
            check(ManagerPresentation.horizontalSwipe(60f,4f,56f));check(ManagerPresentation.horizontalSwipe(-60f,4f,56f))
            for((dx,dy) in listOf(10f to 0f,60f to 40f,0f to 100f,Float.NaN to 0f,Float.POSITIVE_INFINITY to 0f))check(!ManagerPresentation.horizontalSwipe(dx,dy,56f))
            check(!ManagerPresentation.horizontalSwipe(60f,0f,0f))
        },
        "m02_route_expiry" to {val key=wt().key;val gate=WorkspaceRouteGate();val store=Any();gate.arm(key,store,publicUrl,100);check(!gate.consume(key,store,publicUrl,10101));gate.arm(key,store,publicUrl,10102);refusal{gate.arm(key,store,publicUrl,10103)};gate.clear();check(!gate.consume(key,store,publicUrl,10104))}
    )
    @JvmStatic fun main(args: Array<String>) {
        val names=if(args.isEmpty()) cases.keys.toList() else args.toList(); require(names.isNotEmpty() && names.distinct().size==names.size)
        for (name in names) { cases.getValue(name).invoke();println("PASS $name") }
        println("${names.size} actual foundation cases passed")
    }
}
