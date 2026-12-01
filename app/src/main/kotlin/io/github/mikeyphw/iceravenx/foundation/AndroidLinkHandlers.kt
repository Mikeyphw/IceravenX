package io.github.mikeyphw.iceravenx.foundation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.security.MessageDigest

/** Only currently enabled, exported, permission-free, browsable handlers for the exact web URL. */
data class AndroidLinkHandler(val identity: LinkApp, val component: ComponentName, val label: String)
object AndroidLinkHandlers {
    @Suppress("DEPRECATION")
    fun identity(pm: PackageManager, pkg: String): LinkApp? = try {
        val info = pm.getPackageInfo(pkg, if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        if (signatures.isNullOrEmpty()) null else {
            val hashes = signatures.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).hex() }.distinct().sorted()
            val hash = if (hashes.size == 1) hashes.single() else MessageDigest.getInstance("SHA-256").digest(hashes.joinToString(":").toByteArray(Charsets.UTF_8)).hex()
            LinkApp(pkg, hash)
        }
    } catch (_: Exception) { null }
    fun intent(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    @Suppress("DEPRECATION")
    fun discover(context: Context, url: String): List<AndroidLinkHandler> {
        if (WebTarget.parse(url) == null) return emptyList()
        val pm = context.packageManager
        val browsers = listOf("https://example.invalid/", "http://example.invalid/").flatMap { sample ->
            pm.queryIntentActivities(intent(sample), PackageManager.MATCH_DEFAULT_ONLY).mapNotNull { it.activityInfo?.packageName }
        }.toSet() + setOf(TargetProfile.PACKAGE, context.packageName, "android", "io.github.mikeyphw.iceravenx")
        val rows = pm.queryIntentActivities(intent(url), PackageManager.MATCH_DEFAULT_ONLY)
        if (rows.size > 512) return emptyList()
        return rows.mapNotNull { info ->
            val a = info.activityInfo ?: return@mapNotNull null
            if (a.packageName in browsers || !a.exported || !a.enabled || a.applicationInfo?.enabled != true || a.permission != null) return@mapNotNull null
            val id = identity(pm, a.packageName) ?: return@mapNotNull null
            val label = info.loadLabel(pm).toString().filterNot { it.isISOControl() }.take(80).ifBlank { a.packageName }
            AndroidLinkHandler(id, ComponentName(a.packageName,a.name),label)
        }.distinctBy { it.component }.sortedWith(compareBy<AndroidLinkHandler> { it.identity.pkg }.thenBy { it.component.className })
    }
    @Suppress("DEPRECATION")
    fun default(context: Context, url: String, handlers: List<AndroidLinkHandler>): LinkApp? {
        val a = context.packageManager.resolveActivity(intent(url), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return null
        return handlers.firstOrNull { it.component == ComponentName(a.packageName,a.name) }?.identity
    }
    fun launch(context: Context, url: String, candidate: AndroidLinkHandler): Boolean = try {
        // Re-query exact intent filters, signer, component and enabled state immediately before dispatch.
        if (discover(context,url).none { it.identity == candidate.identity && it.component == candidate.component }) false
        else {
            context.startActivity(intent(url).setComponent(candidate.component))
            true
        }
    } catch (_: Exception) { false }
}
