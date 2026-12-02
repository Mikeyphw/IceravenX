import type {BrowserApi,Sender,Tab} from "./api.js";
import {APPEARANCE_KEY,REVOCATION_KEY,cssFor,defaultStyle,effectiveStyle,validateAppearance} from "./appearance.js";
import {appearancePage,type PageCommand} from "./appearance-page.js";
import {keys,record,permissionOrigin,webUrl} from "./model.js";
export class AppearanceService {
    private pending=new Set<number>();
    constructor(private readonly b:BrowserApi){}
    private valid(tab:Tab):tab is Tab&{id:number;url:string}{return Number.isSafeInteger(tab.id)&&typeof tab.id==="number"&&tab.id>=0&&tab.incognito===false&&typeof tab.url==="string"&&!!webUrl(tab.url);}
    private async inject(tab:Tab&{id:number;url:string},mode:PageCommand["mode"],automatic:boolean){
        if(this.pending.has(tab.id)||this.pending.size>=32)throw Error("Appearance operation already running");this.pending.add(tab.id);
        try {
            const cfg=validateAppearance((await this.b.storage.local.get(APPEARANCE_KEY))[APPEARANCE_KEY]);
            if(automatic&&(!cfg.enabled||!cfg.automatic))return {ok:false,reason:"AUTO_DISABLED"};
            const permission=permissionOrigin(tab.url)!;
            if(automatic&&(!this.b.permissions?.onRemoved||!this.b.storage.onChanged||!await this.b.permissions.contains({origins:[permission]})))return {ok:false,reason:"SITE_PERMISSION_REQUIRED"};
            const s=effectiveStyle(cfg,tab.url);if(mode==="apply"&&!s)mode="remove";
            const current=await this.b.tabs.get(tab.id);if(!this.valid(current)||current.url!==tab.url||(!automatic&&current.active!==true))throw Error("Tab changed");
            if(automatic&&!await this.b.permissions!.contains({origins:[permission]}))return {ok:false,reason:"SITE_PERMISSION_REVOKED"};
            if(!this.b.tabs.executeScript)throw Error("Appearance injection unavailable");
            const style=s??defaultStyle,cmd:PageCommand={expectedUrl:tab.url,css:mode==="remove"||!s?"":cssFor(style),gestures:mode!=="remove"&&!!s&&style.gestures,left:style.left,right:style.right,up:style.up,down:style.down,mode};
            const code=`(${appearancePage.toString()})(${JSON.stringify(cmd)})`;
            const result=await this.b.tabs.executeScript(tab.id,{code,frameId:0,matchAboutBlank:false,runAt:"document_idle"});
            if(automatic&&!await this.b.permissions!.contains({origins:[permission]})){await this.b.storage.local.set({[REVOCATION_KEY]:crypto.randomUUID()});throw Error("SITE_PERMISSION_REVOKED");}
            const after=await this.b.tabs.get(tab.id);if(!this.valid(after)||after.url!==tab.url||(!automatic&&after.active!==true))throw Error("Tab changed during appearance operation");
            if(result.length!==1||!record(result[0])||result[0].documentUrl!==tab.url||result[0].ok!==true)throw Error("Document refused appearance operation");
            return {ok:true,reason:result[0].reason};
        }finally{this.pending.delete(tab.id);}
    }
    async handle(m:unknown,sender:Sender):Promise<unknown>{
        if(!record(m)||!keys(m,["version","type","mode"])||m.version!==1||m.type!=="appearance"||!["apply","remove","inspect"].includes(m.mode as string)||sender.id!==this.b.runtime.id||sender.tab!==undefined||sender.url!==this.b.runtime.getURL("ui/popup.html"))return {ok:false,reason:"UNAUTHORIZED"};
        try{const tabs=await this.b.tabs.query({active:true,currentWindow:true});const t=tabs[0];if(tabs.length!==1||!t||!this.valid(t)||t.active!==true)throw Error("Regular active web tab required");return await this.inject(t,m.mode as PageCommand["mode"],false);}catch(e){return {ok:false,reason:e instanceof Error?e.message:"Appearance refused"};}
    }
    async onUpdated(id:number,change:{status?:string},tab:Tab){if(change.status!=="complete"||!this.valid(tab)||tab.id!==id)return;try{await this.inject(tab,"apply",true);}catch{/* automatic application never claims success; manual operation remains available */}}
    register(){this.b.tabs.onUpdated?.addListener((id,c,t)=>{void this.onUpdated(id,c,t);});this.b.permissions?.onRemoved?.addListener(()=>{void this.b.storage.local.set({[REVOCATION_KEY]:crypto.randomUUID()}).catch(()=>{});});}
}
