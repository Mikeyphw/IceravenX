/** Executed only in the extension's isolated top-frame world. No page-global JS, network or hidden credentials. */
export type MediaCommand={expectedUrl:string;action:"scan"|"inspect"|"play"|"pause"|"rate"|"seek"|"source"|"audio"|"restoreAudio";token?:string;id?:string;value?:number};
export function mediaPage(cmd:MediaCommand):unknown {
 type Track={selected:boolean};
 type Tracks={length:number;[n:number]:Track};
 type Video=HTMLVideoElement&{videoTracks?:Tracks};
 type Entry={id:string;node:HTMLMediaElement;source:string;encrypted:boolean;release:()=>void;lease?:{tracks:Tracks;changed:Track[]}};
 type State={token:string;doc:Document;url:string;entries:Entry[];seq:number;dispose:()=>void};
 const scope=globalThis as typeof globalThis&{__icxMediaV1?:State};
 const fail=(reason:string)=>({ok:false,reason,documentUrl:location.href});
 if(window.top!==window||location.href!==cmd.expectedUrl||!/^https?:\/\//.test(location.href)||document.visibilityState!=="visible")return fail("DOCUMENT_UNAVAILABLE");
 const clean=(v:unknown)=>typeof v==="string"?v.replace(/[\u0000-\u001f\u007f\u202a-\u202e\u2066-\u2069]/g,"").slice(0,160):"";
 const finite=(v:number)=>Number.isFinite(v)&&v>=0?v:null;
 const release=(e:Entry)=>{const l=e.lease;e.lease=undefined;if(l){for(const t of l.changed){if(Array.from({length:Math.min(l.tracks.length,32)},(_,i)=>l.tracks[i]).includes(t)&&t.selected===false)try{t.selected=true;}catch{/* native ownership retained */}}}};
 const remove=(e:Entry)=>{release(e);e.release();};
 let state=scope.__icxMediaV1;
 if(state&&(state.doc!==document||state.url!==location.href)){state.dispose();state=undefined;}
 if(!state){
  if(cmd.action!=="scan")return fail("STALE_DOCUMENT");
  const invalid=()=>{if(location.href!==next.url||document.visibilityState!=="visible")next.dispose();else {for(const e of next.entries)if(!e.node.isConnected||e.node.currentSrc!==e.source)remove(e);next.entries=next.entries.filter(e=>e.node.isConnected&&e.node.currentSrc===e.source);}};
  const changed=(changes:Record<string,unknown>,area:string)=>{if(area!=="local")return;const c=changes["media-settings-v1"] as {newValue?:{enabled?:unknown}}|undefined;if("appearance-revocation-v1" in changes||(c&&c.newValue?.enabled!==true))next.dispose();};
  const interval=window.setInterval(invalid,1000);
  const next:State={token:crypto.randomUUID(),doc:document,url:location.href,entries:[],seq:0,dispose:()=>{for(const e of next.entries)remove(e);next.entries=[];window.clearInterval(interval);window.removeEventListener("pagehide",next.dispose);document.removeEventListener("visibilitychange",invalid);if(typeof browser!=="undefined")browser.storage.onChanged?.removeListener(changed);if(scope.__icxMediaV1===next)delete scope.__icxMediaV1;}};
  document.addEventListener("visibilitychange",invalid);if(typeof browser!=="undefined")browser.storage.onChanged?.addListener(changed);
  window.addEventListener("pagehide",next.dispose,{once:true});scope.__icxMediaV1=next;state=next;
 }
 const s=state;
 const eligible=(e:Entry):string|null=>{
  const n=e.node;if(e.encrypted||!("mediaKeys" in n)||n.mediaKeys!==null||n.srcObject!==null||n.readyState<2||n.error!==null||n.currentSrc!==e.source)return null;
  const u=e.source;if(!u||u.length>4096||/[\u0000-\u0020\u007f\\]/.test(u))return null;
  try{const p=new URL(u),h=p.hostname.toLowerCase();return p.href===u&&p.port!=="0"&&!/%(?:0[0-9a-f]|1[0-9a-f]|7f)/i.test(u)&&!h.endsWith(".")&&h.includes(".")&&!/^[0-9.]+$/.test(h)&&!/(?:\.local|\.localhost|\.internal|\.onion)$/.test(h)&&p.protocol==="https:"&&!p.username&&!p.password&&!p.search&&!p.hash&&!u.includes("?")&&!u.includes("#")&&!/%(?:2e|2f|5c|25)/i.test(p.pathname)&&/\.(?:mp4|m4v|webm|ogv|mp3|m4a|aac|ogg|oga|opus|wav|flac)$/i.test(p.pathname)?p.href:null;}catch{return null;}
 };
 const info=(e:Entry)=>{const n=e.node,v=n as Video;const src=eligible(e);return {id:e.id,kind:n.localName==="video"?"video":"audio",label:clean(n.getAttribute("aria-label")||n.getAttribute("title")||n.localName),paused:n.paused,rate:finite(n.playbackRate),position:finite(n.currentTime),duration:finite(n.duration),width:finite(v.videoWidth??0),height:finite(v.videoHeight??0),format:src?new URL(src).pathname.split(".").at(-1)?.toUpperCase():null,sourceEligible:src!==null,sourceReason:src?"DIRECT_CANDIDATE":e.encrypted||n.mediaKeys?"PROTECTED":n.currentSrc.startsWith("blob:")||n.srcObject?"OPAQUE_OR_STREAM":"UNVERIFIED_SOURCE",audioOnly:n.localName==="audio"||!!e.lease,audioOnlySupported:n.localName==="audio"||!!v.videoTracks&&v.videoTracks.length>0&&v.videoTracks.length<=32&&Array.from({length:v.videoTracks.length},(_,i)=>v.videoTracks![i]?.selected).every(x=>typeof x==="boolean")};};
 if(cmd.action==="scan"){
  // Preserve selected identities across rescans; replaced elements/sources always receive fresh IDs.
  const nodes:HTMLMediaElement[]=[];const roots:(Document|ShadowRoot)[]=[document];let inspected=0;let truncated=false;
  for(let r=0;r<roots.length&&r<64;r++){const root=roots[r]!;const walker=document.createTreeWalker(root,NodeFilter.SHOW_ELEMENT);let n:Node|null;
   while((n=walker.nextNode())){if(++inspected>20000||nodes.length>=64){truncated=true;break;}const el=n as Element;if(el instanceof HTMLMediaElement)nodes.push(el);if(el.shadowRoot){if(roots.length<64)roots.push(el.shadowRoot);else truncated=true;}}
   if(inspected>20000||nodes.length>=64)break;
  }
  for(const e of s.entries)if(!nodes.includes(e.node)||!e.node.isConnected||e.node.currentSrc!==e.source)remove(e);
  s.entries=s.entries.filter(e=>nodes.includes(e.node)&&e.node.isConnected&&e.node.currentSrc===e.source);
  for(const n of nodes){if(!n.isConnected||s.entries.some(e=>e.node===n))continue;
   if(s.seq>=100000){s.dispose();return fail("SESSION_BOUND");}
   const e:Entry={id:String(++s.seq),node:n,source:n.currentSrc,encrypted:false,release:()=>{n.removeEventListener("encrypted",encrypted);n.removeEventListener("emptied",emptied);}};
   const encrypted=()=>{e.encrypted=true;release(e);};const emptied=()=>{e.encrypted=true;release(e);};n.addEventListener("encrypted",encrypted);n.addEventListener("emptied",emptied);s.entries.push(e);
  }
  return {ok:true,documentUrl:s.url,token:s.token,items:s.entries.map(info),limited:document.querySelectorAll("iframe,frame").length>0||truncated||nodes.length===64};
 }
 if(cmd.token!==s.token)return fail("STALE_DOCUMENT");
 const e=s.entries.find(x=>x.id===cmd.id);if(!e||!e.node.isConnected||e.node.currentSrc!==e.source)return fail("STALE_MEDIA");
 const n=e.node;
 try{
  switch(cmd.action){
   case "inspect":break;
   case "play":return n.play().then(()=>scope.__icxMediaV1===s&&location.href===s.url&&document.visibilityState==="visible"&&n.isConnected&&n.currentSrc===e.source?({ok:true,documentUrl:s.url,token:s.token,item:info(e)}):fail("STALE_MEDIA"),()=>fail("PLAY_REFUSED"));
   case "pause":n.pause();break;
   case "rate":if(typeof cmd.value!=="number"||![0.5,0.75,1,1.25,1.5,1.75,2,2.5,3].includes(cmd.value))return fail("RATE_REFUSED");n.playbackRate=cmd.value;break;
   case "seek":{const v=cmd.value;if(typeof v!=="number"||!Number.isFinite(v)||v<0||!Number.isFinite(n.duration)||v>n.duration)return fail("SEEK_REFUSED");let found=false;for(let i=0;i<Math.min(n.seekable.length,256);i++)if(v>=n.seekable.start(i)&&v<=n.seekable.end(i))found=true;if(!found)return fail("NOT_SEEKABLE");n.currentTime=v;break;}
   case "source":{const url=eligible(e);if(!url)return fail("SOURCE_REFUSED");return {ok:true,documentUrl:s.url,token:s.token,item:info(e),url};}
   case "audio":{if(n.localName==="audio")break;const tracks=(n as Video).videoTracks;if(typeof browser==="undefined"||!browser.storage.onChanged||e.encrypted||n.mediaKeys!==null||n.srcObject!==null||!tracks||tracks.length<1||tracks.length>32)return fail("AUDIO_ONLY_UNSUPPORTED");if(!e.lease){const roster=Array.from({length:tracks.length},(_,i)=>tracks[i]);if(roster.some(x=>typeof x?.selected!=="boolean"))return fail("AUDIO_ONLY_UNSUPPORTED");e.lease={tracks,changed:[]};try{for(const t of roster){if(t!.selected){e.lease.changed.push(t!);t!.selected=false;}}if(roster.some(t=>t!.selected))throw Error();}catch{release(e);return fail("AUDIO_ONLY_REFUSED");}}break;}
   case "restoreAudio":release(e);break;
   default:return fail("UNKNOWN_ACTION");
  }
  return {ok:true,documentUrl:s.url,token:s.token,item:info(e)};
 }catch{return fail("MEDIA_OPERATION_REFUSED");}
}
