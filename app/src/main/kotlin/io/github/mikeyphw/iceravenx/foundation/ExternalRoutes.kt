package io.github.mikeyphw.iceravenx.foundation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Exact package/component and current signer, with no inherited browser Intent, credentials or grants. */
data class ExternalRouteHandler(val app:LinkApp,val component:ComponentName,val label:String)
object ExternalRoutes {
    private fun intent(url:String,mime:String?,download:Boolean):Intent? {
        if(download && PublicTransfer.target(url)==null)return null
        if(!download && (url.length !in 1..8192 || url.any { it.isWhitespace()||it.isISOControl()||it=='\\' }))return null
        val parsed=try{java.net.URI(url)}catch(_:Exception){return null}
        if(parsed.scheme==null||parsed.rawUserInfo!=null||parsed.scheme.lowercase() in setOf("intent","file","content","data","javascript","blob","about","resource","chrome"))return null
        val i=Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_BROWSABLE)
        if(download)i.setDataAndType(Uri.parse(url),PublicTransfer.mime(mime) ?: "application/octet-stream") else i.data=Uri.parse(url)
        return i
    }
    @Suppress("DEPRECATION") fun discover(ctx:Context,url:String,mime:String?=null,download:Boolean=false):List<ExternalRouteHandler> {
        val i=intent(url,mime,download) ?: return emptyList();val pm=ctx.packageManager
        val rows=pm.queryIntentActivities(i,PackageManager.MATCH_DEFAULT_ONLY);if(rows.size>512)return emptyList()
        return rows.mapNotNull { row->
            val a=row.activityInfo ?: return@mapNotNull null
            if(a.packageName in setOf(TargetProfile.PACKAGE,"io.github.mikeyphw.iceravenx","android")||!a.exported||!a.enabled||a.applicationInfo?.enabled!=true||a.permission!=null)return@mapNotNull null
            val app=AndroidLinkHandlers.identity(pm,a.packageName) ?: return@mapNotNull null
            ExternalRouteHandler(app,ComponentName(a.packageName,a.name),row.loadLabel(pm).toString().filterNot{it.isISOControl()}.take(80))
        }.distinctBy{it.component}.sortedWith(compareBy<ExternalRouteHandler>{it.app.pkg}.thenBy{it.component.className})
    }
    fun launch(ctx:Context,url:String,mime:String?,download:Boolean,handler:ExternalRouteHandler):Boolean { return try{
        val i=intent(url,mime,download) ?: return false
        if(discover(ctx,url,mime,download).none{it.app==handler.app&&it.component==handler.component})false
        else {ctx.startActivity(i.setComponent(handler.component));true}
    }catch(_:Exception){false} }
}
