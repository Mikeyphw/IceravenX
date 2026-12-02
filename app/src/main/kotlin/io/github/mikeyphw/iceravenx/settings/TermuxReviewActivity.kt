package io.github.mikeyphw.iceravenx.settings

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mikeyphw.iceravenx.foundation.*
import org.json.JSONObject
import java.util.UUID

/** Single-use ticket from the exact admitted browser, never a URL accepted from an exported Intent. */
object TermuxTickets {
    private const val STORE="termux-review-v1"
    data class Ticket(val url:String,val filename:String,val app:LinkApp,val revision:Long,val expires:Long,val rule:String)
    private fun prefs(ctx:Context)=ctx.getSharedPreferences(STORE,Context.MODE_PRIVATE)
    @Synchronized fun create(ctx:Context,t:Ticket):String? {
        require(PublicTransfer.target(t.url)!=null&&PublicTransfer.filename(t.filename)!=null&&t.app.pkg=="com.termux")
        val p=prefs(ctx);val clean=p.edit();for((k,v)in p.all){if(v !is String || runCatching{JSONObject(v).getLong("expires")<=System.currentTimeMillis()}.getOrDefault(true))clean.remove(k)}
        if(!clean.commit()||p.all.size>=32)return null
        val token=UUID.randomUUID().toString()
        val row=JSONObject().apply{put("url",t.url);put("name",t.filename);put("pkg",t.app.pkg);put("signer",t.app.signer);put("revision",t.revision);put("expires",t.expires);put("rule",t.rule)}
        return token.takeIf{p.edit().putString(token,row.toString()).commit()}
    }
    @Synchronized fun read(ctx:Context,token:String):Ticket? = try{
        if(!token.matches(Regex("[a-f0-9-]{36}")))null else prefs(ctx).getString(token,null)?.let{raw->
            val j=JSONObject(raw);val t=Ticket(j.getString("url"),j.getString("name"),LinkApp(j.getString("pkg"),j.getString("signer")),j.getLong("revision"),j.getLong("expires"),j.getString("rule"))
            t.takeIf{it.expires>System.currentTimeMillis()&&PublicTransfer.target(it.url)!=null&&PublicTransfer.filename(it.filename)!=null&&it.app.pkg=="com.termux"}
        }
    }catch(_:Exception){null}
    @Synchronized fun consume(ctx:Context,token:String):Ticket? {val t=read(ctx,token) ?: return null;return t.takeIf{prefs(ctx).edit().remove(token).commit()}}
}
class TermuxReviewActivity:Activity(){
    private val permission="com.termux.permission.RUN_COMMAND"
    private val service=ComponentName("com.termux","com.termux.app.RunCommandService")
    private lateinit var status:TextView
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val token=intent.getStringExtra("ticket") ?: run{finish();return}
        val t=TermuxTickets.read(this,token) ?: run{finish();return}
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,32,32,32)}
        body.addView(TextView(this).apply{text="Termux download review\n${t.filename}\n${t.url}\n\nRequires Termux, curl, RUN_COMMAND permission and Termux allow-external-apps. No browser cookies, referrer or headers are passed. The file is saved in Termux home with a unique prefix."})
        status=TextView(this);body.addView(status)
        body.addView(Button(this).apply{text="Authorize and send to Termux";setOnClickListener{submit(token,t)}})
        body.addView(Button(this).apply{text="Open original in Iceraven";setOnClickListener{
            val own=TermuxTickets.consume(this@TermuxReviewActivity,token)
            if(own==null||own!=t){status.text="Request expired or already consumed.";return@setOnClickListener}
            if(AndroidLinkHandlers.identity(packageManager,TargetProfile.PACKAGE)!=LinkApp(TargetProfile.PACKAGE,TargetProfile.SIGNER)){status.text="Iceraven identity changed.";return@setOnClickListener}
            try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(own.url)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(TargetProfile.PACKAGE));finish()}catch(_:Exception){status.text="Iceraven unavailable."}
        }})
        body.addView(Button(this).apply{text="Cancel";setOnClickListener{TermuxTickets.consume(this@TermuxReviewActivity,token);finish()}})
        setContentView(body)
    }
    @Suppress("DEPRECATION") private fun submit(token:String,t:TermuxTickets.Ticket){
        val config=(application as CoreApplication).controller.authorizedConfig(t.revision,Feature.DOWNLOADS)
        val rule=config?.b03?.current?.downloads?.singleOrNull{it.id==t.rule&&it.destination==DownloadDestination.TERMUX&&it.app==t.app&&it.selector.matches(t.url)}
        if(rule==null||TermuxTickets.read(this,token)!=t){status.text="Request expired or settings changed.";return}
        if(AndroidLinkHandlers.identity(packageManager,t.app.pkg)!=t.app){status.text="Termux identity changed.";return}
        val info=try{packageManager.getServiceInfo(service,0)}catch(_:Exception){null}
        if(info==null||!info.exported||!info.enabled||info.permission!=permission){status.text="Authorized RUN_COMMAND service unavailable.";return}
        if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(permission),731);status.text="Grant permission, then press send again.";return}
        val own=TermuxTickets.consume(this,token) ?: run{status.text="Request already consumed.";return}
        val name="icx-${token.take(8)}-${own.filename}"
        val request=Intent("com.termux.RUN_COMMAND").setComponent(service).apply{
            putExtra("com.termux.RUN_COMMAND_PATH","/data/data/com.termux/files/usr/bin/curl")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS",arrayOf("--disable","--globoff","--fail","--location","--max-redirs","5","--proto","=https","--proto-redir","=https","--no-clobber","--output",name,"--",own.url))
            putExtra("com.termux.RUN_COMMAND_WORKDIR","/data/data/com.termux/files/home")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND",false)
        }
        try{if(startService(request)==null)status.text="Termux refused the request." else status.text="Request sent. Check Termux for the actual curl result."}
        catch(_:Exception){status.text="Termux launch failed. Open the original in Iceraven or cancel."}
    }
}
