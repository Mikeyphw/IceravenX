package io.github.mikeyphw.iceravenx.runtime

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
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
    private lateinit var rows:LinearLayout
    private lateinit var root:LinearLayout
    private fun dp(n:Int)=(n*activity.resources.displayMetrics.density).toInt()
    private fun column()=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(8),dp(14),dp(8))}
    private fun text(value:String)=TextView(activity).apply{text=value;setPadding(0,dp(6),0,dp(6))}
    private fun label(raw:String,limit:Int=220)=raw.filterNot{it.isISOControl()||it.code in 0x202a..0x202e||it.code in 0x2066..0x2069}.take(limit)
    private fun notify(message:String){Toast.makeText(activity,message,Toast.LENGTH_SHORT).show()}
    private fun run(action:()->Unit){try{runtime.state(privateMode);action()}catch(_:Exception){notify("Workspace action refused. Refresh the live tabs and try again.") }catch(_:LinkageError){notify("Native workspace surface unavailable.")}}
    private fun button(parent:LinearLayout,title:String,enabled:Boolean=true,action:()->Unit){parent.addView(Button(activity).apply{text=title;setAllCaps(false);isEnabled=enabled;setOnClickListener{run(action)}})}
    private fun input(parent:LinearLayout,title:String,value:String="",number:Boolean=false):EditText {
        parent.addView(text(title));return EditText(activity).apply{setSingleLine(true);inputType=if(number)InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT;setText(value);parent.addView(this)}
    }
    private fun choices(parent:LinearLayout,labels:List<String>,position:Int,action:(Int)->Unit):Spinner {
        val s=Spinner(activity);val adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_item,labels).apply{setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)}
        s.adapter=adapter;s.setSelection(position.coerceIn(0,labels.lastIndex));parent.addView(s);var last=s.selectedItemPosition
        s.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:android.widget.AdapterView<*>?){};override fun onItemSelected(p:android.widget.AdapterView<*>?,v:View?,i:Int,id:Long){if(i!=last){last=i;run{action(i)}}}}
        return s
    }
    private fun confirm(title:String,message:String,action:()->Unit){val d=AlertDialog.Builder(activity).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->run(action)}.create();runtime.showDialog(d)}
    fun show(){root=column();val sc=ScrollView(activity).apply{addView(root)};dialog=AlertDialog.Builder(activity).setTitle(if(privateMode)"Private workspaces" else "IceravenX workspaces").setView(sc).setNegativeButton("Close",null).create();rebuild();runtime.showDialog(dialog!!)}
    private fun rebuild(){
        val (book,tabs)=runtime.state(privateMode);chosen.retainAll(tabs.map{it.key}.toSet());if(filter!=null&&book.groups.none{it.id==filter})filter=null
        root.removeAllViews()
        root.addView(text(if(privateMode)"Private session only. No saved URLs, export, expiry or persistent private history. Unlock in Iceraven first." else "Native tabs · ${tabs.size}. Groups are organizational, not cookie containers."))
        val groups=book.groups.sortedBy{it.name.lowercase(java.util.Locale.ROOT)}
        val groupLabels=listOf("All workspaces")+groups.map{g->"${g.name} · ${tabs.count{book.member(it.key)?.group==g.id}}"}
        choices(root,groupLabels,if(filter==null)0 else groups.indexOfFirst{it.id==filter}+1){i->filter=if(i==0)null else groups[i-1].id;page=0;renderRows()}
        val search=input(root,"Search title or URL",query)
        button(root,"Apply search"){query=search.text.toString().take(200);page=0;renderRows()}
        choices(root,WorkspaceSort.entries.map{it.name.lowercase().replaceFirstChar(Char::uppercase)},sort.ordinal){sort=WorkspaceSort.entries[it];page=0;renderRows()}
        root.addView(CheckBox(activity).apply{text="Duplicates only";isChecked=duplicates;setOnCheckedChangeListener{_,v->run{duplicates=v;page=0;renderRows()}}})
        button(root,"New workspace"){editGroup(null)}
        button(root,"Edit selected workspace",filter!=null){runtime.state(privateMode).first.group(filter!!)?.let(::editGroup)}
        button(root,"Delete selected workspace",filter!=null&&filter!="inbox"){
            val id=filter!!;confirm("Delete workspace?","Tabs will remain open and move to Inbox. Saved snapshots stay in Inbox."){runtime.edit(privateMode){b,_->b.remove(id)};filter=null;rebuild()}
        }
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
        val (book,tabs)=runtime.state(privateMode);val list=book.visible(tabs,filter,query,sort,duplicates);val count=list.size;val maxPage=((count-1).coerceAtLeast(0))/40;page=page.coerceIn(0,maxPage)
        chosen.retainAll(tabs.map{it.key}.toSet());rows.removeAllViews();rows.addView(text("$count matching tabs · ${chosen.size} selected · page ${page+1}/${maxPage+1}"))
        button(rows,"Select first 64 matching tabs",list.isNotEmpty()){chosen.clear();chosen.addAll(list.take(64).map{it.key});renderRows()}
        button(rows,"Clear selection",chosen.isNotEmpty()){chosen.clear();renderRows()}
        button(rows,"Previous page",page>0){page--;renderRows()};button(rows,"Next page",page<maxPage){page++;renderRows()}
        for(t in list.drop(page*40).take(40)){
            val g=book.member(t.key)?.let{book.group(it.group)};val flags=listOfNotNull(if(t.selected)"Selected" else null,if(book.protected(t.key))"Pinned" else null,if(t.suspended)"No active engine" else null,if(t.busy)"Busy" else null).joinToString(" · ")
            val row=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(4),0,dp(4))}
            val stripe=View(activity).apply{setBackgroundColor(g?.color?.argb ?: GroupColor.SLATE.argb)};row.addView(stripe,LinearLayout.LayoutParams(dp(5),ViewGroup.LayoutParams.MATCH_PARENT))
            val cb=CheckBox(activity).apply{text="${label(t.title.ifBlank{t.url},140)}\n${label(t.url)}\n${g?.name ?: "Unassigned"}${if(flags.isEmpty())"" else " · $flags"}";isChecked=t.key in chosen;setOnCheckedChangeListener{_,v->run{if(v){if(chosen.size>=64){notify("Select at most 64 tabs");renderRows();return@run};chosen.add(t.key)}else chosen.remove(t.key);renderRows()}}}
            row.addView(cb,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));rows.addView(row)
        }
        button(rows,"Open selected tab",chosen.size==1){notify(runtime.act(privateMode,chosen.toSet(),"select"))}
        button(rows,"Move selected tabs",chosen.isNotEmpty()){val available=book.groups.sortedBy{it.name};val d=AlertDialog.Builder(activity).setTitle("Move selected tabs to…").setItems(available.map{it.name}.toTypedArray()){_,i->run{runtime.edit(privateMode){b,_->b.assign(chosen.toSet(),available[i].id)};renderRows()}}.setNegativeButton("Cancel",null).create();runtime.showDialog(d)}
        button(rows,"Pin / protect selection",chosen.isNotEmpty()){runtime.edit(privateMode){b,_->b.pin(chosen.toSet(),true)};renderRows()}
        button(rows,"Unpin selection",chosen.isNotEmpty()){runtime.edit(privateMode){b,_->b.pin(chosen.toSet(),false)};renderRows()}
        button(rows,"Close selected unprotected tabs",chosen.isNotEmpty()){val selected=chosen.toSet();confirm("Close ${selected.size} selected tabs?","Protected and busy tabs are skipped. Native browser owns closure."){notify(runtime.act(privateMode,selected,"close"));chosen.clear();rebuild()}}
        button(rows,"Suspend eligible selection",chosen.isNotEmpty()&&!privateMode){val selected=chosen.toSet();confirm("Suspend selected tabs?","Only eligible inactive normal tabs without forms, downloads, media or prompts are requested. The browser owns engine restoration."){notify(runtime.act(false,selected,"suspend"));renderRows()}}
        button(rows,"Refresh live tabs"){rebuild()}
    }
    private fun editGroup(existing:WorkspaceGroup?){
        val form=column();val name=input(form,"Workspace name",existing?.name.orEmpty());val domain=input(form,"Auto-group exact host (optional)",existing?.domain.orEmpty());val sub=CheckBox(activity).apply{text="Include subdomains";isChecked=existing?.subdomains==true;form.addView(this)}
        var color=existing?.color ?: GroupColor.BLUE;form.addView(text("Group color"));choices(form,GroupColor.entries.map{it.name},color.ordinal){color=GroupColor.entries[it]}
        val ttl=if(privateMode)null else input(form,"Auto-close inactive eligible tabs after hours (0 = off; 24 minimum)",existing?.expireHours?.toString() ?: "0",true)
        val d=AlertDialog.Builder(activity).setTitle(if(existing==null)"New workspace" else "Edit workspace").setView(ScrollView(activity).apply{addView(form)}).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->run{
            val group=WorkspaceGroup(existing?.id ?: UUID.randomUUID().toString(),name.text.toString().trim(),color,domain.text.toString().trim().lowercase(java.util.Locale.ROOT),sub.isChecked,ttl?.text?.toString()?.toInt() ?: 0)
            runtime.edit(privateMode){b,_->b.upsert(group)};filter=group.id;rebuild()
        }}.create();runtime.showDialog(d)
    }
    private fun saveSnapshot(){val (book,_)=runtime.state(false);val groups=book.groups.sortedBy{it.name};val form=column();var group=filter?.let{book.group(it)} ?: groups.first();form.addView(text("Snapshot workspace"));choices(form,groups.map{it.name},groups.indexOf(group)){group=groups[it]};val name=input(form,"Snapshot label","Snapshot");form.addView(text("Saves up to 64 query-free web URLs and pin flags. No cookies, form data, back stack or private URLs."));val d=AlertDialog.Builder(activity).setTitle("Save snapshot").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Save"){_,_->run{runtime.edit(false){b,t->b.save(group.id,name.text.toString().trim(),t,System.currentTimeMillis())};rebuild()}}.create();runtime.showDialog(d)}
    private fun snapshots(){val (book,_)=runtime.state(false);val values=book.snapshots;val d=AlertDialog.Builder(activity).setTitle("Saved snapshots").setItems(values.map{"${it.label} · ${it.tabs.size} URLs"}.toTypedArray()){_,i->run{val snap=values[i];val options=AlertDialog.Builder(activity).setTitle(snap.label).setItems(arrayOf("Restore missing URLs","Delete snapshot")){_,j->run{if(j==0)confirm("Restore snapshot?","Opens missing public web URLs in their original workspace. Existing matching URLs are not duplicated."){notify(runtime.restore(snap));rebuild()}else confirm("Delete snapshot?","Live tabs will not change."){runtime.edit(false){b,_->b.copy(snapshots=b.snapshots.filterNot{it.id==snap.id})};rebuild()}}}.setNegativeButton("Cancel",null).create();runtime.showDialog(options)}}.setNegativeButton("Cancel",null).create();runtime.showDialog(d)}
    private fun recent(){val (book,_)=runtime.state(false);val values=book.closed;val labels=values.map{label(it.url,180)}+"Clear module recent history";val d=AlertDialog.Builder(activity).setTitle("Recently closed").setItems(labels.toTypedArray()){_,i->run{if(i==values.size)confirm("Clear recently closed?","Removes only the workspace recent list."){runtime.edit(false){b,_->b.copy(closed=emptyList())};rebuild()}else confirm("Reopen tab?",label(values[i].url,500)){notify(runtime.reopen(values[i]));rebuild()}}}.setNegativeButton("Cancel",null).create();runtime.showDialog(d)}
}
