import type {BrowserApi,Sender,Tab} from "./api.js";
import {keys,record,webUrl} from "./model.js";
import {MEDIA_KEY,directMedia,mediaOrigin,mediaSettings,rateValid} from "./media.js";
import {mediaPage,type MediaCommand} from "./media-page.js";
export class MediaService {
 private pending=false;
 constructor(private readonly b:BrowserApi){}
 private valid(t:Tab):t is Tab&{id:number;url:string}{return typeof t.id==="number"&&Number.isSafeInteger(t.id)&&t.id>=0&&t.active===true&&t.incognito===false&&typeof t.url==="string"&&!!webUrl(t.url);}
 private async current(){const tabs=await this.b.tabs.query({active:true,currentWindow:true});const t=tabs[0];if(tabs.length!==1||!t||!this.valid(t))throw Error("Regular active web tab required");return t;}
 async handle(m:unknown,sender:Sender):Promise<unknown>{
  if(sender.id!==this.b.runtime.id||sender.tab!==undefined||sender.url!==this.b.runtime.getURL("ui/popup.html")||!record(m)||m.version!==1||m.type!=="media"||typeof m.action!=="string")return {ok:false,reason:"UNAUTHORIZED"};
  if(this.pending)return {ok:false,reason:"MEDIA_BUSY"};this.pending=true;
  try{
   const cfg=mediaSettings((await this.b.storage.local.get(MEDIA_KEY))[MEDIA_KEY]);if(!cfg.enabled)throw Error("Media tools disabled in Options");
   const tab=await this.current(),origin=mediaOrigin(tab.url)!;
   let action=m.action;let value:number|undefined;
   if(action==="scan"){if(!keys(m,["version","type","action"]))throw Error("Invalid scan");}
   else{
    if(typeof m.token!=="string"||m.token.length>64||typeof m.id!=="string"||!/^\d{1,6}$/.test(m.id))throw Error("Selection required");
    if(["rate","seek","saveRate"].includes(action)){if(!keys(m,["version","type","action","token","id","value"])||typeof m.value!=="number"||!Number.isFinite(m.value))throw Error("Invalid value");value=m.value;}
    else if(!keys(m,["version","type","action","token","id"]))throw Error("Invalid selection");
   }
   if(action==="applyRate"){action="rate";value=cfg.sites.find(x=>x.origin===origin)?.rate??cfg.defaultRate;}
   if((action==="rate"||action==="saveRate")&&!rateValid(value))throw Error("Invalid rate");
   if(!["scan","inspect","play","pause","rate","seek","source","audio","restoreAudio","saveRate","savePosition","resumePosition"].includes(action))throw Error("Unsupported action");
   const unchanged=async()=>{const latest=mediaSettings((await this.b.storage.local.get(MEDIA_KEY))[MEDIA_KEY]);if(JSON.stringify(latest)!==JSON.stringify(initial))throw Error("Media preferences changed; retry after review");};
   const initial=JSON.parse(JSON.stringify(cfg)) as typeof cfg;
   const execute=async(a:MediaCommand["action"],v?:number)=>{
    await unchanged();
    const before=await this.current();if(before.id!==tab.id||before.url!==tab.url)throw Error("Tab changed");
    if(!this.b.tabs.executeScript)throw Error("Media injection unavailable");
    const cmd:MediaCommand={expectedUrl:tab.url,action:a,token:typeof m.token==="string"?m.token:undefined,id:typeof m.id==="string"?m.id:undefined,value:v};
    const result=await this.b.tabs.executeScript(tab.id,{code:`(${mediaPage.toString()})(${JSON.stringify(cmd)})`,frameId:0,matchAboutBlank:false,runAt:"document_idle"});
    await unchanged();const after=await this.current();if(after.id!==tab.id||after.url!==tab.url)throw Error("Tab changed during operation");
    if(result.length!==1||!record(result[0])||result[0].documentUrl!==tab.url||result[0].ok!==true)throw Error(record(result[0])&&typeof result[0].reason==="string"?result[0].reason:"Document refused media operation");return result[0];
   };
   if(action==="saveRate"){await execute("inspect");cfg.sites=cfg.sites.filter(x=>x.origin!==origin);cfg.sites.push({origin,rate:value!});cfg.sites=cfg.sites.slice(-64);await unchanged();await this.b.storage.local.set({[MEDIA_KEY]:cfg});return {ok:true,reason:"RATE_SAVED"};}
   if(action==="savePosition"||action==="resumePosition"){
    const r=await execute("source");if(!directMedia(r.url)||!record(r.item)||typeof r.item.position!=="number"||!Number.isFinite(r.item.position)||r.item.position<0||r.item.position>604800)throw Error("Position unavailable for protected or opaque media");
    const saved=cfg.positions.find(x=>x.origin===origin&&x.url===r.url);
    if(action==="resumePosition"){if(!saved)throw Error("No reviewed position saved");return await execute("seek",saved.seconds);}
    cfg.positions=cfg.positions.filter(x=>x.origin!==origin||x.url!==r.url);cfg.positions.push({origin,url:r.url,seconds:r.item.position});cfg.positions=cfg.positions.slice(-64);await unchanged();await this.b.storage.local.set({[MEDIA_KEY]:cfg});return {ok:true,reason:"POSITION_SAVED"};
   }
   const r=await execute(action as MediaCommand["action"],value);if(action==="source"&&!directMedia(r.url))throw Error("Source refused");return r;
  }catch(e){return {ok:false,reason:e instanceof Error?e.message:"Media refused"};}finally{this.pending=false;}
 }
}
