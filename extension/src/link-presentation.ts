import {MAX_BATCH,handoff,publicHandoff,type Link} from "./model.js";
export type LinkActions={count:number;visible:number;hidden:number;eligible:boolean;batch:boolean;route:boolean;download:boolean};
export function linkActions(rows:Link[],filtered:Link[],selected:Set<string>,canDownload:boolean):LinkActions {
    const chosen=rows.filter(x=>selected.has(x.url)),visible=filtered.filter(x=>selected.has(x.url)).length;
    const eligible=chosen.length>0&&chosen.every(x=>publicHandoff(x.url));
    const valid=(type:"batch"|"route")=>{try{handoff(chosen,type);return true;}catch{return false;}};
    return {count:chosen.length,visible,hidden:chosen.length-visible,eligible,batch:eligible&&valid("batch"),route:eligible&&valid("route"),download:canDownload&&eligible&&chosen.length<=MAX_BATCH};
}
