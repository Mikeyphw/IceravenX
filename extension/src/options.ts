import {MEDIA_KEY,mediaSettings} from "./media.js";
import {ownPermissionInventory} from "./permission-inventory.js";
import {APPEARANCE_KEY,REVOCATION_KEY,defaultAppearance} from "./appearance.js";
import {api,type Permissions} from "./api.js";
import {defaults,settings,permissionOrigin,type Settings} from "./model.js";
import {negotiateBridge} from "./bridge.js";
import {reviewAction} from "./ui-review.js";
import {observeSettings,readStored,saveReviewed,settingsOperation,sameStored} from "./settings-session.js";
const b=api(),keys=["enabled","images","media","frames","downloads"] as const;
const input=(id:string)=>document.getElementById(id) as HTMLInputElement;
const button=(id:string)=>document.getElementById(id) as HTMLButtonElement;
const status=document.getElementById("status")!,state=document.getElementById("settings-state")!;
let expected:unknown,loaded=false,writing=false;
function say(text:string){status.textContent=text;}
function enableCollector(value:boolean){for(const k of keys)input(k).disabled=!value;button("save").disabled=!value;}
function changeState(){if(loaded&&!writing)state.textContent=keys.some(k=>input(k).checked!==settings(expected)[k])?"Unsaved collector draft.":"Matches the last loaded settings.";}
function grantRow(label:string,request:Permissions):HTMLElement{
    const row=document.createElement("div"),name=document.createElement("span"),revoke=document.createElement("button");row.className="permissions-row";name.textContent=label;revoke.textContent="Revoke";revoke.setAttribute("aria-label",`Revoke ${label}`);row.append(name,revoke);
    revoke.onclick=()=>void(async()=>{if(!await reviewAction("Revoke access?",`Remove ${label}. Existing appearance controllers may be invalidated.`,"Revoke access"))return;revoke.disabled=true;try{await settingsOperation(async()=>{
        if(!b.permissions)throw Error("Permissions unavailable");await b.storage.local.set({[REVOCATION_KEY]:crypto.randomUUID()});await b.permissions.remove(request);const remaining=ownPermissionInventory(await b.permissions.getAll());const present=(request.origins??[]).some(x=>remaining.origins.includes(x))||(request.permissions??[]).some(x=>remaining.apis.includes(x));say(present?"Access still reported; revocation not confirmed.":"Access no longer reported.");await showPermissions();
    });}catch(e){say(e instanceof Error?e.message:"Revocation refused");}finally{revoke.disabled=false;}})();return row;
}
async function showPermissions(){
    const list=document.getElementById("permissions")!;list.replaceChildren();if(!b.permissions?.getAll){list.textContent="Permission management unavailable.";return;}
    const p=ownPermissionInventory(await b.permissions.getAll());const apiRow=document.createElement("p");apiRow.textContent=`Granted APIs: ${p.apis.join(", ")||"None reported"}`;list.append(apiRow);
    for(const api of p.apis.filter(x=>["downloads","webNavigation"].includes(x)))list.append(grantRow(api,{permissions:[api]}));
    for(const origin of p.origins)list.append(grantRow(origin,{origins:[origin]}));
    if(!p.origins.length&&!p.apis.some(x=>["downloads","webNavigation"].includes(x))){const empty=document.createElement("p");empty.textContent="No optional grants reported.";list.append(empty);}
}
async function init(){enableCollector(false);expected=await readStored("settings");const s=expected===undefined?defaults:settings(expected);for(const k of keys)input(k).checked=s[k];loaded=true;enableCollector(true);state.textContent="Stored settings loaded.";}
for(const k of keys)input(k).addEventListener("change",changeState);
observeSettings("settings",()=>{if(!writing)state.textContent="Stored collector settings changed. Reload before saving.";});
button("save").onclick=()=>void(async()=>{if(!loaded||writing)return;writing=true;enableCollector(false);try{await settingsOperation(async()=>{const s={version:1} as Settings;for(const k of keys)s[k]=input(k).checked;await saveReviewed("settings",expected,s);expected=s;state.textContent="Collector settings saved and read back.";say("Settings saved. Existing page snapshots are not persisted.");});}catch(e){state.textContent=e instanceof Error?e.message:"Settings write refused.";}finally{writing=false;enableCollector(loaded);}})();
button("reset").onclick=()=>void(async()=>{if(!await reviewAction("Restore all defaults?","Collector, appearance and media preferences will be reset. Optional access revocations will be requested. Unsaved drafts will be discarded.","Reset and revoke"))return;button("reset").disabled=true;let reset=false;try{await settingsOperation(async()=>{
    await b.storage.local.set({settings:defaults,[MEDIA_KEY]:mediaSettings(undefined),[APPEARANCE_KEY]:defaultAppearance(),[REVOCATION_KEY]:crypto.randomUUID()});reset=true;
    const verified=sameStored(await readStored("settings"),defaults)&&sameStored(await readStored(MEDIA_KEY),mediaSettings(undefined))&&sameStored(await readStored(APPEARANCE_KEY),defaultAppearance());
    let complete=false;if(b.permissions){const p=ownPermissionInventory(await b.permissions.getAll());if(p.origins.length)await b.permissions.remove({origins:p.origins});await b.permissions.remove({permissions:["downloads","webNavigation"]});const after=ownPermissionInventory(await b.permissions.getAll());complete=!after.origins.length&&!after.apis.some(x=>["downloads","webNavigation"].includes(x));}
    await showPermissions();say(verified&&complete?"Defaults restored and optional grants absent on readback.":"Reset not fully confirmed. Inspect settings and optional grants.");
});}catch{say("Reset incomplete; inspect stored settings and optional grants before retrying.");}finally{if(reset){await init().catch(()=>{loaded=false;enableCollector(false);state.textContent="Reload required.";});window.dispatchEvent(new Event("icx-settings-reset"));}button("reset").disabled=false;}})();
button("reload-settings").onclick=()=>void(async()=>{if(await reviewAction("Reload stored settings?","Unsaved drafts on this page will be discarded.","Reload settings"))location.reload();})();
button("grant").onclick=()=>void(async()=>{try{await settingsOperation(async()=>{const p=permissionOrigin(input("origin").value.trim());if(!p||!b.permissions)throw Error("Invalid site URL or permission unavailable");say(await b.permissions.request({origins:[p]})?"Granted":"Denied");await showPermissions();});}catch(e){say(e instanceof Error?e.message:"Permission request unavailable.");}})();
b.permissions?.onRemoved?.addListener(()=>void showPermissions().catch(()=>say("Permission inventory unavailable; refresh settings.")));
document.getElementById("bridge")!.textContent=`Automatic bridge: ${negotiateBridge({version:1,type:"hello"}).reason}. Explicit user-mediated clipboard import remains available.`;
void init().catch(()=>{loaded=false;enableCollector(false);state.textContent="Unable to load settings; reload or use reviewed recovery.";});void showPermissions().then(()=>say("Optional access inventory loaded.")).catch(()=>say("Permission inventory unavailable."));

const grantInput=document.getElementById("origin") as HTMLInputElement,grantPreview=document.getElementById("grant-preview")!;
grantInput.addEventListener("input",()=>{const pattern=permissionOrigin(grantInput.value.trim());grantPreview.textContent=pattern?`Browser permission pattern: ${pattern} (host, scheme and all paths).` : "Enter a valid HTTP(S) site URL.";});
