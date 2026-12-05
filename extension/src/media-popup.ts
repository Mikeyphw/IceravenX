import {api} from "./api.js";
import {record} from "./model.js";
import {RATES,directMedia,mediaHandoff} from "./media.js";
const b=api(),$=(id:string)=>document.getElementById(id)!;
const list=$("media-list") as HTMLSelectElement,status=$("media-status"),rate=$("media-rate") as HTMLSelectElement,seek=$("media-position") as HTMLInputElement,output=$("media-output") as HTMLTextAreaElement;
let token="",items:Record<string,unknown>[]=[];let busy=false;
const controlsIds=["inspect","play","pause","audio","restoreAudio","rateApply","saveRate","applyRate","seek","savePosition","resumePosition","copy","share","handoff"];
const sourceActions=new Set(["savePosition","resumePosition","copy","share","handoff"]);
const say=(s:string)=>{status.textContent=s;};
const selected=()=>items.find(x=>x.id===list.value);
function clearOutput(){output.value="";output.hidden=true;}
function controls(){
    const item=selected(),valid=!!item&&!!token;
    ($("media-scan") as HTMLButtonElement).disabled=busy;
    list.disabled=busy||!items.length;rate.disabled=busy||!valid;seek.disabled=busy||!valid||typeof item?.duration!=="number"||!Number.isFinite(item.duration);
    for(const id of controlsIds){const disabled=busy||!valid||(sourceActions.has(id)&&item?.sourceEligible!==true)||(id==="audio"&&item?.audioOnlySupported!==true)||(id==="restoreAudio"&&item?.audioOnly!==true)||(id==="seek"&&seek.disabled)||(id==="share"&&typeof navigator.share!=="function");($("media-"+id) as HTMLButtonElement).disabled=disabled;}
}
for(const n of RATES){const o=document.createElement("option");o.value=String(n);o.textContent=`${n}×`;rate.append(o);}rate.value="1";
const show=(item:Record<string,unknown>)=>{const num=(v:unknown)=>typeof v==="number"&&Number.isFinite(v)?v.toFixed(1):"unknown";say(`${item.kind} · ${item.paused?"Paused":"Playing"} · ${num(item.rate)}× · ${num(item.position)} / ${num(item.duration)} s · ${num(item.width)} × ${num(item.height)} · ${item.format??"Format unknown"} · ${item.sourceEligible===true?"Direct candidate; review protection before sharing":item.sourceReason??"Source unavailable"}`);seek.value=typeof item.position==="number"?String(Math.floor(item.position)):"";if(typeof item.rate==="number"&&RATES.some(n=>n===item.rate))rate.value=String(item.rate);};
function update(item:Record<string,unknown>){if(item.id!==list.value)throw new MediaRequestError("Player identity changed; discover again");items=items.map(x=>x.id===item.id?item:x);show(item);}
function invalidate(){token="";items=[];list.replaceChildren();seek.value="";clearOutput();controls();}
list.onchange=()=>{if(busy)return;clearOutput();const i=selected();if(i)show(i);controls();};
class MediaRequestError extends Error{}
const call=async(action:string,value?:number)=>{const chosen=list.value,reviewed=token;if(action!=="scan"&&(!chosen||!reviewed))throw Error("Discover and select a player first");const msg=action==="scan"?{version:1,type:"media",action}:{version:1,type:"media",action,token,id:chosen,...(value===undefined?{}:{value})};let r:unknown;try{r=await b.runtime.sendMessage(msg);}catch{throw new MediaRequestError("Media response unavailable");}if(action!=="scan"&&(chosen!==list.value||reviewed!==token))throw new MediaRequestError("Selection changed; refresh player");if(!record(r)||r.ok!==true)throw new MediaRequestError(record(r)&&typeof r.reason==="string"?r.reason:"Media refused");return r;};
const action=(id:string,fn:()=>Promise<void>)=>{$(id).onclick=()=>void(async()=>{if(busy)return;busy=true;clearOutput();controls();try{await fn();}catch(e){if(e instanceof MediaRequestError){invalidate();say(e.message+". Discover players again before further actions.");}else say(e instanceof Error?e.message:"Media refused");}finally{busy=false;controls();}})();};
action("media-scan",async()=>{const previous=list.value,previousToken=token;invalidate();const r=await call("scan");if(typeof r.token!=="string"||!r.token||r.token.length>64||!Array.isArray(r.items)||r.items.length>64)throw new MediaRequestError("Invalid media response");const seen=new Set<string>();items=r.items.map(i=>{if(!record(i)||typeof i.id!=="string"||!/^\d{1,6}$/.test(i.id)||seen.has(i.id)||(i.kind!=="video"&&i.kind!=="audio"))throw new MediaRequestError("Invalid media player");seen.add(i.id);return i;});token=r.token;for(const i of items){const o=document.createElement("option");o.value=String(i.id);o.textContent=`${i.kind}: ${i.label||i.id}`;list.append(o);}if(token===previousToken&&items.some(i=>i.id===previous))list.value=previous;const i=selected();if(i)show(i);else say("No accessible media in the top document.");if(r.limited)say(status.textContent+" · Frames or additional players not inspected.");});
for(const a of ["inspect","play","pause","applyRate","resumePosition","savePosition","audio","restoreAudio"])action(`media-${a}`,async()=>{const r=await call(a);if(record(r.item))update(r.item);else say(String(r.reason??"Requested"));});
action("media-rateApply",async()=>{const r=await call("rate",Number(rate.value));if(record(r.item))update(r.item);});
action("media-saveRate",async()=>{await call("saveRate",Number(rate.value));say("Rate saved for this exact site; apply it manually on a player.");});
action("media-seek",async()=>{if(!seek.value.trim())throw Error("Enter seconds");const r=await call("seek",Number(seek.value));if(record(r.item))update(r.item);});
for(const a of ["copy","handoff"])action(`media-${a}`,async()=>{const r=await call("source");if(!directMedia(r.url))throw Error("No reviewed direct media URL");output.value=a==="handoff"?mediaHandoff(r.url):r.url;output.hidden=false;output.focus();output.select();try{await navigator.clipboard.writeText(output.value);say(a==="handoff"?"Copied. Open companion → Media → Review W03 handoff. No automatic bridge.":"Copied direct candidate; share only if you recognize it as public and unprotected.");}catch{say("Clipboard unavailable; copy the visible reviewed text manually.");}});
action("media-share",async()=>{const r=await call("source");if(!directMedia(r.url))throw Error("No reviewed direct media URL");if(typeof navigator.share!=="function")throw Error("Native sharing unavailable; use Copy URL.");try{await navigator.share({url:r.url});say("Browser share returned; delivery not confirmed.");}catch{say("Sharing cancelled or unavailable. Use Copy URL if needed.");}});
window.addEventListener("pagehide",clearOutput);controls();
