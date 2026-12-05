import {api} from "./api.js";
import {filterLinks,selection,handoff,permissionOrigin,record,webUrl,type Kind,type Link,type Filter} from "./model.js";
import {linkActions} from "./link-presentation.js";
const b=api();
function el<T extends HTMLElement>(id:string):T{const n=document.getElementById(id);if(!n)throw Error(`Missing control ${id}`);return n as T;}
const status=el<HTMLParagraphElement>("status"),list=el<HTMLDivElement>("links"),out=el<HTMLTextAreaElement>("output"),selected=new Set<string>();
let rows:Link[]=[],token="",busy=false,canDownload=false,collected=false;
const buttons=["collect","grant","select","clear","copy","json","saveJson","batch","route","download","options","framePermission","ap-apply","ap-remove","ap-inspect"];
const say=(s:string)=>{status.textContent=s;};
function filter():Filter{return {query:el<HTMLInputElement>("search").value,domain:el<HTMLInputElement>("domain").value,kind:el<HTMLSelectElement>("kind").value as Kind|"all",sort:el<HTMLSelectElement>("sort").value as Filter["sort"]};}
function clearOutput(){out.value="";out.hidden=true;el("output-panel").hidden=true;const holder=el("exportLink");for(const a of holder.querySelectorAll("a"))URL.revokeObjectURL(a.href);holder.replaceChildren();}
function showOutput(text:string){out.value=text;out.hidden=false;el("output-panel").hidden=false;}
function controls(){
    const filtered=filterLinks(rows,filter()),state=linkActions(rows,filtered,selected,canDownload);
    const selectionOnly=["copy","json","saveJson","clear"];
    for(const id of buttons)el<HTMLButtonElement>(id).disabled=busy||(selectionOnly.includes(id)&&state.count===0)||(id==="route"&&!state.route)||(id==="batch"&&!state.batch)||(id==="download"&&!state.download)||(id==="select"&&!filtered.length);
    for(const checkbox of list.querySelectorAll<HTMLInputElement>("input[type=checkbox]"))checkbox.disabled=busy;
    el("count").textContent=`${state.count} selected / ${rows.length} collected · ${filtered.length} shown${state.hidden?` · ${state.hidden} selected outside filters`:""}`;
    el("selection-review").textContent=state.count?`${state.count} reviewed URL(s). ${state.hidden?`${state.hidden} outside the current filters. `:""}${state.eligible?"HTTPS handoff candidates; check destinations and limits.":"Selection contains URLs not eligible for native handoff or browser download. Copy/export remains available."}${!state.batch&&state.eligible?" Batch size or text limit exceeded.":""}${!canDownload?" Browser downloads unavailable until enabled and collected.":""}`:"Select links to review actions.";
    const urls=el("selected-urls");urls.replaceChildren();for(const item of selection(rows,selected)){const li=document.createElement("li");li.textContent=item.url;urls.append(li);}el("selection-details").hidden=state.count===0;
}
function render(){
    list.replaceChildren();const filtered=filterLinks(rows,filter());const fragment=document.createDocumentFragment();
    for(const item of filtered){
        const row=document.createElement("article"),label=document.createElement("label"),check=document.createElement("input");check.type="checkbox";check.checked=selected.has(item.url);check.addEventListener("change",()=>{if(busy)return;if(check.checked)selected.add(item.url);else selected.delete(item.url);clearOutput();controls();});
        const name=document.createElement("span");name.textContent=item.label||item.url;name.className="link-title";label.append(check,name);
        const meta=document.createElement("p");meta.className="link-meta";meta.textContent=`${item.kind} · ${new URL(item.url).hostname} · ${item.frame===0?"Top document":"Frame "+item.frame}`;
        const url=document.createElement("p");url.textContent=item.url;url.className="url";
        const detail=document.createElement("details"),summary=document.createElement("summary");summary.textContent="Inspect source and URL";const info=document.createElement("p");info.textContent=`URL: ${item.url}\nSource origin: ${item.origin}\nFrame ID: ${item.frame}\nScheme: ${new URL(item.url).protocol}`;detail.append(summary,info);
        const open=document.createElement("a");open.href=item.url;open.target="_blank";open.rel="noopener noreferrer";open.textContent="Open in browser";open.className="action-link";row.append(label,meta,url,detail,open);fragment.append(row);
    }
    list.append(fragment);if(!filtered.length){const p=document.createElement("p");p.className="empty";p.textContent=!collected?"No collection yet. Collect links from the current tab.":!rows.length?"No eligible links found on this document.":"No matching links. Change filters to view other collected links.";list.append(p);}controls();
}
function decodeLinks(value:unknown):Link[]{
    if(!Array.isArray(value)||value.length>1000)throw Error("Invalid collection response");
    const seen=new Set<string>();return value.map(v=>{
        if(!record(v)||typeof v.url!=="string"||webUrl(v.url)?.href!==v.url||seen.has(v.url)||typeof v.label!=="string"||v.label.length>200||typeof v.kind!=="string"||!["link","image","audio","video"].includes(v.kind)||typeof v.origin!=="string"||webUrl(v.origin)?.origin!==v.origin||typeof v.frame!=="number"||!Number.isSafeInteger(v.frame)||v.frame<0)throw Error("Invalid collection row");seen.add(v.url);return {url:v.url,label:v.label,kind:v.kind as Kind,origin:v.origin,frame:v.frame};
    });
}
async function op(f:()=>Promise<void>){if(busy)return;busy=true;controls();try{await f();}catch(e){say(e instanceof Error?e.message:"Operation refused");}finally{busy=false;controls();}}
function action(id:string,f:()=>Promise<void>){el(id).addEventListener("click",()=>void op(f));}
function response(v:unknown):Record<string,unknown>{if(!record(v)||v.ok!==true)throw Error(record(v)&&typeof v.error==="string"?v.error:"Background unavailable; collect again");return v;}
action("collect",async()=>{rows=[];token="";canDownload=false;collected=false;selected.clear();clearOutput();render();const r=response(await b.runtime.sendMessage({version:1,type:"collect"}));if(typeof r.token!=="string"||!r.token||typeof r.frames!=="number"||!Number.isSafeInteger(r.frames)||r.frames<1||typeof r.truncated!=="boolean")throw Error("Invalid response");rows=decodeLinks(r.items);collected=true;token=r.token;canDownload=record(r.capabilities)&&r.capabilities.download===true;render();say(`${rows.length} links from ${r.frames} accessible frame(s). ${r.truncated?"Collection limit reached. ":""}Collect again after page changes. Automatic native bridge unavailable.`);});
action("framePermission",async()=>{if(!b.permissions)throw Error("Permissions unavailable");say(await b.permissions.request({permissions:["webNavigation"]})?"Frame identity permission granted. Grant each site and enable frames in Options.":"Frame identity permission denied; top-only collection remains available.");});
action("grant",async()=>{if(!b.permissions)throw Error("Optional permissions unavailable");const origin=permissionOrigin(el<HTMLInputElement>("origin").value.trim());if(!origin)throw Error("Enter an exact HTTP(S) site URL");const allowed=await b.permissions.request({origins:[origin]});say(allowed?`Granted ${origin}. Enable frames in Options and collect again.`:"Permission denied; existing access unchanged.");});
for(const id of ["search","domain","kind","sort"])el(id).addEventListener("input",render);
el("select").addEventListener("click",()=>{if(busy)return;filterLinks(rows,filter()).forEach(x=>selected.add(x.url));clearOutput();render();});el("clear").addEventListener("click",()=>{if(busy)return;selected.clear();clearOutput();render();});
function chosen(){const v=selection(rows,selected);if(!v.length)throw Error("Select links first");return v;}
async function show(text:string,description:string){clearOutput();showOutput(text);out.focus();out.select();try{await navigator.clipboard.writeText(text);say(description+" Copied to clipboard.");}catch{say(description+" Clipboard unavailable; copy the selected text manually.");}}
action("copy",async()=>show(chosen().map(x=>x.url).join("\n"),"Selected URLs may include private tokens; share only with trusted destinations."));
action("json",async()=>show(JSON.stringify({version:1,links:chosen()},null,2),"JSON export includes source origin and URL. Review before sharing."));
action("saveJson",async()=>{const text=JSON.stringify({version:1,links:chosen()},null,2);clearOutput();showOutput(text);const url=URL.createObjectURL(new Blob([text],{type:"application/json"}));const a=document.createElement("a");a.href=url;a.download="iceravenx-links.json";a.textContent="Tap to save JSON (if supported)";const holder=el("exportLink");for(const previous of holder.querySelectorAll("a"))URL.revokeObjectURL(previous.href);holder.replaceChildren(a);say("Review exported data, then tap the save link. Browser controls file saving; copy text if unavailable.");});
action("batch",async()=>show(handoff(chosen(),"batch"),"Open IceravenX companion → Downloads & URL routing → Managed downloads → Import W01 batch, review destination and queue explicitly."));
action("route",async()=>show(handoff(chosen(),"route"),"Open IceravenX companion → Downloads & URL routing → Rule simulator → Import W01 route. This previews the native decision, not automatic navigation."));
action("download",async()=>{if(!linkActions(rows,filterLinks(rows,filter()),selected,canDownload).download)throw Error("Selection is not eligible for browser downloads");const urls=chosen().map(x=>x.url);if(!b.permissions)throw Error("Browser download permission unavailable");if(!await b.permissions.request({permissions:["downloads"]}))throw Error("Download permission denied");const r=response(await b.runtime.sendMessage({version:1,type:"download",token,urls}));if(!Array.isArray(r.results))throw Error("Unknown dispatch result; do not repeat blindly");clearOutput();showOutput(JSON.stringify(r.results,null,2));say("Browser requests reported below. REQUESTED is not completion; UNKNOWN is not safe to retry automatically.");});
action("options",async()=>{if(!b.runtime.openOptionsPage)throw Error("Open settings from the Add-ons manager");await b.runtime.openOptionsPage();});
window.addEventListener("pagehide",clearOutput);
render();

for(const mode of ["apply","remove","inspect"] as const)action(`ap-${mode}`,async()=>{const r=await b.runtime.sendMessage({version:1,type:"appearance",mode});if(!record(r)||r.ok!==true)throw Error(record(r)&&typeof r.reason==="string"?r.reason:"Appearance operation refused");say(mode==="inspect"?"Inspector ready on the webpage. Close the popup and tap an element.":r.reason==="REMOVED"?"Appearance removed (or disabled for this site).":"Appearance applied to current document.");});

const grantInput=document.getElementById("origin") as HTMLInputElement,grantPreview=document.getElementById("grant-preview")!;
grantInput.addEventListener("input",()=>{const pattern=permissionOrigin(grantInput.value.trim());grantPreview.textContent=pattern?`Browser permission pattern: ${pattern} (host, scheme and all paths).` : "Enter a valid HTTP(S) site URL.";});
