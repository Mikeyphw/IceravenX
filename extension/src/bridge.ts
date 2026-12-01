import {record,keys} from "./model.js";
export const bridgeStatus={protocol:1,automatic:false,reason:"EMBEDDER_DELEGATE_UNVERIFIED"} as const;
// Capability negotiation never authorizes a transfer. No native transport is registered in this build.
export function negotiateBridge(message:unknown):{version:1;available:false;reason:string}{
  if(!record(message)||!keys(message,["version","type"])||message.version!==1||message.type!=="hello")return {version:1,available:false,reason:"PROTOCOL_REFUSED"};
  return {version:1,available:false,reason:bridgeStatus.reason};
}
