import {MEDIA_KEY,mediaSettings} from "./media.js";
import {ownPermissionInventory} from "./permission-inventory.js";
import {APPEARANCE_KEY,REVOCATION_KEY,defaultAppearance} from "./appearance.js";
import {api} from "./api.js";
import {defaults,settings,permissionOrigin,type Settings} from "./model.js";
import {negotiateBridge} from "./bridge.js";
const b=api(),keys=["enabled","images","media","frames","downloads"] as const;
const input=(id:string)=>document.getElementById(id) as HTMLInputElement;
const status=document.getElementById("status")!;
function say(text:string){status.textContent=text;}
async function showPermissions(){const list=document.getElementById("permissions")!;list.replaceChildren();if(!b.permissions?.getAll){list.textContent="Permission management unavailable.";return;}const p=ownPermissionInventory(await b.permissions.getAll());const apiRow=document.createElement("p");apiRow.textContent=`Granted APIs: ${p.apis.join(", ")||"None reported"}`;list.append(apiRow);for(const origin of p.origins){const row=document.createElement("p"),button=document.createElement("button");row.append(document.createTextNode(origin+" "));button.textContent="Revoke";button.onclick=()=>void (async()=>{try{await b.storage.local.set({[REVOCATION_KEY]:crypto.randomUUID()});say(await b.permissions!.remove({origins:[origin]})?"Revoked":"Not revoked");await showPermissions();}catch{say("Revocation refused");}})();row.append(button);list.append(row);}}
async function init(){const value=(await b.storage.local.get("settings")).settings;const s=value===undefined?defaults:settings(value);for(const k of keys)input(k).checked=s[k];await showPermissions();}
document.getElementById("save")!.onclick=()=>void(async()=>{try{const s={version:1} as Settings;for(const k of keys)s[k]=input(k).checked;await b.storage.local.set({settings:s});say("Settings saved. Existing page snapshots are not persisted.");}catch{say("Settings write refused.");}})();
document.getElementById("reset")!.onclick=()=>void(async()=>{try{await b.storage.local.set({settings:defaults,[MEDIA_KEY]:mediaSettings(undefined),[APPEARANCE_KEY]:defaultAppearance(),[REVOCATION_KEY]:crypto.randomUUID()});if(b.permissions){const p=await b.permissions.getAll();if(p.origins?.length)await b.permissions.remove({origins:p.origins});await b.permissions.remove({permissions:["downloads","webNavigation"]});}await init();say("Defaults restored; verify listed optional grants.");}catch{say("Reset incomplete; inspect optional grants.");}})();
document.getElementById("grant")!.onclick=()=>void(async()=>{try{const p=permissionOrigin(input("origin").value.trim());if(!p||!b.permissions)throw Error();say(await b.permissions.request({origins:[p]})?"Granted":"Denied");await showPermissions();}catch{say("Invalid origin or permission unavailable.");}})();
document.getElementById("bridge")!.textContent=`Automatic bridge: ${negotiateBridge({version:1,type:"hello"}).reason}. Explicit user-mediated clipboard import remains available.`;
void init().catch(()=>say("Unable to load settings; controls not authoritative until saved."));
