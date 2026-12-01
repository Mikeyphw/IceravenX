import type {Gesture} from "./appearance.js";
export type PageCommand={expectedUrl:string;css:string;gestures:boolean;left:Gesture;right:Gesture;up:Gesture;down:Gesture;mode:"apply"|"remove"|"inspect"};
/** Serialized as packaged code in the isolated MV2 content-script world. All input is validated before injection. */
export function appearancePage(command:PageCommand):{ok:boolean;documentUrl:string;reason:string} {
    // This function intentionally has no module-local dependencies: executeScript evaluates its exact compiled body.
    if(window!==window.top||location.href!==command.expectedUrl||!["https:","http:"].includes(location.protocol))return {ok:false,documentUrl:location.href,reason:"DOCUMENT_CHANGED"};
    const world=globalThis as typeof globalThis & {__icxAppearanceV1?:()=>void};
    if(typeof world.__icxAppearanceV1==="function")world.__icxAppearanceV1();
    if(command.mode==="remove")return {ok:true,documentUrl:location.href,reason:"REMOVED"};
    if(!document.documentElement||!browser.storage.onChanged)return {ok:false,documentUrl:location.href,reason:"LIFECYCLE_UNAVAILABLE"};
    const style=document.createElement("style");style.textContent=command.css;
    const host=document.createElement("div");const shadow=host.attachShadow({mode:"closed"});
    const panel=document.createElement("div");const handle=document.createElement("button");const dismiss=document.createElement("button");const message=document.createElement("p");
    const sheet=document.createElement("style");sheet.textContent=`:host{all:initial;position:fixed;right:24px;bottom:max(24px,env(safe-area-inset-bottom));z-index:2147483647;color-scheme:light} div{font:14px system-ui;color:#202020;background:#fff;padding:8px;border:1px solid #777;border-radius:8px;max-width:min(320px,80vw);box-shadow:0 2px 10px #0004} button{font:inherit;min-height:44px;margin:2px;padding:5px 9px;color:#111;background:#f6f6f6;border:1px solid #777;border-radius:5px} button:focus-visible{outline:3px solid #1565c0} p{overflow-wrap:anywhere;margin:5px 0} textarea{box-sizing:border-box;width:100%;min-height:70px} a{color:#00478a} .handle{touch-action:none;user-select:none} :focus-visible{outline:3px solid #1565c0}`;
    const cleanups:(()=>void)[]=[];let inspect=false;let disposed=false;
    let start:{id:number;x:number;y:number;time:number}|null=null;
    const reset=()=>{start=null;};
    const editing=()=>{const active=document.activeElement;return !!active?.closest("input,textarea,select,[contenteditable]:not([contenteditable=false]),[role=textbox]")||!!window.getSelection()?.toString();};
    const valid=()=>!disposed&&document.visibilityState==="visible"&&window===window.top&&location.href===command.expectedUrl;
    const action=(a:Gesture)=>{if(!valid()||editing())return;switch(a){case "back":history.back();break;case "forward":history.forward();break;case "top":window.scrollTo({top:0,behavior:"instant"});break;case "bottom":window.scrollTo({top:document.documentElement.scrollHeight,behavior:"instant"});break;case "inspect":beginInspect();break;}};
    const cancelInspect=()=>{inspect=false;message.textContent="";};
    function beginInspect(){if(!valid())return;inspect=true;message.textContent="Tap an element to inspect. Forms and editing controls are ignored. Close cancels.";}
    const clickInspect=(e:MouseEvent)=>{
        if(!inspect||!e.isTrusted||!valid()||editing()||e.composedPath().includes(host))return;
        const el=e.composedPath().find(x=>x instanceof Element) as Element|undefined;
        if(!el||el.closest("input,textarea,select,button,[contenteditable]:not([contenteditable=false]),[role=textbox],iframe"))return;
        inspect=false;e.preventDefault();e.stopImmediatePropagation();
        const tag=el.localName.slice(0,60),computed=getComputedStyle(el);message.textContent=`${tag} · ${computed.fontSize} · ${computed.color} · ${computed.backgroundColor}`;
        panel.querySelectorAll("textarea,a,.copy-link").forEach(node=>node.remove());
        const link=el.closest("a[href],area[href]");if(!link)return;
        try {const u=new URL(link.getAttribute("href")??"",document.baseURI);if(!["http:","https:"].includes(u.protocol)||u.username||u.password||u.href.length>4096)return;
            const out=document.createElement("textarea");out.readOnly=true;out.value=u.href;out.setAttribute("aria-label","Inspected link — may contain sensitive query parameters");
            const copy=document.createElement("button");copy.className="copy-link";copy.textContent="Select link to copy";copy.onclick=ev=>{if(ev.isTrusted){out.focus();out.select();}};
            const open=document.createElement("a");open.href=u.href;open.textContent="Open inspected link";open.rel="noreferrer noopener";open.referrerPolicy="no-referrer";
            panel.append(out,copy,open);
        }catch{/* malformed link */}
    };
    function dispose(){if(disposed)return;disposed=true;reset();inspect=false;for(const c of cleanups.splice(0))try{c();}catch{/* independent cleanup */}style.remove();host.remove();if(world.__icxAppearanceV1===dispose)delete world.__icxAppearanceV1;}
    world.__icxAppearanceV1=dispose;
    try {
        if(command.css){document.documentElement.append(style);if(!style.sheet||!style.sheet.cssRules.length)throw Error("Stylesheet blocked");}
        if(command.gestures||command.mode==="inspect"){
            panel.append(message);dismiss.textContent="Close";dismiss.onclick=e=>{if(e.isTrusted){cancelInspect();dispose();}};panel.append(dismiss);
            if(command.gestures){
                handle.className="handle";handle.textContent="Swipe here";handle.setAttribute("aria-label","IceravenX gesture handle");panel.append(handle);
                // Only this dedicated handle claims touch; ordinary page scrolling, pinch, native edge gestures and controls are untouched.
                handle.addEventListener("pointerdown",e=>{if(!e.isTrusted||e.pointerType!=="touch"||!e.isPrimary||!valid()||editing()){reset();return;}start={id:e.pointerId,x:e.clientX,y:e.clientY,time:performance.now()};handle.setPointerCapture(e.pointerId);});
                handle.addEventListener("pointercancel",reset);handle.addEventListener("lostpointercapture",reset);
                handle.addEventListener("pointerup",e=>{const s=start;reset();if(!s||!e.isTrusted||e.pointerId!==s.id||performance.now()-s.time>1100||!valid())return;const dx=e.clientX-s.x,dy=e.clientY-s.y,ax=Math.abs(dx),ay=Math.abs(dy);if(Math.max(ax,ay)<64||Math.min(ax,ay)*1.6>Math.max(ax,ay))return;action(ax>ay?(dx<0?command.left:command.right):(dy<0?command.up:command.down));});
                // Keyboard/screen-reader accessible equivalents for every configured action.
                for(const a of [...new Set([command.left,command.right,command.up,command.down])])if(a!=="none"){const b=document.createElement("button");b.textContent=a;b.onclick=e=>{if(e.isTrusted)action(a);};panel.append(b);}
            }
            shadow.append(sheet,panel);document.documentElement.append(host);document.addEventListener("click",clickInspect,true);cleanups.push(()=>document.removeEventListener("click",clickInspect,true));
            if(command.mode==="inspect")beginInspect();
        }
        const key=(e:KeyboardEvent)=>{if(e.isTrusted&&e.key==="Escape")cancelInspect();};document.addEventListener("keydown",key);cleanups.push(()=>document.removeEventListener("keydown",key));
        window.addEventListener("pagehide",dispose,{once:true});cleanups.push(()=>window.removeEventListener("pagehide",dispose));
        const visibility=()=>{if(document.visibilityState!=="visible"){reset();cancelInspect();}};document.addEventListener("visibilitychange",visibility);cleanups.push(()=>document.removeEventListener("visibilitychange",visibility));
        // Global configuration changes and explicit grant revocations invalidate the old in-page controller.
        const onChanged=(changes:Record<string,unknown>,area:string)=>{if(area==="local"&&(Object.hasOwn(changes,"appearance-v1")||Object.hasOwn(changes,"appearance-revocation-v1")))dispose();};
        browser.storage.onChanged?.addListener(onChanged);cleanups.push(()=>browser.storage.onChanged?.removeListener(onChanged));
        return {ok:true,documentUrl:location.href,reason:command.mode==="inspect"?"INSPECTOR_READY":"APPLIED"};
    }catch{dispose();return {ok:false,documentUrl:location.href,reason:"PAGE_APPLY_FAILED"};}
}
