import {api} from "./api.js";
/** Reject observable stale drafts; storage.local has no cross-document compare-and-swap. */
function stable(value:unknown):string {
    if(value===undefined)return "undefined";
    if(value===null||typeof value!=="object")return JSON.stringify(value);
    if(Array.isArray(value))return "["+value.map(stable).join(",")+"]";
    const row=value as Record<string,unknown>;
    return "{"+Object.keys(row).sort().map(k=>JSON.stringify(k)+":"+stable(row[k])).join(",")+"}";
}
export function sameStored(a:unknown,b:unknown):boolean{return stable(a)===stable(b);}
let busy=false;
export async function settingsOperation<T>(action:()=>Promise<T>):Promise<T>{
    if(busy)throw Error("Another settings operation is running; wait for its result.");
    busy=true;try{return await action();}finally{busy=false;}
}
export async function readStored(key:string):Promise<unknown>{return (await api().storage.local.get(key))[key];}
export async function saveReviewed(key:string,expected:unknown,next:unknown):Promise<void>{
    if(!sameStored(await readStored(key),expected))throw Error("Stored settings changed. Reload before saving; draft retained.");
    await api().storage.local.set({[key]:next});
    if(!sameStored(await readStored(key),next))throw Error("Saved state could not be confirmed. Reload before another write.");
}
export function observeSettings(key:string,callback:()=>void):void{
    api().storage.onChanged?.addListener((changes,area)=>{if(area==="local"&&Object.hasOwn(changes,key))callback();});
}
