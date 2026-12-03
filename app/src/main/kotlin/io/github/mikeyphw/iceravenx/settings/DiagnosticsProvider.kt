package io.github.mikeyphw.iceravenx.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import io.github.mikeyphw.iceravenx.foundation.*
import java.security.MessageDigest
import java.io.File

/** Exact-caller status channel and bounded, revision-bound remembered rule requests. No raw browser URL or credentials. */
class DiagnosticsProvider : ContentProvider() {
    companion object { const val STORE = "diagnostics-v1"; const val HISTORY = "link-history-v1"; const val ADVANCED = "advanced-diagnostics-v1" }
    override fun onCreate() = true
    private var verifiedKey: String? = null
    @Suppress("DEPRECATION")
    private fun trustedCaller(ctx: Context): Boolean {
        val pm = ctx.packageManager; val uid = Binder.getCallingUid()
        val packages = pm.getPackagesForUid(uid) ?: return false
        if (packages.size != 1 || packages[0] != TargetProfile.PACKAGE) return false
        val info = pm.getPackageInfo(TargetProfile.PACKAGE,
            if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
        if (info.applicationInfo?.uid != uid) return false
        val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (version != TargetProfile.VERSION_CODE || info.versionName != TargetProfile.VERSION) return false
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        if (signatures == null || signatures.size != 1) return false
        if (MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray()).hex() != TargetProfile.SIGNER) return false
        val app = info.applicationInfo ?: return false
        if (!app.splitSourceDirs.isNullOrEmpty()) return false
        val file = File(app.sourceDir)
        val key = "${file.path}:${file.length()}:${file.lastModified()}:${info.lastUpdateTime}"
        if (verifiedKey == key) return true
        if (sha256(file) != TargetProfile.SHA256) return false
        verifiedKey = key
        return true
    }
    @Synchronized override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: throw SecurityException("provider unavailable")
        if (!trustedCaller(ctx)) throw SecurityException("caller not admitted")
        require(arg == null && extras != null)
        if (method == NativeSettingsProtocol.READ || method == NativeSettingsProtocol.EDIT) {
            // Existing exact UID/package/version/signer/APK gate above applies to every request.
            val edit = if (method == NativeSettingsProtocol.EDIT) NativeSettingsWire.decodeEdit(extras)
                       else { require(extras.keySet().isEmpty()); null }
            val token = Binder.clearCallingIdentity()
            try {
                val controller = (ctx.applicationContext as CoreApplication).controller
                return NativeSettingsWire.reply(if (edit == null) controller.nativeSettingsRead() else controller.nativeSettingsEdit(edit))
            } finally { Binder.restoreCallingIdentity(token) }
        }
        if (method == "download-admit-v1" || method == "termux-review-v1") {
            require(extras.keySet()==setOf("revision","source","id","url","name","mime","bytes","rule"))
            val revision=extras.getLong("revision",-1);val source=extras.getString("source") ?: error("source")
            require(source in setOf("download","navigation"))
            val id=extras.getString("id") ?: error("id");val url=extras.getString("url") ?: error("url")
            val name=extras.getString("name") ?: error("name");val mime=extras.getString("mime")?.ifEmpty {null}
            val bytes=extras.getLong("bytes",-1).takeIf{it>=0};val ruleId=extras.getString("rule") ?: error("rule")
            require(id.matches(Regex("[a-f0-9]{64}"))&&PublicTransfer.target(url)!=null&&PublicTransfer.filename(name)!=null&&(mime==null||PublicTransfer.mime(mime)==mime))
            val token=Binder.clearCallingIdentity()
            try {
                val controller=(ctx.applicationContext as CoreApplication).controller
                val c=controller.authorizedConfig(revision,Feature.DOWNLOADS) ?: return Bundle().apply{putString("status","REFUSED")}
                val d=DownloadPolicy.decide(c.b03.current,DownloadRequest(url,mime,name,bytes,false,true,false))
                val rule=d.rule
                if(source=="navigation") {
                    val nav=NavigationPolicy.decide(c.b03.current,NavigationRequest(url,null,true,false,true,true,false,false))
                    if(!c.allows(Feature.URL_ROUTING)||nav.action!=NavigationAction.DOWNLOAD||nav.rule?.id!=ruleId)return Bundle().apply{putString("status","REFUSED")}
                }else if(rule?.id!=ruleId)return Bundle().apply{putString("status","REFUSED")}
                if(method=="termux-review-v1"){
                    if(source!="download"||d.destination!=DownloadDestination.TERMUX||rule?.app==null)return Bundle().apply{putString("status","REFUSED")}
                    val ticket=TermuxTickets.create(ctx,TermuxTickets.Ticket(url,name,rule.app,revision,System.currentTimeMillis()+120000,ruleId))
                    return Bundle().apply{putString("status",if(ticket==null)"REFUSED" else "ACCEPTED");putString("ticket",ticket)}
                }
                if(source=="download"&&d.destination !in setOf(DownloadDestination.ASK,DownloadDestination.MANAGED))return Bundle().apply{putString("status","REFUSED")}
                // Navigation routes use a matching managed rule when present; never ignore an incompatible download policy.
                if(source=="navigation"&&d.reason!="NO_RULE"&&d.destination !in setOf(DownloadDestination.ASK,DownloadDestination.MANAGED))return Bundle().apply{putString("status","REFUSED")}
                val spec=TransferSpec(id,url,name,rule?.directory ?: "IceravenX",mime,rule?.maxBytes ?: 0,rule?.wifiOnly ?: false,System.currentTimeMillis()+(rule?.delayMinutes ?: 0)*60000L)
                return Bundle().apply{putString("status",TransferQueue.enqueue(ctx,listOf(spec)).name)}
            } finally {Binder.restoreCallingIdentity(token)}
        }
        if (method == "remember-link-v1") {
            require(extras.keySet()==setOf("revision","scope","domain","package","signer"))
            val controller=(ctx.applicationContext as CoreApplication).controller
            val identity=LinkApp(extras.getString("package") ?: error("missing package"),extras.getString("signer") ?: error("missing signer"))
            val accepted=controller.rememberLink(extras.getLong("revision",-1),RememberScope.valueOf(extras.getString("scope") ?: error("missing scope")),extras.getString("domain") ?: error("missing domain"),identity)
            return Bundle().apply { putBoolean("accepted",accepted) }
        }
        if (method == "link-history-v1") {
            require(extras.keySet()==setOf("revision","action","reason"))
            val action=LinkAction.valueOf(extras.getString("action") ?: error("missing action"))
            val reason=LinkReason.valueOf(extras.getString("reason") ?: error("missing reason"))
            require(reason !in setOf(LinkReason.PRIVATE_BLOCK,LinkReason.PRIVATE_CONFIRM,LinkReason.UNKNOWN_SESSION))
            val revision=extras.getLong("revision",-1); require(revision>=0)
            val prefs=ctx.getSharedPreferences(HISTORY,Context.MODE_PRIVATE)
            val row="${System.currentTimeMillis()} | ${action.name} | ${reason.name}"
            val entries=(listOf(row)+(prefs.getString("entries",null)?.lines() ?: emptyList())).take(40)
            return Bundle().apply { putBoolean("accepted",prefs.edit().putString("entries",entries.joinToString("\n")).commit()) }
        }
        if(method=="advanced-report-v1") {
            require(extras.keySet()==setOf("apk","report")&&extras.getString("apk")==TargetProfile.SHA256)
            val raw=extras.getString("report")?:error("report")
            val report=AdvancedReportCodec.decode(raw);val now=System.currentTimeMillis()
            require(report.received<=now+5000&&report.received>=now-30000)
            val token=Binder.clearCallingIdentity()
            try {
                val c=(ctx.applicationContext as CoreApplication).controller.authorizedReportConfig(report.revision)?:return Bundle().apply{putBoolean("accepted",false)}
                require(c.allows(Feature.GECKO)||report.readings.values.all{it.requested==null&&it.state in setOf(GeckoState.CONFLICT,GeckoState.RESTORE_FAILED)})
                require(c.allows(Feature.DIAGNOSTICS)||report.performance==null&&report.counts.isEmpty())
                val prefs=ctx.getSharedPreferences(ADVANCED,Context.MODE_PRIVATE)
                require(report.revision>=prefs.getLong("revision",-1)&& (report.revision!=prefs.getLong("revision",-1)||report.received>=prefs.getLong("received",0)))
                return Bundle().apply{putBoolean("accepted",prefs.edit().clear().putLong("revision",report.revision).putLong("received",report.received).putString("report",raw).commit())}
            } finally {Binder.restoreCallingIdentity(token)}
        }
        require(method == "report-v1")
        val expected = Feature.entries.map { it.name }.toSet() + setOf("revision", "apk")
        require(extras.keySet() == expected)
        require(extras.getString("apk") == TargetProfile.SHA256)
        val revision = extras.getLong("revision", -2L); require(revision in -1 until Long.MAX_VALUE)
        val states = Feature.entries.associateWith { HookStatus.valueOf(extras.getString(it.name) ?: error("missing status")) }
        val prefs = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        if (revision >= 0 && revision < prefs.getLong("revision", -1)) throw SecurityException("stale report")
        val editor = prefs.edit().clear().putLong("revision", revision).putLong("received", System.currentTimeMillis())
        states.forEach { (f,s) -> editor.putString(f.name,s.name) }
        return Bundle().apply { putBoolean("accepted", editor.commit()) }
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = throw UnsupportedOperationException()
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
