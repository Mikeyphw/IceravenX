package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.text.InputFilter
import android.widget.*
import io.github.mikeyphw.iceravenx.foundation.*

/** Accessible native dialog, leaving the browser's own add-on UI intact. */
internal class ExtensionPanel(private val activity:Activity,private val runtime:ExtensionRuntime) {
    private var dialog:AlertDialog?=null;private lateinit var root:LinearLayout
    private var search="";private var favoritesOnly=false;private var page=0
    private fun dp(n:Int)=(n*activity.resources.displayMetrics.density).toInt()
    private fun col()=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(8),dp(16),dp(8))}
    private fun label(v:String)=TextView(activity).apply{text=v;setPadding(0,dp(6),0,dp(6))}
    private fun clean(v:String)=v.filterNot{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()}.take(512)
    private fun action(run:()->Unit){try{run()}catch(_:Exception){Toast.makeText(activity,"Action refused. Refresh inventory or reopen native Add-ons.",Toast.LENGTH_LONG).show()}catch(_:LinkageError){Toast.makeText(activity,"Native extension surface unavailable.",Toast.LENGTH_LONG).show()}}
    private fun button(parent:LinearLayout,text:String,enabled:Boolean=true,run:()->Unit){parent.addView(Button(activity).apply{this.text=text;setAllCaps(false);isEnabled=enabled;setOnClickListener{action(run)}})}
    private fun confirm(title:String,message:String,run:()->Unit)=runtime.showChild(AlertDialog.Builder(activity).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->action(run)}.create())
    fun show(){root=col();dialog=AlertDialog.Builder(activity).setTitle("IceravenX extension dashboard").setView(ScrollView(activity).apply{addView(root)}).setNegativeButton("Close",null).create().also{d->d.setOnDismissListener{runtime.closed(this)};d.show()};rebuild()}
    fun dismiss(){dialog?.dismiss();dialog=null}
    fun rebuild(){
        if(!::root.isInitialized)return
        val book=runtime.book();val live=runtime.entries();val writable=runtime.writable()
        root.removeAllViews();root.addView(label(runtime.summary()));root.addView(label("Installed add-ons · normal browser mode only. Stock signatures and permission prompts remain authoritative."))
        button(root,"Refresh installed extensions"){runtime.refresh()}
        if(!runtime.available())return
        if(!runtime.healthy())root.addView(label("Profile storage could not be read. Existing bytes retained; profile edits are disabled."))
        val q=EditText(activity).apply{hint="Search extension name or ID";setSingleLine(true);filters=arrayOf(InputFilter.LengthFilter(160));setText(search);root.addView(this)}
        button(root,"Search"){search=q.text.toString();page=0;rebuild()}
        root.addView(CheckBox(activity).apply{text="Favorites only";isChecked=favoritesOnly;setOnCheckedChangeListener{_,b->favoritesOnly=b;page=0;rebuild()}})
        val filtered=live.filter{(!favoritesOnly||it.key.id in book.favorites)&&(it.name.contains(search,true)||it.key.id.contains(search,true))}.sortedWith(compareByDescending<ExtensionInfo>{it.key.id in book.favorites}.thenBy{it.name.lowercase(java.util.Locale.ROOT)}.thenBy{it.key.id})
        val maxPage=(filtered.size-1).coerceAtLeast(0)/20;page=page.coerceIn(0,maxPage)
        root.addView(label("${filtered.size} results · page ${page+1}/${maxPage+1}"));button(root,"Previous page",page>0){page--;rebuild()};button(root,"Next page",page<maxPage){page++;rebuild()}
        for(e in filtered.drop(page*20).take(20)){
            root.addView(label("${if(e.key.id in book.favorites)"★ " else ""}${clean(e.name)} · ${clean(e.key.version)}\n${clean(e.key.id)}\n${if(e.enabled)"Enabled" else "Disabled"} · ${if(e.privateAllowed)"Private allowed" else "Private denied"}${if(!e.manageable)" · Protected" else ""}${if(runtime.isUpdated(e.key.id))" · Update observed" else ""}"))
            button(root,"Inspect permissions and state"){details(e)}
            button(root,if(e.enabled)"Disable extension" else "Enable extension",runtime.canChange(e,!e.enabled)){review(listOf(ExtensionChoice(e.key,!e.enabled)))}
            button(root,"Open native details / private controls",writable&&e.manageable){runtime.nativeDetails(e)}
            button(root,if(e.key.id in book.favorites)"Remove favorite" else "Add favorite",writable&&runtime.healthy()&&e.manageable){runtime.favorite(e.key.id)}
        }
        root.addView(label("Extension profiles"));button(root,"Create profile from installed extensions",writable&&runtime.healthy()&&live.any{it.manageable}){editProfile(null)}
        for(p in book.profiles){root.addView(label("${p.name} · ${p.choices.size} extensions"));button(root,"Activate ${p.name}",writable){review(p.choices)};button(root,"Edit ${p.name}",writable&&runtime.healthy()){editProfile(p)};button(root,"Delete ${p.name}",writable&&runtime.healthy()){confirm("Delete profile?","Only the profile is removed; native state stays unchanged."){runtime.deleteProfile(p.name)}}}
        root.addView(label("Troubleshooting and export"));root.addView(label("For conflict isolation, save a profile first, disable one extension at a time and test the browser. To restore, review and activate the saved profile."));button(root,"Quick disable all user extensions",writable&&live.any{it.manageable&&it.enabled}){review(runtime.quickDisable())}
        button(root,"Copy installed extension inventory",writable){confirm("Copy inventory?","Copies installed IDs, versions and enable/private states. No browsing data or permission origins are included."){runtime.exportInventory()}}
        button(root,"Copy profiles and favorites",runtime.healthy()){confirm("Copy profile backup?","Includes extension identifiers, versions and desired states. Review before sharing."){runtime.exportProfiles()}}
        button(root,"Import profile backup",writable&&runtime.healthy()){confirm("Replace saved profiles and favorites?","Only a valid IceravenX extension profile record from the clipboard is accepted. Import never activates extensions."){runtime.importProfiles()}}
        root.addView(label("The optional IceravenX WebExtension remains independent. Manage its own site permissions in its options page; other extensions and automatic native bridging are not exposed to web content."))
    }
    private fun review(choices:List<ExtensionChoice>){
        val review=runtime.preview(choices);if(review==null){Toast.makeText(activity,"Already in the requested state.",Toast.LENGTH_SHORT).show();return}
        val plan=review.steps;val byId=review.observed;val details=plan.joinToString("\n"){"${if(it.enabled)"Enable" else "Disable"} · ${clean(byId.getValue(it.key.id).name)} (${clean(it.key.id)})"}
        confirm("Apply ${plan.size} native changes?","$details\n\nEach change is individually verified against the reviewed state. On failure, completed changes remain and the batch stops. No automatic retry or permission grant."){runtime.apply(review)}
    }
    private fun details(e:ExtensionInfo){
        val content=col();content.addView(label("${clean(e.name)}\n${clean(e.key.id)}\nVersion: ${clean(e.key.version)}\nSigning state: ${e.key.signedState}\nDisable flags: ${e.disabledFlags}\nBlocklist state: ${e.blocklistState}\nLast native update: ${clean(e.updateDate).ifBlank{"Not reported"}}\nPrivate access: ${if(e.privateAllowed)"Allowed" else "Denied"}"))
        val names=mapOf("requiredPermissions" to "Required API permissions","requiredOrigins" to "Required origins","optionalPermissions" to "Requested optional APIs","optionalOrigins" to "Requested optional origins","grantedOptionalPermissions" to "Granted optional APIs","grantedOptionalOrigins" to "Granted optional origins","requiredDataCollectionPermissions" to "Required data collection","optionalDataCollectionPermissions" to "Requested optional data collection","grantedOptionalDataCollectionPermissions" to "Granted optional data collection")
        for((key,title) in names){val values=e.permissions[key];content.addView(label(if(values==null)"$title · Not reported" else "$title · ${values.size}\n${values.joinToString("\n"){clean(it)}}"))}
        runtime.showChild(AlertDialog.Builder(activity).setTitle("Native extension details").setView(ScrollView(activity).apply{addView(content)}).setPositiveButton("Close",null).create())
    }
    private fun editProfile(p:ExtensionProfile?){
        val form=col();val name=EditText(activity).apply{hint="Profile name";setSingleLine(true);filters=arrayOf(InputFilter.LengthFilter(80));setText(p?.name.orEmpty());form.addView(this)}
        val existing=p?.choices?.associateBy{it.key.id}.orEmpty();val available=runtime.entries().filter{it.manageable}.sortedBy{it.key.id}
        require(available.size<=256);val rows=mutableListOf<Triple<ExtensionInfo,CheckBox,CheckBox>>()
        for(e in available){val previous=existing[e.key.id];val include=CheckBox(activity).apply{text="Include ${clean(e.name)} (${clean(e.key.id)})";isChecked=p==null||previous!=null;form.addView(this)};val enabled=CheckBox(activity).apply{text="Desired: enabled";isChecked=previous?.enabled ?: e.enabled;form.addView(this)};rows+=Triple(e,include,enabled)}
        if(existing.keys.any{id->available.none{it.key.id==id}})form.addView(label("Missing extensions will be omitted only if you save this reviewed replacement."))
        form.addView(label("Save captures current versions and signing states. It does not change any extension."))
        val d=AlertDialog.Builder(activity).setTitle("Save reviewed profile").setView(ScrollView(activity).apply{addView(form)}).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        runtime.showChild(d);d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{action{val n=name.text.toString().trim();if(p!=null)require(n==p.name)else require(runtime.book().profiles.none{it.name==n});runtime.saveProfile(n,rows.filter{it.second.isChecked}.map{ExtensionChoice(it.first.key,it.third.isChecked)});d.dismiss()}}
    }
}
