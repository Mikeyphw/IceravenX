package io.github.mikeyphw.iceravenx.foundation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Typed, credential-free external playback. A fresh identity check is mandatory at dispatch. */
object MediaPlayers {
    private fun intent(h:MediaHandoff)=Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(h.url),h.mime)
    private val preferred=setOf("org.videolan.vlc","is.xyz.mpv","is.xyz.mpv.debug")
    @Suppress("DEPRECATION") fun discover(ctx:Context,h:MediaHandoff):List<ExternalRouteHandler>{
        val pm=ctx.packageManager;val rows=pm.queryIntentActivities(intent(h),PackageManager.MATCH_DEFAULT_ONLY);if(rows.size>512)return emptyList()
        return rows.mapNotNull{row->val a=row.activityInfo?:return@mapNotNull null
            if(a.packageName in setOf(TargetProfile.PACKAGE,"io.github.mikeyphw.iceravenx","android")||!a.exported||!a.enabled||a.applicationInfo?.enabled!=true||a.permission!=null)return@mapNotNull null
            val identity=AndroidLinkHandlers.identity(pm,a.packageName)?:return@mapNotNull null
            ExternalRouteHandler(identity,ComponentName(a.packageName,a.name),row.loadLabel(pm).toString().filterNot{it.isISOControl()||it.code in 0x202a..0x202e||it.code in 0x2066..0x2069}.take(80))
        }.distinctBy{it.component}.sortedWith(compareBy<ExternalRouteHandler>{it.app.pkg !in preferred}.thenBy{it.app.pkg}.thenBy{it.component.className})
    }
    fun launch(ctx:Context,h:MediaHandoff,reviewed:ExternalRouteHandler):MediaResult=try{
        if(discover(ctx,h).none{it.app==reviewed.app&&it.component==reviewed.component})MediaResult.STALE
        else{ctx.startActivity(intent(h).setComponent(reviewed.component));MediaResult.REQUESTED}
    }catch(_:android.content.ActivityNotFoundException){MediaResult.REFUSED}catch(_:SecurityException){MediaResult.REFUSED}catch(_:Exception){MediaResult.UNKNOWN}
}
