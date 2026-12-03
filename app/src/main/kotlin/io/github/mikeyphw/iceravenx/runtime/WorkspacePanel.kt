package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.text.InputFilter
import android.view.View
import android.view.ViewGroup
import android.widget.*
import io.github.mikeyphw.iceravenx.foundation.*
import java.util.UUID

/** Native dialog scoped to the live, unlocked tab tray; the stock tray is never replaced. */
internal class WorkspacePanel(private val activity:Activity,private val runtime:WorkspaceRuntime,val privateMode:Boolean) {
    var dialog:AlertDialog?=null;private set
    private val chosen=linkedSetOf<TabKey>()
    private var filter:String?=null
    private var query=""
    private var sort=WorkspaceSort.RECENT
    private var duplicates=false
    private var page=0
    private val collapsed=mutableSetOf<String>()
    private lateinit var selectionBar:LinearLayout
    private lateinit var editWorkspace:Button
    private lateinit var deleteWorkspace:Button
    private lateinit var selectionSummary:TextView
    private lateinit var selectionActions:Button
    private lateinit var clearSelection:Button
    private var visibleKeys=emptySet<TabKey>()
    private lateinit var rows:LinearLayout
    private lateinit var root:LinearLayout
    private fun dp(n:Int)=NativeUiComponents.dp(activity,n)
    private fun column()=NativeUiComponents.panel(activity)
    private fun text(value:String)=NativeUiComponents.label(activity,value)
    private fun label(raw:String,limit:Int=220)=raw.filterNot{it.isISOControl()||it.code in 0x202a..0x202e||it.code in 0x2066..0x2069}.take(limit)
    private fun notify(message:String){Toast.makeText(activity,message,Toast.LENGTH_SHORT).show()}
    private fun run(action:()->Unit){try{runtime.state(privateMode);action()}catch(_:Exception){notify("Workspace action refused. Refresh the live tabs and try again.") }catch(_:LinkageError){notify("Native workspace surface unavailable.")}}
    private fun button(parent:LinearLayout,title:String,enabled:Boolean=true,action:()->Unit){parent.addView(NativeUiComponents.button(activity,title,enabled){run(action)})}
    private fun input(parent:LinearLayout,title:String,value:String="",number:Boolean=false):EditText {
        parent.addView(text(title));return EditText(activity).apply{hint=title;NativeUiComponents.touchTarget(this);setSingleLine(true);inputType=if(number)InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT;setText(value);parent.addView(this)}
    }
    private fun choices(parent:LinearLayout,labels:List<String>,position:Int,action:(Int)->Unit):Spinner {
        val s=Spinner(activity);val adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_item,labels).apply{setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)}
        NativeUiComponents.touchTarget(s);s.adapter=adapter;s.setSelection(position.coerceIn(0,labels.lastIndex));parent.addView(s);var last=s.selectedItemPosition
        s.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:android.widget.AdapterView<*>?){};override fun onItemSelected(p:android.widget.AdapterView<*>?,v:View?,i:Int,id:Long){if(i!=last){last=i;run{action(i)}}}}
        return s
    }
    private fun confirm(title:String,message:String,action:()->Unit){val d=AlertDialog.Builder(activity).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->run(action)}.create();runtime.showDialog(d)}
    fun show(){
        root=column()
        val sc=ScrollView(activity).apply{addView(root);isFillViewport=true}
        val container=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL}
        container.addView(sc,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
        selectionBar=column()
        val bar=selectionBar
        selectionSummary=text("No tabs selected").apply{accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE}
        bar.addView(selectionSummary)
        selectionActions=NativeUiComponents.button(activity,"Selection actions",false){run{actionChooser(chosen.toSet())}}
        clearSelection=NativeUiComponents.button(activity,"Clear selection",false){run{chosen.clear();renderRows()}}
        val buttons=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL}
        buttons.addView(selectionActions,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f))
        buttons.addView(clearSelection,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f))
        bar.addView(buttons);container.addView(bar)
        dialog=AlertDialog.Builder(activity).setTitle(if(privateMode)"Private workspaces" else "IceravenX workspaces").setView(container).setNegativeButton("Close",null).create()
        rebuild();runtime.showDialog(dialog!!)
    }
    private fun updateSelection(){
        val hidden=chosen.count{it !in visibleKeys}
        selectionSummary.text=if(chosen.isEmpty())"No tabs selected" else "${chosen.size} selected${if(hidden>0)" · $hidden outside this view" else ""}"
        selectionActions.isEnabled=chosen.isNotEmpty();clearSelection.isEnabled=chosen.isNotEmpty()
        selectionBar.visibility=if(chosen.isEmpty())View.GONE else View.VISIBLE
    }
    private fun rebuild(){
        val (book,tabs)=runtime.state(privateMode);chosen.retainAll(tabs.map{it.key}.toSet());if(filter!=null&&book.groups.none{it.id==filter})filter=null
        root.removeAllViews()
        root.addView(text(if(privateMode)"Private session only. No saved URLs, export, expiry or persistent private history. Unlock in Iceraven first." else "Native tabs · ${tabs.size}. Groups are organizational, not cookie containers."))
        val groups=book.groups.sortedBy{it.name.lowercase(java.util.Locale.ROOT)}
        val groupLabels=listOf("All workspaces")+groups.map{g->"${g.name} · ${tabs.count{book.member(it.key)?.group==g.id}}"}
        choices(root,groupLabels,if(filter==null)0 else groups.indexOfFirst{it.id==filter}+1){i->filter=if(i==0)null else groups[i-1].id;page=0;renderRows()}
        val search=input(root,"Search title or URL",query)
        search.filters=arrayOf(InputFilter.LengthFilter(200))
        search.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){run{query=s.toString();page=0;renderRows()}}
            override fun afterTextChanged(s:Editable?){}
        })
        root.addView(text("Sort tabs within workspaces"))
        choices(root,WorkspaceSort.entries.map{it.name.lowercase().replaceFirstChar(Char::uppercase)},sort.ordinal){sort=WorkspaceSort.entries[it];page=0;renderRows()}
        root.addView(CheckBox(activity).apply{text="Duplicates only";NativeUiComponents.touchTarget(this);isChecked=duplicates;setOnCheckedChangeListener{_,v->run{duplicates=v;page=0;renderRows()}}})
        button(root,"New workspace"){editGroup(null)}
        editWorkspace=NativeUiComponents.button(activity,"Edit selected workspace",filter!=null){run{runtime.state(privateMode).first.group(requireNotNull(filter))?.let(::editGroup)}}
        deleteWorkspace=NativeUiComponents.button(activity,"Delete selected workspace",filter!=null&&filter!="inbox"){run{
            val id=requireNotNull(filter);confirm("Delete workspace?","Tabs will remain open and move to Inbox. Saved snapshots stay in Inbox."){runtime.edit(privateMode){b,_->b.remove(id)};filter=null;rebuild()}
        }}
        root.addView(editWorkspace);root.addView(deleteWorkspace)
        rows=column();root.addView(rows);renderRows()
        if(!privateMode){
            button(root,"Save workspace snapshot",true){saveSnapshot()}
            button(root,"Snapshots (${book.snapshots.size})",book.snapshots.isNotEmpty()){snapshots()}
            button(root,"Recently closed (${book.closed.size})",book.closed.isNotEmpty()){recent()}
            button(root,"Export workspace layout and snapshots"){confirm("Copy regular workspace data?","Saved URL paths may be sensitive. Native tab IDs, recent history and private data are excluded."){notify(runtime.export(activity))}}
            button(root,"Import workspace export"){confirm("Import reviewed workspace data?","Adds nonconflicting groups and snapshots only. Imported expiry is disabled until explicitly edited. No tab is opened."){notify(runtime.importLayout(activity));rebuild()}}
        }
    }
    private fun renderRows(){
        if(!::rows.isInitialized)return
        val (book,tabs)=runtime.state(privateMode)
        collapsed.retainAll(book.groups.map{it.id}.toSet()+ManagerPresentation.UNASSIGNED)
        if(filter!=null&&book.groups.none{it.id==filter})filter=null
        editWorkspace.isEnabled=filter!=null;deleteWorkspace.isEnabled=filter!=null&&filter!="inbox"
        chosen.retainAll(tabs.map{it.key}.toSet())
        val model=ManagerPresentation.workspaces(book,tabs,filter,query,sort,duplicates,collapsed,page,chosen)
        page=model.page
        visibleKeys=model.sections.flatMap{it.rows}.map{it.key}.toSet()
        rows.removeAllViews()
        rows.addView(text("${model.matching.size} matching tabs · page ${page+1}/${model.pages}"))
        button(rows,"Select up to 64 matching tabs (including collapsed groups)",model.matching.isNotEmpty()){
            chosen.clear();chosen.addAll(model.matching.take(ManagerPresentation.SELECTION_LIMIT));renderRows()
        }
        if(model.pages>1){button(rows,"Previous page",page>0){page--;renderRows()};button(rows,"Next page",page+1<model.pages){page++;renderRows()}}
        if(model.matching.isEmpty())rows.addView(text("No matching tabs. Change the search or workspace filter."))
        for(section in model.sections){
            val heading=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL}
            val stripe=View(activity).apply{setBackgroundColor(section.color.argb)}
            heading.addView(stripe,LinearLayout.LayoutParams(dp(5),ViewGroup.LayoutParams.MATCH_PARENT))
            val expand=NativeUiComponents.button(activity,"${if(section.expanded)"Collapse" else "Expand"} ${section.name} · ${section.count} tabs · ${section.color.name.lowercase()}"){
                run{if(section.expanded)collapsed.add(section.id)else collapsed.remove(section.id);page=0;renderRows()}
            }
            heading.addView(expand,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));rows.addView(heading)
            if(section.expanded&&section.count>0&&section.rows.isEmpty())rows.addView(text("Tabs in this group are on another page."))
            for(t in section.rows){
                val flags=listOfNotNull(if(t.selected)"Active" else null,if(book.protected(t.key))"Pinned" else null,if(t.suspended)"No active engine" else null,if(t.busy)"Busy" else null).joinToString(" · ")
                val row=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(8),dp(4),0,dp(4))}
                val cb=CheckBox(activity).apply{
                    text="${label(t.title.ifBlank{t.url},140)}\n${label(t.url)}${if(flags.isEmpty())"" else " · $flags"}"
                    NativeUiComponents.touchTarget(this);isChecked=t.key in chosen
                    setOnClickListener{
                        val requested=isChecked;isChecked=t.key in chosen
                        run{
                            val live=runtime.state(privateMode).second.any{it.key==t.key}
                            if(!live){renderRows();return@run}
                            if(requested&&t.key !in chosen&&chosen.size>=ManagerPresentation.SELECTION_LIMIT)notify("Select at most 64 tabs")
                            else{if(requested)chosen.add(t.key)else chosen.remove(t.key);isChecked=t.key in chosen;updateSelection()}
                        }
                    }
                }
                row.addView(cb)
                val actions=NativeUiComponents.button(activity,"Tab actions · tap or swipe") {run{actionChooser(setOf(t.key))}}
                actions.contentDescription="Actions for ${label(t.title.ifBlank{t.url},100)}"
                NativeUiComponents.swipeToClick(actions);row.addView(actions);rows.addView(row)
            }
        }
        button(rows,"Refresh live tabs"){rebuild()}
        updateSelection()
    }
    /** Snapshot the exact identities before presenting actions; never change state just by swiping. */
    private fun actionChooser(keys:Set<TabKey>){
        require(keys.isNotEmpty()&&keys.size<=ManagerPresentation.SELECTION_LIMIT)
        val (book,tabs)=runtime.state(privateMode)
        require(tabs.count{it.key in keys}==keys.size)
        val managed=keys.all{book.member(it)!=null}
        val form=column()
        form.addView(text("${keys.size} tabs selected for this action${if(keys.any{it !in visibleKeys})" · includes tabs outside this view" else ""}"))
        val d=AlertDialog.Builder(activity).setTitle("Reviewed tab actions").setView(ScrollView(activity).apply{addView(form)}).setNegativeButton("Cancel",null).create()
        fun option(title:String,enabled:Boolean=true,action:()->Unit){button(form,title,enabled){d.dismiss();action()}}
        option("Open tab",keys.size==1){notify(runtime.act(privateMode,keys,"select"))}
        option("Move to workspace",managed){
            val available=runtime.state(privateMode).first.groups.sortedBy{it.name}
            runtime.showDialog(AlertDialog.Builder(activity).setTitle("Move ${keys.size} tabs to…").setItems(available.map{it.name}.toTypedArray()){_,i->run{
                runtime.edit(privateMode){b,_->b.assign(keys,available[i].id)};renderRows()
            }}.setNegativeButton("Cancel",null).create())
        }
        option("Pin / protect",managed){runtime.edit(privateMode){b,_->b.pin(keys,true)};renderRows()}
        option("Unpin",managed){runtime.edit(privateMode){b,_->b.pin(keys,false)};renderRows()}
        option("Close unprotected tabs"){
            confirm("Close ${keys.size} tabs?","Protected and busy tabs are skipped. Native browser owns closure."){notify(runtime.act(privateMode,keys,"close"));chosen.removeAll(keys);rebuild()}
        }
        option("Suspend eligible tabs",!privateMode){
            confirm("Suspend ${keys.size} tabs?","Only eligible inactive normal tabs without forms, downloads, media or prompts are requested. The browser owns engine restoration."){notify(runtime.act(false,keys,"suspend"));renderRows()}
        }
        runtime.showDialog(d)
    }
    private fun editGroup(existing:WorkspaceGroup?){
        val form=column();val name=input(form,"Workspace name",existing?.name.orEmpty());val domain=input(form,"Auto-group exact host (optional)",existing?.domain.orEmpty());val sub=CheckBox(activity).apply{text="Include subdomains";NativeUiComponents.touchTarget(this);isChecked=existing?.subdomains==true;form.addView(this)}
        var color=existing?.color ?: GroupColor.BLUE;form.addView(text("Group color"));choices(form,GroupColor.entries.map{it.name},color.ordinal){color=GroupColor.entries[it]}
        val ttl=if(privateMode)null else input(form,"Auto-close inactive eligible tabs after hours (0 = off; 24 minimum)",existing?.expireHours?.toString() ?: "0",true)
        val d=AlertDialog.Builder(activity).setTitle(if(existing==null)"New workspace" else "Edit workspace").setView(ScrollView(activity).apply{addView(form)}).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->run{
            val group=WorkspaceGroup(existing?.id ?: UUID.randomUUID().toString(),name.text.toString().trim(),color,domain.text.toString().trim().lowercase(java.util.Locale.ROOT),sub.isChecked,ttl?.text?.toString()?.toInt() ?: 0)
            runtime.edit(privateMode){b,_->b.upsert(group)};filter=group.id;rebuild()
        }}.create();runtime.showDialog(d)
    }
    private fun saveSnapshot(){val (book,_)=runtime.state(false);val groups=book.groups.sortedBy{it.name};val form=column();var group=filter?.let{book.group(it)} ?: groups.first();form.addView(text("Snapshot workspace"));choices(form,groups.map{it.name},groups.indexOf(group)){group=groups[it]};val name=input(form,"Snapshot label","Snapshot");form.addView(text("Saves up to 64 query-free web URLs and pin flags. No cookies, form data, back stack or private URLs."));val d=AlertDialog.Builder(activity).setTitle("Save snapshot").setView(ScrollView(activity).apply{addView(form)}).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->run{runtime.edit(false){b,t->b.save(group.id,name.text.toString().trim(),t,System.currentTimeMillis())};rebuild()}}.create();runtime.showDialog(d)}
    private fun snapshots(){val (book,_)=runtime.state(false);val values=book.snapshots;val d=AlertDialog.Builder(activity).setTitle("Saved snapshots").setItems(values.map{"${it.label} · ${it.tabs.size} URLs"}.toTypedArray()){_,i->run{val snap=values[i];val options=AlertDialog.Builder(activity).setTitle(snap.label).setItems(arrayOf("Restore missing URLs","Delete snapshot")){_,j->run{if(j==0)confirm("Restore snapshot?","Opens missing public web URLs in their original workspace. Existing matching URLs are not duplicated."){notify(runtime.restore(snap));rebuild()}else confirm("Delete snapshot?","Live tabs will not change."){runtime.edit(false){b,_->b.copy(snapshots=b.snapshots.filterNot{it.id==snap.id})};rebuild()}}}.setNegativeButton("Cancel",null).create();runtime.showDialog(options)}}.setNegativeButton("Cancel",null).create();runtime.showDialog(d)}
    private fun recent(){val (book,_)=runtime.state(false);val values=book.closed;val labels=values.map{label(it.url,180)}+"Clear module recent history";val d=AlertDialog.Builder(activity).setTitle("Recently closed").setItems(labels.toTypedArray()){_,i->run{if(i==values.size)confirm("Clear recently closed?","Removes only the workspace recent list."){runtime.edit(false){b,_->b.copy(closed=emptyList())};rebuild()}else confirm("Reopen tab?",label(values[i].url,500)){notify(runtime.reopen(values[i]));rebuild()}}}.setNegativeButton("Cancel",null).create();runtime.showDialog(d)}
}
