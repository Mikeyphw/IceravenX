import {keys,record,webUrl,publicHandoff} from "./model.js";
export const MEDIA_KEY="media-settings-v1";
export const RATES=[0.5,0.75,1,1.25,1.5,1.75,2,2.5,3] as const;
export type MediaSettings={version:1;enabled:boolean;defaultRate:number;sites:{origin:string;rate:number}[];positions:{origin:string;url:string;seconds:number}[]};
export function directMedia(url:unknown):url is string {if(typeof url!=="string"||!publicHandoff(url))return false;const u=new URL(url),h=u.hostname.toLowerCase();return u.href===url&&u.port!=="0"&&!/%(?:0[0-9a-f]|1[0-9a-f]|7f)/i.test(url)&&!h.endsWith(".")&&h.includes(".")&&!/^[0-9.]+$/.test(h)&&!/(?:\.local|\.localhost|\.internal|\.onion)$/.test(h)&&/\.(?:mp4|m4v|webm|ogv|mp3|m4a|aac|ogg|oga|opus|wav|flac)$/i.test(new URL(url).pathname);}
export function mediaOrigin(url:unknown):string|null {return webUrl(url)?.origin??null;}
export const rateValid=(v:unknown):v is number=>typeof v==="number"&&RATES.some(x=>x===v);
export function mediaSettings(value:unknown):MediaSettings {
 const fallback:MediaSettings={version:1,enabled:value===undefined,defaultRate:1,sites:[],positions:[]};
 if(value===undefined)return fallback;
 if(!record(value)||!keys(value,["version","enabled","defaultRate","sites","positions"])||value.version!==1||typeof value.enabled!=="boolean"||!rateValid(value.defaultRate)||!Array.isArray(value.sites)||value.sites.length>64||!Array.isArray(value.positions)||value.positions.length>64)return fallback;
 const sites:MediaSettings["sites"]=[],positions:MediaSettings["positions"]=[];
 for(const v of value.sites){if(!record(v)||!keys(v,["origin","rate"])||typeof v.origin!=="string"||mediaOrigin(v.origin)!==v.origin||!rateValid(v.rate)||sites.some(x=>x.origin===v.origin))return fallback;sites.push({origin:v.origin,rate:v.rate});}
 for(const v of value.positions){if(!record(v)||!keys(v,["origin","url","seconds"])||typeof v.origin!=="string"||mediaOrigin(v.origin)!==v.origin||!directMedia(v.url)||typeof v.seconds!=="number"||!Number.isFinite(v.seconds)||v.seconds<0||v.seconds>604800||positions.some(x=>x.origin===v.origin&&x.url===v.url))return fallback;positions.push({origin:v.origin,url:v.url,seconds:v.seconds});}
 return {version:1,enabled:value.enabled,defaultRate:value.defaultRate,sites,positions};
}
export function mediaHandoff(url:string):string {if(!directMedia(url))throw Error("Direct public HTTPS media required");return `ICX-W03/1\n${url}`;}
