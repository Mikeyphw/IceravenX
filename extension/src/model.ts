export const MAX_LINKS=1000, MAX_URL=4096, MAX_BATCH=32, MAX_HANDOFF=32000;
export type Kind="link"|"image"|"audio"|"video";
export type Link={url:string;label:string;kind:Kind;origin:string;frame:number};
export type FrameResult={version:1;documentUrl:string;top:boolean;items:unknown[];truncated:boolean};
export type Settings={version:1;enabled:boolean;images:boolean;media:boolean;frames:boolean;downloads:boolean};
export const defaults:Settings={version:1,enabled:true,images:true,media:true,frames:false,downloads:false};
export function record(v:unknown):v is Record<string,unknown>{return typeof v==="object"&&v!==null&&!Array.isArray(v)}
export function keys(v:Record<string,unknown>,names:string[]):boolean{return Object.keys(v).length===names.length&&names.every(k=>Object.hasOwn(v,k))}
export function settings(v:unknown):Settings {
  if(!record(v))return {...defaults};
  if(v.version!==1&&v.version!==0)return {...defaults,enabled:false};
  const out={...defaults};for(const k of ["enabled","images","media","frames","downloads"] as const){if(typeof v[k]==="boolean")out[k]=v[k] as boolean;else if(k in v)return {...defaults,enabled:false};}return out;
}
export function webUrl(input:unknown,base?:string):URL|null {
  if(typeof input!=="string"||!input||input.length>MAX_URL||/[\u0000-\u001f\u007f\\]/u.test(input)||input!==input.trim())return null;
  try {const u=new URL(input,base);return ["https:","http:"].includes(u.protocol)&&!u.username&&!u.password&&u.hostname&&u.href.length<=MAX_URL?u:null;}catch{return null;}
}
export function permissionOrigin(url:string):string|null {const u=webUrl(url);return u?`${u.protocol}//${u.hostname}/*`:null;}
export function publicHandoff(url:string):boolean {const u=webUrl(url);return !!u&&u.protocol==="https:"&&!u.href.includes("?")&&!u.href.includes("#")&&!/%(?:2e|2f|5c|25)/i.test(u.pathname);}
export function mergeFrames(raw:unknown[],expected:string,s:Settings,allowed:(u:string)=>boolean):{items:Link[];truncated:boolean;frames:number} {
  const base=webUrl(expected);if(!base||raw.length>128)throw Error("Invalid tab/frame roster");
  const items=new Map<string,Link>();const seenFrames=new Set<number>();let frames=0,top=false,truncated=false;
  for(const wrapped of raw){
    if(!record(wrapped)||!Number.isSafeInteger(wrapped.frameId)||typeof wrapped.frameId!=="number"||wrapped.frameId<0)continue;
    const i=wrapped.frameId,f=wrapped.result;
    if(seenFrames.has(i))throw Error("Duplicate frame identity");seenFrames.add(i);
    if(!record(f)||!keys(f,["version","documentUrl","top","items","truncated"])||f.version!==1||typeof f.documentUrl!=="string"||typeof f.top!=="boolean"||typeof f.truncated!=="boolean"||!Array.isArray(f.items)||f.items.length>MAX_LINKS)continue;
    const doc=webUrl(f.documentUrl);if(!doc)continue;
    if(f.top){if(i!==0||top||doc.href!==base.href)throw Error("Tab navigated; collect again");top=true;}
    else if(i===0||!s.frames||!allowed(doc.href))continue;
    frames++;truncated ||=f.truncated;
    for(const row of f.items){
      if(!record(row)||!keys(row,["url","label","kind"])||typeof row.label!=="string"||typeof row.kind!=="string")continue;
      const u=webUrl(row.url,doc.href);const kind=row.kind as Kind;
      if(!u||!["link","image","audio","video"].includes(kind)||kind==="image"&&!s.images||["audio","video"].includes(kind)&&!s.media)continue;
      const label=row.label.replace(/[\u0000-\u001f\u007f]/g," ").trim().slice(0,200);
      const key=u.href;if(items.has(key))continue;
      if(items.size>=MAX_LINKS){truncated=true;break;}
      items.set(key,{url:key,label,kind,origin:doc.origin,frame:i});
    }
  }
  if(!top)throw Error("Current document unavailable");
  return {items:[...items.values()],truncated,frames};
}
export type Filter={query:string;domain:string;kind:Kind|"all";sort:"document"|"url"|"label"};
export function filterLinks(items:Link[],f:Filter):Link[]{const q=f.query.toLowerCase(),d=f.domain.trim().toLowerCase();const result=items.filter(x=>{const host=new URL(x.url).hostname;return (f.kind==="all"||x.kind===f.kind)&&(!d||host===d||host.endsWith("."+d))&&(!q||`${x.url} ${x.label}`.toLowerCase().includes(q));});if(f.sort!=="document")result.sort((a,b)=>a[f.sort as "url"|"label"].localeCompare(b[f.sort as "url"|"label"]));return result;}
export function selection(items:Link[],selected:Set<string>):Link[]{return items.filter(x=>selected.has(x.url));}
export function handoff(rows:Link[],type:"batch"|"route"):string {
  if(rows.length<1||rows.length>(type==="route"?1:MAX_BATCH)||rows.some(x=>!publicHandoff(x.url))||new Set(rows.map(x=>x.url)).size!==rows.length)throw Error("Select eligible public HTTPS URLs only");
  const result=`ICX-W01/1 ${type}\n${rows.map(x=>x.url).join("\n")}`;if(result.length>MAX_HANDOFF)throw Error("Handoff too large");return result;
}
