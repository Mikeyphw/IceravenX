package io.github.mikeyphw.iceravenx.foundation

import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.security.MessageDigest

object TargetProfile {
    const val PACKAGE = "io.github.forkmaintainers.iceraven"
    const val VERSION = "iceraven-2.52.0"
    const val VERSION_CODE = 2016193010L
    const val SHA256 = "b04d16444a53435652ed34f60c6824fe6a68f77ee532e7817fd416b5460c7d17"
    const val SIGNER = "79137cd3f502fd9df9b0bb6a97d518fa28345f03fff0cefa409f689abb39e214"
    const val SOURCE_REVISION = "bf611e46c81a823e04671ab8237a4939023d0fb9"
    fun allowsProcess(pkg: String, process: String, first: Boolean, system: Boolean) =
        !system && first && pkg == PACKAGE && process == PACKAGE
    fun allowsArtifact(digest: String, hasSplits: Boolean) = !hasSplits && digest == SHA256
}
fun sha256(file: File): String = file.inputStream().buffered().use { input ->
    val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024)
    while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    md.digest().hex()
}
fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
fun Class<*>.dexType(): String = when {
    isArray -> name.replace('.', '/')
    isPrimitive -> when (name) { "void"->"V"; "boolean"->"Z"; "byte"->"B"; "char"->"C"; "short"->"S"; "int"->"I"; "long"->"J"; "float"->"F"; "double"->"D"; else->error("primitive") }
    else -> "L${name.replace('.', '/')};"
}
fun Method.dexSignature() = declaringClass.dexType() + "->" + name + "(" + parameterTypes.joinToString("") { it.dexType() } + ")" + returnType.dexType()

data class MethodSpec(val owner: String, val name: String, val parameters: List<String>, val result: String, val descriptor: String, val flags: Int) {
    private fun type(n: String, loader: ClassLoader): Class<*> = when(n) {
        "void" -> Void.TYPE; "int" -> Integer.TYPE; "boolean" -> java.lang.Boolean.TYPE
        else -> Class.forName(n, false, loader)
    }
    fun accepts(method: Method): Boolean = method.dexSignature() == descriptor &&
        !Modifier.isAbstract(method.modifiers) && !Modifier.isNative(method.modifiers) &&
        (method.modifiers and (Modifier.PUBLIC or Modifier.PROTECTED or Modifier.PRIVATE or Modifier.STATIC or Modifier.FINAL)) ==
        (flags and (Modifier.PUBLIC or Modifier.PROTECTED or Modifier.PRIVATE or Modifier.STATIC or Modifier.FINAL))
    fun named(loader: ClassLoader): Method? = try {
        val clazz = Class.forName(owner, false, loader)
        clazz.getDeclaredMethod(name, *parameters.map { type(it, loader) }.toTypedArray()).takeIf { it.returnType == type(result, loader) && accepts(it) }
    } catch (_: ReflectiveOperationException) { null } catch (_: LinkageError) { null }
}
object HookSpecs {
    val application = MethodSpec("org.mozilla.fenix.FenixApplication", "onCreate", emptyList(), "void",
        "Lorg/mozilla/fenix/FenixApplication;->onCreate()V", 17)
    val lifecycle = MethodSpec("org.mozilla.fenix.HomeActivity", "onResume", emptyList(), "void",
        "Lorg/mozilla/fenix/HomeActivity;->onResume()V", 1)
    val reload = MethodSpec("org.mozilla.geckoview.GeckoSession", "reload", emptyList(), "void",
        "Lorg/mozilla/geckoview/GeckoSession;->reload()V", 1)
    val appLinks = MethodSpec("mozilla.components.feature.app.links.AppLinksInterceptor", "onLoadRequest",
        listOf("mozilla.components.concept.engine.EngineSession", "java.lang.String", "java.lang.String", "boolean", "boolean", "boolean", "boolean", "boolean"),
        "mozilla.components.concept.engine.request.RequestInterceptor\$InterceptionResponse",
        "Lmozilla/components/feature/app/links/AppLinksInterceptor;->onLoadRequest(Lmozilla/components/concept/engine/EngineSession;Ljava/lang/String;Ljava/lang/String;ZZZZZ)Lmozilla/components/concept/engine/request/RequestInterceptor\$InterceptionResponse;", 17)
    val manualLinks = MethodSpec("mozilla.components.feature.contextmenu.ContextMenuCandidate\$Companion\$\$ExternalSyntheticLambda44", "invoke",
        listOf("java.lang.Object", "java.lang.Object"), "java.lang.Object",
        "Lmozilla/components/feature/contextmenu/ContextMenuCandidate\$Companion\$\$ExternalSyntheticLambda44;->invoke(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", 17)
    val contextMenu = MethodSpec("mozilla.components.feature.contextmenu.ContextMenuFeature", "start", emptyList(), "void",
        "Lmozilla/components/feature/contextmenu/ContextMenuFeature;->start()V",17)
    val pageMenu = MethodSpec("org.mozilla.fenix.browser.applinks.OpenInAppMenuItemProvider", "onEvent",
        listOf("mozilla.components.compose.menu.store.MenuEvent","org.mozilla.fenix.components.menu.DefaultMenuHost"),"void",
        "Lorg/mozilla/fenix/browser/applinks/OpenInAppMenuItemProvider;->onEvent(Lmozilla/components/compose/menu/store/MenuEvent;Lorg/mozilla/fenix/components/menu/DefaultMenuHost;)V",17)
    val download = MethodSpec("mozilla.components.feature.downloads.DownloadsFeature", "processDownload\$feature_downloads",
        listOf("mozilla.components.browser.state.state.SessionState", "mozilla.components.browser.state.state.content.DownloadState"), "void",
        "Lmozilla/components/feature/downloads/DownloadsFeature;->processDownload\$feature_downloads(Lmozilla/components/browser/state/state/SessionState;Lmozilla/components/browser/state/state/content/DownloadState;)V",17)
    val workspaceDispatch = MethodSpec("mozilla.components.lib.state.Store", "dispatch", listOf("mozilla.components.lib.state.Action"), "void",
        "Lmozilla/components/lib/state/Store;->dispatch(Lmozilla/components/lib/state/Action;)V",17)
    val workspaceTrayResume = MethodSpec("org.mozilla.fenix.tabstray.ui.TabManagementFragment", "onResume", emptyList(), "void",
        "Lorg/mozilla/fenix/tabstray/ui/TabManagementFragment;->onResume()V",17)
    val workspaceTrayDestroy = MethodSpec("org.mozilla.fenix.tabstray.ui.TabManagementFragment", "onDestroyView", emptyList(), "void",
        "Lorg/mozilla/fenix/tabstray/ui/TabManagementFragment;->onDestroyView()V",17)
    fun forFeature(feature: Feature) = when(feature) { Feature.LIFECYCLE -> lifecycle; Feature.RELOAD -> reload; Feature.APP_LINKS, Feature.URL_ROUTING -> appLinks; Feature.DOWNLOADS -> download; Feature.WORKSPACES -> workspaceDispatch }
}
