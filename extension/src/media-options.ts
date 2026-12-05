import {MEDIA_KEY,mediaSettings,type MediaSettings} from "./media.js";
import {reviewAction} from "./ui-review.js";
import {observeSettings,readStored,saveReviewed,settingsOperation} from "./settings-session.js";
const enabled=document.getElementById("media-enabled") as HTMLInputElement,status=document.getElementById("media-options-status")!,summary=document.getElementById("media-saved-summary")!;
const save=document.getElementById("media-save") as HTMLButtonElement,reset=document.getElementById("media-reset") as HTMLButtonElement;
let expected:unknown,loaded=false,busy=false;
function controls(){enabled.disabled=save.disabled=reset.disabled=!loaded||busy;}
function render(s:MediaSettings){enabled.checked=s.enabled;summary.textContent=`${s.sites.length} saved site speed(s) · ${s.positions.length} saved position(s). Positions are exact direct media URLs; they are not shown here.`;}
async function init(){loaded=false;controls();try{expected=await readStored(MEDIA_KEY);render(mediaSettings(expected));loaded=true;status.textContent="Stored media preferences loaded.";}catch{status.textContent="Settings unavailable; reload or use reviewed recovery.";}finally{controls();}}
async function write(clear:boolean){if(!loaded||busy)return;const enabledDraft=enabled.checked;busy=true;controls();try{await settingsOperation(async()=>{const next=mediaSettings(expected);if(clear){next.sites=[];next.positions=[];next.defaultRate=1;}else next.enabled=enabled.checked;await saveReviewed(MEDIA_KEY,expected,next);expected=next;render(next);if(clear)enabled.checked=enabledDraft;status.textContent=clear?"Saved media preferences cleared and read back."+(enabledDraft!==next.enabled?" Unsaved enable draft retained.":""):"Media setting saved and read back.";});}catch(e){status.textContent=e instanceof Error?e.message:"Save refused.";}finally{busy=false;controls();}}
save.onclick=()=>void write(false);reset.onclick=()=>void(async()=>{if(await reviewAction("Clear saved media preferences?","Remove all saved site speeds and exact media positions. The enable setting is retained.","Clear preferences"))await write(true);})();
enabled.onchange=()=>{status.textContent="Unsaved media draft.";};observeSettings(MEDIA_KEY,()=>{if(!busy)status.textContent="Stored media preferences changed. Reload before saving.";});window.addEventListener("icx-settings-reset",()=>void init());void init();
