export interface Tab {id?: number; url?: string; incognito?: boolean; active?: boolean; windowId?: number}
export interface FrameIdentity {tabId:number;frameId:number;url:string;documentId?:string;errorOccurred?:boolean}
export interface Sender {id?: string; url?: string; tab?: Tab; frameId?: number}
export interface Permissions {origins?: string[]; permissions?: string[]}
export interface BrowserApi {
  runtime: {id:string;getURL(path:string):string;sendMessage(message:unknown):Promise<unknown>;onMessage:{addListener(handler:(message:unknown,sender:Sender)=>Promise<unknown>|undefined):void};openOptionsPage?:()=>Promise<void>};
  tabs: {query(query:{active:boolean;currentWindow:boolean}):Promise<Tab[]>;get(id:number):Promise<Tab>;executeScript?: (id:number,details:{file:string;frameId:number;matchAboutBlank:false;runAt:"document_idle"})=>Promise<unknown[]>};
  webNavigation?:{getAllFrames(details:{tabId:number}):Promise<FrameIdentity[]|null>};
  permissions?: {contains(p:Permissions):Promise<boolean>;request(p:Permissions):Promise<boolean>;remove(p:Permissions):Promise<boolean>;getAll():Promise<Permissions>};
  storage: {local:{get(key:string):Promise<Record<string,unknown>>;set(data:Record<string,unknown>):Promise<void>}};
  downloads?:{download(options:{url:string;saveAs:true;incognito:false}):Promise<number>};
}
declare global { const browser:BrowserApi; }
export const api = ():BrowserApi=>browser;
