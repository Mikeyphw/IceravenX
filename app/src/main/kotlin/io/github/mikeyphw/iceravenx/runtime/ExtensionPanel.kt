package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.text.InputFilter
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.widget.*
import io.github.mikeyphw.iceravenx.foundation.*

/** Accessible native dialog, leaving the browser's own add-on UI intact. */
internal class ExtensionPanel(private val activity:Activity,private val runtime:ExtensionRuntime) {
    private var dialog:AlertDialog?=null;private lateinit var root:LinearLayout
    private var search="";private var favoritesOnly=false;private var page=0
    private var filter=ManagerPresentation.ExtensionFilter.ALL
    private lateinit var inventoryRows:LinearLayout
    private lateinit var scroll:ScrollView
    private lateinit var queryInput:EditText
    private fun dp(n:Int)=NativeUiComponents.dp(activity,n)
    private fun col()=NativeUiComponents.panel(activity)
    private fun label(v:String)=NativeUiComponents.label(activity,v)
    private fun clean(v:String)=v.filterNot{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()}.take(512)
    private fun action(run:()->Unit){try{run()}catch(_:Exception){Toast.makeText(activity,"Action refused. Refresh inventory or reopen native Add-ons.",Toast.LENGTH_LONG).show()}catch(_:LinkageError){Toast.makeText(activity,"Native extension surface unavailable.",Toast.LENGTH_LONG).show()}}
    private fun button(parent:LinearLayout,text:String,enabled:Boolean=true,run:()->Unit){parent.addView(NativeUiComponents.button(activity,text,enabled){action(run)})}
    private fun confirm(title:String,message:String,run:()->Unit)=runtime.showChild(AlertDialog.Builder(activity).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->action(run)}.create())
    fun show(){root=col();scroll=ScrollView(activity).apply{addView(root)};dialog=AlertDialog.Builder(activity).setTitle("IceravenX extension dashboard").setView(scroll).setNegativeButton("Close",null).create().also{d->d.setOnDismissListener{runtime.closed(this)};d.show()};rebuild()}
    fun dismiss(){dialog?.dismiss();dialog=null}
    fun rebuild(){
        if(!::root.isInitialized)return
        val book=runtime.book();val live=runtime.entries();val writable=runtime.writable()
        val oldY=scroll.scrollY
        val focused=::queryInput.isInitialized&&queryInput.hasFocus()
        val cursor=if(focused)queryInput.selectionStart else -1
        root.removeAllViews();root.addView(label(runtime.summary()));root.addView(label("Installed add-ons · normal browser mode only. Stock signatures and permission prompts remain authoritative."))
        button(root,"Refresh installed extensions"){runtime.refresh()}
        if(!runtime.available())return
        if(!runtime.healthy())root.addView(label("Profile storage could not be read. Existing bytes retained; profile edits are disabled."))
        root.addView(label("${live.size} installed · ${live.count{it.enabled}} enabled · ${live.count{!it.manageable}} protected"))
        queryInput=EditText(activity).apply{hint="Search extension name or ID";setSingleLine(true);NativeUiComponents.touchTarget(this);filters=arrayOf(InputFilter.LengthFilter(160));setText(search);root.addView(this)}
        queryInput.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){action{search=s.toString();page=0;renderInventory()}}
            override fun afterTextChanged(s:Editable?){}
        })
        root.addView(CheckBox(activity).apply{text="Favorites only";NativeUiComponents.touchTarget(this);isChecked=favoritesOnly;setOnCheckedChangeListener{_,b->action{favoritesOnly=b;page=0;renderInventory()}}})
        root.addView(Spinner(activity).apply{
            contentDescription="Filter extensions by state";NativeUiComponents.touchTarget(this)
            adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_item,listOf("All extensions","Enabled","Disabled","Protected")).apply{setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)}
            setSelection(filter.ordinal)
            onItemSelectedListener=object:AdapterView.OnItemSelectedListener{
                override fun onNothingSelected(parent:AdapterView<*>?){}
                override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){action{val next=ManagerPresentation.ExtensionFilter.entries[position];if(next!=filter){filter=next;page=0;renderInventory()}}}
            }
        })
        inventoryRows=col();root.addView(inventoryRows);renderInventory()
        root.addView(label("Extension profiles"));button(root,"Create profile from installed extensions",writable&&runtime.healthy()&&live.any{it.manageable}){editProfile(null)}
        if(book.profiles.isEmpty())root.addView(label("No saved profiles. Save a reviewed set of extension states to switch configurations."))
        for(p in book.profiles){
            val state=ManagerPresentation.profileState(p,live)
            root.addView(NativeUiComponents.chip(activity,"${p.name} · ${p.choices.size} extensions · ${profileLabel(state)}"))
            button(root,"Review and activate ${p.name}",writable&&state==ManagerPresentation.ProfileState.CHANGES){review(p.choices)}
            button(root,"Edit ${p.name}",writable&&runtime.healthy()){editProfile(p)}
            button(root,"Delete ${p.name}",writable&&runtime.healthy()){confirm("Delete profile?","Only the profile is removed; native state stays unchanged."){runtime.deleteProfile(p.name)}}
        }
        root.addView(label("Troubleshooting and export"));root.addView(label("For conflict isolation, save a profile first, disable one extension at a time and test the browser. To restore, review and activate the saved profile."));button(root,"Quick disable all user extensions",writable&&live.any{it.manageable&&it.enabled}){review(runtime.quickDisable())}
        button(root,"Copy installed extension inventory",writable){confirm("Copy inventory?","Copies installed IDs, versions and enable/private states. No browsing data or permission origins are included."){runtime.exportInventory()}}
        button(root,"Copy profiles and favorites",runtime.healthy()){confirm("Copy profile backup?","Includes extension identifiers, versions and desired states. Review before sharing."){runtime.exportProfiles()}}
        button(root,"Import profile backup",writable&&runtime.healthy()){confirm("Replace saved profiles and favorites?","Only a valid IceravenX extension profile record from the clipboard is accepted. Import never activates extensions."){runtime.importProfiles()}}
        root.addView(label("The optional IceravenX WebExtension remains independent. Manage its own site permissions in its options page; other extensions and automatic native bridging are not exposed to web content."))
        if(focused){queryInput.requestFocus();queryInput.setSelection(cursor.coerceIn(0,queryInput.text.length))}
        scroll.post{scroll.scrollTo(0,oldY)}
    }
    private fun profileLabel(state:ManagerPresentation.ProfileState)=when(state){
        ManagerPresentation.ProfileState.MATCHES->"Matches current state"
        ManagerPresentation.ProfileState.CHANGES->"Changes to review"
        ManagerPresentation.ProfileState.STALE->"Missing or changed identity · edit before activating"
    }
    private fun renderInventory(){
        if(!::inventoryRows.isInitialized||!runtime.available())return
        val book=runtime.book();val writable=runtime.writable()
        val model=ManagerPresentation.extensions(runtime.entries(),book,search,favoritesOnly,filter,page)
        page=model.page;inventoryRows.removeAllViews()
        inventoryRows.addView(label("${model.count} results · page ${page+1}/${model.pages}"))
        if(model.pages>1){button(inventoryRows,"Previous page",page>0){page--;renderInventory()};button(inventoryRows,"Next page",page+1<model.pages){page++;renderInventory()}}
        if(model.entries.isEmpty())inventoryRows.addView(label("No matching extensions. Change the search or filters."))
        for(e in model.entries){
            val card=col()
            val heading=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            val bitmap=runtime.iconFor(e)
            val image:View=if(bitmap!=null)ImageView(activity).apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
                else TextView(activity).apply{text=clean(e.name).take(2).uppercase(java.util.Locale.ROOT);gravity=Gravity.CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
            heading.addView(image,LinearLayout.LayoutParams(dp(40),dp(40)))
            val title=label("${if(e.key.id in book.favorites)"★ " else ""}${clean(e.name)} · ${clean(e.key.version)}\n${clean(e.key.id)}\n${if(e.enabled)"Enabled" else "Disabled"} · ${if(e.privateAllowed)"Private allowed" else "Private denied"}${if(!e.manageable)" · Protected" else ""}${if(runtime.isUpdated(e.key.id))" · Update observed" else ""}")
            heading.addView(title,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));card.addView(heading)
            val toggle=Switch(activity).apply{
                text="Enabled · ${clean(e.name)}";isChecked=e.enabled;NativeUiComponents.touchTarget(this)
                isEnabled=runtime.canChange(e,!e.enabled)
                // A switch is a request for review, not an optimistic change or permission grant.
                setOnClickListener{
                    isChecked=e.enabled
                    action{require(runtime.entries().singleOrNull{it.key==e.key}==e);review(listOf(ExtensionChoice(e.key,!e.enabled)))}
                }
            }
            card.addView(toggle)
            val memberships=book.profiles.filter{p->p.choices.any{it.key.id==e.key.id}}
            fun membershipLabel(p:ExtensionProfile):String {
                val choice=p.choices.single{it.key.id==e.key.id}
                return "${p.name} · ${if(choice.key!=e.key)"stale" else if(choice.enabled)"on" else "off"}"
            }
            if(memberships.isNotEmpty()){
                card.addView(label("Profiles"))
                memberships.take(3).forEach{card.addView(NativeUiComponents.chip(activity,membershipLabel(it)))}
                if(memberships.size>3)button(card,"All ${memberships.size} profile memberships"){
                    val body=col();memberships.forEach{body.addView(NativeUiComponents.chip(activity,membershipLabel(it)))}
                    runtime.showChild(AlertDialog.Builder(activity).setTitle("Profile memberships").setView(ScrollView(activity).apply{addView(body)}).setPositiveButton("Close",null).create())
                }
            }
            button(card,"Inspect permissions and state"){details(e)}
            button(card,"Open native details / private controls",writable&&e.manageable){runtime.nativeDetails(e)}
            button(card,if(e.key.id in book.favorites)"Remove favorite" else "Add favorite",writable&&runtime.healthy()&&e.manageable){runtime.favorite(e.key.id)}
            inventoryRows.addView(card)
        }
    }
    private fun review(choices:List<ExtensionChoice>){
        val review=runtime.preview(choices);if(review==null){Toast.makeText(activity,"Already in the requested state.",Toast.LENGTH_SHORT).show();return}
        val plan=review.steps;val byId=review.observed;val details=plan.joinToString("\n"){"${if(it.enabled)"Enable" else "Disable"} · ${clean(byId.getValue(it.key.id).name)} (${clean(it.key.id)})"}
        confirm("Apply ${plan.size} native changes?","$details\n\nEach change is individually verified against the reviewed state. On failure, completed changes remain and the batch stops. No automatic retry or permission grant."){runtime.apply(review)}
    }
    private fun details(e:ExtensionInfo){
        require(runtime.available()&&runtime.entries().singleOrNull{it.key==e.key}==e);val content=col();content.addView(label("${clean(e.name)}\n${clean(e.key.id)}\nVersion: ${clean(e.key.version)}\nSigning state: ${e.key.signedState}\nDisable flags: ${e.disabledFlags}\nBlocklist state: ${e.blocklistState}\nLast native update: ${clean(e.updateDate).ifBlank{"Not reported"}}\nPrivate access: ${if(e.privateAllowed)"Allowed" else "Denied"}"))
        val names=mapOf("requiredPermissions" to "Required API permissions","requiredOrigins" to "Required origins","optionalPermissions" to "Requested optional APIs","optionalOrigins" to "Requested optional origins","grantedOptionalPermissions" to "Granted optional APIs","grantedOptionalOrigins" to "Granted optional origins","requiredDataCollectionPermissions" to "Required data collection","optionalDataCollectionPermissions" to "Requested optional data collection","grantedOptionalDataCollectionPermissions" to "Granted optional data collection")
        content.addView(label("Read-only native metadata. Requested, granted and unreported permissions are distinct."))
        for((key,title) in names){
            val values=e.permissions[key]
            if(values==null||values.isEmpty())content.addView(NativeUiComponents.chip(activity,"$title · ${if(values==null)"Not reported" else "0 reported"}"))
            else{
                val detail=label(values.joinToString("\n"){clean(it)}).apply{visibility=View.GONE}
                val reveal=Button(activity).apply{text="Show $title · ${values.size}";setAllCaps(false);NativeUiComponents.touchTarget(this)}
                reveal.setOnClickListener{action{
                    require(runtime.available()&&runtime.entries().singleOrNull{it.key==e.key}==e)
                    val show=detail.visibility==View.GONE;detail.visibility=if(show)View.VISIBLE else View.GONE
                    reveal.text="${if(show)"Hide" else "Show"} $title · ${values.size}"
                }}
                content.addView(reveal);content.addView(detail)
            }
        }
        runtime.showChild(AlertDialog.Builder(activity).setTitle("Native extension details").setView(ScrollView(activity).apply{addView(content)}).setPositiveButton("Close",null).create())
    }
    private fun editProfile(p:ExtensionProfile?){
        val form=col();val name=EditText(activity).apply{hint="Profile name";NativeUiComponents.touchTarget(this);setSingleLine(true);filters=arrayOf(InputFilter.LengthFilter(80));setText(p?.name.orEmpty());form.addView(this)}
        val existing=p?.choices?.associateBy{it.key.id}.orEmpty();val available=runtime.entries().filter{it.manageable}.sortedBy{it.key.id}
        require(available.size<=256);val rows=mutableListOf<Triple<ExtensionInfo,CheckBox,CheckBox>>()
        val filterInput=EditText(activity).apply{hint="Filter profile extensions";setSingleLine(true);filters=arrayOf(InputFilter.LengthFilter(160));NativeUiComponents.touchTarget(this);form.addView(this)}
        val visibleRows=mutableListOf<Pair<ExtensionInfo,LinearLayout>>()
        for(e in available){
            val previous=existing[e.key.id];val row=col();form.addView(row);visibleRows+=e to row
            row.addView(label("${clean(e.name)} · ${clean(e.key.version)}\n${clean(e.key.id)}"))
            if(previous!=null&&previous.key!=e.key)row.addView(label("Identity changed since profile save. Saving explicitly replaces the captured identity."))
            val include=CheckBox(activity).apply{text="Include ${clean(e.name)}";NativeUiComponents.touchTarget(this);isChecked=p==null||previous!=null;row.addView(this)}
            val enabled=CheckBox(activity).apply{text="Desired: enabled · ${clean(e.name)}";NativeUiComponents.touchTarget(this);isChecked=previous?.enabled ?: e.enabled;isEnabled=include.isChecked;row.addView(this)}
            include.setOnCheckedChangeListener{_,v->enabled.isEnabled=v};rows+=Triple(e,include,enabled)
        }
        filterInput.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){val q=s.toString();visibleRows.forEach{(e,row)->row.visibility=if(e.name.contains(q,true)||e.key.id.contains(q,true))View.VISIBLE else View.GONE}}
            override fun afterTextChanged(s:Editable?){}
        })
        if(existing.keys.any{id->available.none{it.key.id==id}})form.addView(label("Missing extensions will be omitted only if you save this reviewed replacement."))
        form.addView(label("Save captures current versions and signing states. It does not change any extension."))
        val d=AlertDialog.Builder(activity).setTitle("Save reviewed profile").setView(ScrollView(activity).apply{addView(form)}).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        runtime.showChild(d);d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{action{val n=name.text.toString().trim();if(p!=null)require(n==p.name)else require(runtime.book().profiles.none{it.name==n});runtime.saveProfile(n,rows.filter{it.second.isChecked}.map{ExtensionChoice(it.first.key,it.third.isChecked)});d.dismiss()}}
    }
}
