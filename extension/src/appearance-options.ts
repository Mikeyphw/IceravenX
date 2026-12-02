import {api} from "./api.js";
import {APPEARANCE_KEY,cssFor,defaultAppearance,defaultStyle,exactOrigin,validateAppearance,validateStyle,type Appearance,type Style} from "./appearance.js";
const b=api();
const el=<T extends HTMLElement>(id:string)=>document.getElementById(id) as T;
const control=(id:string)=>el<HTMLInputElement>(`ap-${id}`);
const styleFields=["scheme","font","foreground","background","css","left","right","up","down"] as const;
let draft:Appearance|null=null;let editing:string|null=null;
const status=(s:string)=>{el("ap-status").textContent=s;};
function readStyle():Style {
    const next={...defaultStyle,scale:Number(control("scale").value),gestures:control("gestures").checked};
    for(const name of styleFields)(next as Record<string,unknown>)[name]=control(name).value;
    return validateStyle(next);
}
function showStyle(s:Style){for(const name of styleFields)control(name).value=s[name];control("scale").value=String(s.scale);control("gestures").checked=s.gestures;}
function render(){if(!draft)return;control("enabled").checked=draft.enabled;control("automatic").checked=draft.automatic;const list=el<HTMLSelectElement>("ap-sites");list.replaceChildren();const opt=document.createElement("option");opt.value="";opt.textContent="Global defaults";list.append(opt);for(const site of draft.sites){const o=document.createElement("option");o.value=site.origin;o.textContent=site.origin+(site.enabled?"":" (exception)");list.append(o);}if(editing&&!draft.sites.some(s=>s.origin===editing))editing=null;list.value=editing??"";const site=draft.sites.find(s=>s.origin===editing);control("site-enabled").disabled=!site;control("site-enabled").checked=site?.enabled??true;el<HTMLButtonElement>("ap-remove-site").disabled=!site;showStyle(site?.style??draft.global);}
function capture(){if(!draft)throw Error("Configuration unavailable; reset or import reviewed data");const style=readStyle();const c={...draft,enabled:control("enabled").checked,automatic:control("automatic").checked};if(editing)c.sites=draft.sites.map(s=>s.origin===editing?{...s,enabled:control("site-enabled").checked,style}:s);else c.global=style;draft=validateAppearance(c);}
function run(fn:()=>unknown|Promise<unknown>){void Promise.resolve().then(fn).catch(e=>status(e instanceof Error?e.message:"Appearance operation refused"));}
el<HTMLSelectElement>("ap-sites").onchange=()=>run(()=>{const next=el<HTMLSelectElement>("ap-sites").value;try{capture();editing=next||null;render();}catch(e){el<HTMLSelectElement>("ap-sites").value=editing??"";throw e;}});
el<HTMLButtonElement>("ap-add-site").onclick=()=>run(()=>{capture();const origin=exactOrigin(control("origin").value.trim());if(!origin)throw Error("Enter an HTTP(S) origin, optionally including a port, without path or query");if(draft!.sites.some(s=>s.origin===origin)){editing=origin;render();return;}draft=validateAppearance({...draft!,sites:[...draft!.sites,{origin,enabled:true,style:{...draft!.global}}]});editing=origin;render();status("Site added to draft. Save before applying.");});
el<HTMLButtonElement>("ap-remove-site").onclick=()=>run(()=>{if(!draft||!editing)return;draft={...draft,sites:draft.sites.filter(s=>s.origin!==editing)};editing=null;render();status("Site removed from draft. Save to commit.");});
el<HTMLButtonElement>("ap-preview").onclick=()=>run(()=>{const css=cssFor(readStyle());const frame=el<HTMLIFrameElement>("ap-preview-frame");const doc=frame.contentDocument;if(!doc?.head)throw Error("Preview frame not ready");doc.getElementById("preview-style")?.remove();const style=doc.createElement("style");style.id="preview-style";style.textContent=css;doc.head.append(style);if(css&&!style.sheet){style.remove();throw Error("Preview stylesheet was blocked");}status("Preview updated; browser tabs unchanged.");});
el<HTMLButtonElement>("ap-save").onclick=()=>run(async()=>{capture();await b.storage.local.set({[APPEARANCE_KEY]:draft});status("Saved. Existing appearance controllers are removed; use Apply on the page or reload an explicitly granted site.");});
el<HTMLButtonElement>("ap-export").onclick=()=>run(()=>{capture();control("transfer").value=JSON.stringify(draft,null,2);status("Draft exported as text. No browser permissions are included.");});
el<HTMLButtonElement>("ap-import").onclick=()=>run(()=>{const raw=control("transfer").value;if(raw.length>850000)throw Error("Import too large");const next=validateAppearance(JSON.parse(raw));draft=next;editing=null;render();status("Validated draft imported. Review and save explicitly. No site permission granted.");});
el<HTMLButtonElement>("ap-reset").onclick=()=>run(async()=>{draft=defaultAppearance();editing=null;await b.storage.local.set({[APPEARANCE_KEY]:draft});render();status("Appearance reset and active controllers invalidated.");});
run(async()=>{draft=validateAppearance((await b.storage.local.get(APPEARANCE_KEY))[APPEARANCE_KEY]);render();});
