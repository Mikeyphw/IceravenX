import type {Permissions} from "./api.js";
/** The browser's own getAll result, not the native add-on inventory. Never request management access. */
export function ownPermissionInventory(value:Permissions): {apis:string[];origins:string[]} {
  if(!value||typeof value!=="object")throw Error("Invalid permission inventory");
  const bounded=(items:unknown):string[]=>{
    if(items===undefined)return [];
    if(!Array.isArray(items)||items.length>1024||items.some(x=>typeof x!=="string"||!x.length||x.length>4096||/[\u0000-\u001f\u007f]/.test(x)))throw Error("Invalid permission roster");
    return [...new Set(items as string[])].sort();
  };
  return {apis:bounded(value.permissions),origins:bounded(value.origins)};
}
