import {MediaService} from "./media-service.js";
import {AppearanceService} from "./appearance-service.js";
import {api,type BrowserApi,type Sender,type Tab,type FrameIdentity} from "./api.js";
import {defaults,settings,record,keys,webUrl,mergeFrames,MAX_BATCH,publicHandoff,permissionOrigin,type Link} from "./model.js";
type Snapshot={token:string;tabId:number;url:string;items:Link[];truncated:boolean;frames:number;expires:number};
const TTL=120000;
export class CollectorService {
  private snapshot:Snapshot|null=null;private collecting=false;private dispatching=false;private attempted=new Set<string>();private attemptCount=0;
  constructor(private readonly b:BrowserApi,private readonly clock=()=>Date.now(),private readonly nonce=()=>crypto.randomUUID()){}
  private authorized(sender:Sender):boolean{return sender.id===this.b.runtime.id&&sender.tab===undefined&&sender.url===this.b.runtime.getURL("ui/popup.html");}
  private async current():Promise<Tab&{id:number;url:string}>{const tabs=await this.b.tabs.query({active:true,currentWindow:true});const t=tabs[0];if(tabs.length!==1||!t||typeof t.id!=="number"||t.incognito!==false||typeof t.url!=="string"||!webUrl(t.url))throw Error("Current regular web tab unavailable");return t as Tab&{id:number;url:string};}
  async handle(message:unknown,sender:Sender):Promise<unknown>{
    if(!this.authorized(sender)||!record(message)||message.version!==1)return {ok:false,error:"Unauthorized or invalid request"};
    try{
      if(message.type==="collect"&&keys(message,["version","type"]))return await this.collect();
      if(message.type==="download"&&keys(message,["version","type","token","urls"])&&typeof message.token==="string"&&Array.isArray(message.urls))return await this.download(message.token,message.urls);
      throw Error("Unsupported request");
    }catch(e){return {ok:false,error:e instanceof Error?e.message:"Operation refused"};}
  }
  private async config(){const v=await this.b.storage.local.get("settings");return v.settings===undefined?{...defaults}:settings(v.settings);}
  private async collect(){
    if(this.collecting||this.dispatching)throw Error("Operation already running");this.collecting=true;this.snapshot=null;
    try{
      const s=await this.config();if(!s.enabled)throw Error("Collector disabled");const t=await this.current();if(!this.b.tabs.executeScript)throw Error("Collection API unavailable");
      const inject=async(frameId:number)=>{
        const result=await this.b.tabs.executeScript!(t.id,{file:"/build/collect.js",frameId,matchAboutBlank:false,runAt:"document_idle"});
        if(result.length!==1)throw Error("Ambiguous injection result");return result[0];
      };
      const raw:unknown[]=[{frameId:0,result:await inject(0)}];
      const allowed=new Set<string>();let frameLimited=false;
      if(s.frames&&this.b.permissions&&this.b.webNavigation&&await this.b.permissions.contains({permissions:["webNavigation"]})){
        const before=await this.b.webNavigation.getAllFrames({tabId:t.id});
        if(!before||before.length>128){frameLimited=true;}
        else{
          const verified:{frame:FrameIdentity;result:unknown}[]=[];
          for(const f of before){
            if(f.tabId!==t.id||f.frameId<=0||!Number.isSafeInteger(f.frameId)||f.errorOccurred||!f.documentId)continue;
            const p=permissionOrigin(f.url);if(!p||!await this.b.permissions.contains({origins:[p]}))continue;
            try{const result=await inject(f.frameId);if(record(result)&&result.documentUrl===f.url&&result.top===false)verified.push({frame:f,result});else frameLimited=true;}catch{frameLimited=true;}
          }
          const afterFrames=await this.b.webNavigation.getAllFrames({tabId:t.id});
          for(const {frame,result} of verified){const p=permissionOrigin(frame.url)!;if(afterFrames?.some(f=>f.tabId===t.id&&f.frameId===frame.frameId&&f.documentId===frame.documentId&&f.url===frame.url&&!f.errorOccurred)&&await this.b.permissions.contains({origins:[p]})){allowed.add(p);raw.push({frameId:frame.frameId,result});}else frameLimited=true;}
        }
      }else if(s.frames)frameLimited=true;
      const after=await this.current();if(after.id!==t.id||after.url!==t.url)throw Error("Tab changed; collect again");
      const result=mergeFrames(raw,t.url,s,u=>allowed.has(permissionOrigin(u)||""));result.truncated ||=frameLimited;
      this.snapshot={...result,token:this.nonce(),tabId:t.id,url:t.url,expires:this.clock()+TTL};
      return {ok:true,...this.snapshot,capabilities:{download:!!this.b.permissions?.request&&s.downloads,bridge:"UNAVAILABLE",protocol:1}};
    }finally{this.collecting=false;}
  }
  private async download(token:string,urls:unknown[]){
    if(this.collecting||this.dispatching)throw Error("Operation already running");this.dispatching=true;
    try{
      const s=await this.config(), snap=this.snapshot;
      if(!s.enabled||!s.downloads||!this.b.downloads?.download||!this.b.permissions||!await this.b.permissions.contains({permissions:["downloads"]}))throw Error("Browser downloads unavailable or permission denied");
      if(!snap||token!==snap.token||this.clock()>=snap.expires)throw Error("Selection expired; collect again");
      if(urls.length<1||urls.length>MAX_BATCH||new Set(urls).size!==urls.length||urls.some(u=>typeof u!=="string"||!publicHandoff(u)||!snap.items.some(x=>x.url===u)))throw Error("Invalid or sensitive selection");
      const t=await this.current();if(t.id!==snap.tabId||t.url!==snap.url)throw Error("Tab changed; collect again");
      if(this.attemptCount+urls.length>1000)throw Error("Session dispatch limit reached");
      const results=[];for(const u of urls as string[]){
        const key=`${snap.tabId}\n${u}`;if(this.attempted.has(key)){results.push({url:u,state:"ALREADY_ATTEMPTED"});continue;}
        const current=await this.current();const selected=snap.items.find(x=>x.url===u)!;const frameGrant=selected.frame===0||!!await this.b.permissions.contains({origins:[permissionOrigin(selected.origin)!],permissions:["webNavigation"]});if(!frameGrant||current.id!==snap.tabId||current.url!==snap.url||this.clock()>=snap.expires||!(await this.config()).enabled||!(await this.config()).downloads||!await this.b.permissions.contains({permissions:["downloads"]})){results.push({url:u,state:"NOT_DISPATCHED"});break;}
        this.attempted.add(key);this.attemptCount++;
        try{const id=await this.b.downloads.download({url:u,saveAs:true,incognito:false});results.push({url:u,state:Number.isInteger(id)&&id>=0?"REQUESTED":"UNKNOWN",id});}catch{results.push({url:u,state:"UNKNOWN"});}
      }
      return {ok:true,results};
    }finally{this.dispatching=false;}
  }
}
// Listener is registered synchronously during event-page module loading.
if(typeof browser!=="undefined"){const b=api();const service=new CollectorService(b);const appearance=new AppearanceService(b);const media=new MediaService(b);appearance.register();b.runtime.onMessage.addListener((m,s)=>record(m)&&m.type==="appearance"?appearance.handle(m,s):record(m)&&m.type==="media"?media.handle(m,s):service.handle(m,s));}
