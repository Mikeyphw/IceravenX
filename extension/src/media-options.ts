import {api} from "./api.js";
import {MEDIA_KEY,mediaSettings} from "./media.js";
const b=api(),enabled=document.getElementById("media-enabled") as HTMLInputElement,status=document.getElementById("media-options-status")!;
async function get(){return mediaSettings((await b.storage.local.get(MEDIA_KEY))[MEDIA_KEY]);}
void get().then(v=>{enabled.checked=v.enabled;}).catch(()=>{enabled.disabled=true;status.textContent="Settings unavailable";});
document.getElementById("media-save")!.onclick=()=>void (async()=>{try{const s=await get();s.enabled=enabled.checked;await b.storage.local.set({[MEDIA_KEY]:s});status.textContent="Saved.";}catch{status.textContent="Save refused.";}})();
document.getElementById("media-reset")!.onclick=()=>void (async()=>{try{const s=await get();s.sites=[];s.positions=[];s.defaultRate=1;await b.storage.local.set({[MEDIA_KEY]:s});status.textContent="Saved media preferences cleared.";}catch{status.textContent="Reset refused.";}})();
