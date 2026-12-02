import {keys,record,webUrl} from "./model.js";
export const APPEARANCE_KEY="appearance-v1";
export const REVOCATION_KEY="appearance-revocation-v1";
export type Scheme="stock"|"light"|"dark"|"amoled"|"sepia"|"custom";
export type Font="stock"|"sans-serif"|"serif"|"monospace";
export type Gesture="none"|"back"|"forward"|"top"|"bottom"|"inspect";
export type Style={scheme:Scheme;scale:number;font:Font;foreground:string;background:string;css:string;gestures:boolean;left:Gesture;right:Gesture;up:Gesture;down:Gesture};
export type Site={origin:string;enabled:boolean;style:Style};
export type Appearance={version:1;enabled:boolean;automatic:boolean;global:Style;sites:Site[]};
export const defaultStyle:Style={scheme:"stock",scale:100,font:"stock",foreground:"#eeeeee",background:"#151515",css:"",gestures:false,left:"forward",right:"back",up:"bottom",down:"top"};
export const defaultAppearance=():Appearance=>({version:1,enabled:false,automatic:false,global:{...defaultStyle},sites:[]});
const schemes:Scheme[]=["stock","light","dark","amoled","sepia","custom"];
const fonts:Font[]=["stock","sans-serif","serif","monospace"];
const gestures:Gesture[]=["none","back","forward","top","bottom","inspect"];
const color=/^#[0-9a-fA-F]{6}$/u;
const selector=/^(?:[a-zA-Z][a-zA-Z0-9_-]*|[.#][a-zA-Z_][a-zA-Z0-9_-]*|\*)(?:(?:[.#][a-zA-Z_][a-zA-Z0-9_-]*)|(?:[ ]+|[ ]*>[ ]*)(?:[a-zA-Z][a-zA-Z0-9_-]*|[.#][a-zA-Z_][a-zA-Z0-9_-]*|\*))*$/u;
const enumValues:Record<string,readonly string[]>={"font-family":["sans-serif","serif","monospace","system-ui"],"font-weight":["normal","bold","400","500","600","700"],"text-align":["start","end","left","right","center","justify"],"text-decoration":["none","underline","line-through"],"white-space":["normal","pre-wrap","break-spaces"],"overflow-wrap":["normal","break-word","anywhere"]};
const colorProperties=new Set(["color","background-color","border-color","text-decoration-color"]);
function safeDeclaration(property:string,value:string):boolean {
    if(colorProperties.has(property))return color.test(value)||value==="transparent"||value==="currentColor";
    if(Object.hasOwn(enumValues,property))return enumValues[property]!.includes(value);
    const m=/^(\d{1,3}(?:\.\d{1,2})?)(px|em|rem|%|ch)?$/u.exec(value);if(!m)return false;
    const n=Number(m[1]),unit=m[2]??"";
    if(property==="font-size")return (unit==="px"&&n>=10&&n<=48)||(unit==="%"&&n>=75&&n<=200)||(["em","rem"].includes(unit)&&n>=.75&&n<=2);
    if(property==="line-height")return (unit===""&&n>=1&&n<=2.5)||(unit==="%"&&n>=100&&n<=250);
    if(property==="letter-spacing")return (unit==="px"&&n<=5)||(unit==="em"&&n<=.3);
    if(property==="max-width")return (unit==="ch"&&n>=30&&n<=120)||(unit==="%"&&n>=40&&n<=100)||(unit==="px"&&n>=240&&n<=999);
    return false;
}
/** Strict appearance-only CSS, not a general stylesheet interpreter. No URL, functions, escapes, rules that hide content or remote resources. */
export function validateCss(input:unknown):string {
    if(typeof input!=="string"||input.length>12000||/[\\@()\[\]"'!\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/u.test(input))throw Error("Only local appearance CSS is allowed");
    if(input.includes("/*")||input.includes("*/"))throw Error("CSS comments are not supported");
    let rest=input.trim();const rules:string[]=[];let declarations=0;
    while(rest){
        if(rules.length>=100)throw Error("Too many CSS rules");
        const m=/^([^{}]+)\{([^{}]*)\}/u.exec(rest);if(!m)throw Error("Expected selector { property: value; }");
        const selectors=m[1]!.trim().replace(/\s+/gu," ").split(",").map(s=>s.trim());
        if(selectors.length>16||selectors.some(s=>s.length>160||!selector.test(s)))throw Error("Unsupported CSS selector");
        const values:string[]=[];
        for(const raw of m[2]!.split(";")){if(!raw.trim())continue;if(++declarations>500)throw Error("Too many CSS declarations");const a=raw.split(":");if(a.length!==2)throw Error("Invalid declaration");const prop=a[0]!.trim().toLowerCase(),value=a[1]!.trim();if(!safeDeclaration(prop,value))throw Error(`Unsupported appearance declaration: ${prop}`);values.push(`${prop}:${value} !important`);}
        if(!values.length)throw Error("Empty CSS rule");rules.push(`${selectors.join(",")} {${values.join(";")};}`);rest=rest.slice(m[0].length).trim();
    }
    return rules.join("\n");
}
function luminance(hex:string):number {const rgb=[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16)/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4);return rgb[0]!*.2126+rgb[1]!*.7152+rgb[2]!*.0722;}
export function contrast(a:string,b:string):number {const x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
export function validateStyle(v:unknown):Style {
    if(!record(v)||!keys(v,Object.keys(defaultStyle))||!schemes.includes(v.scheme as Scheme)||!fonts.includes(v.font as Font)||!Number.isInteger(v.scale)||Number(v.scale)<75||Number(v.scale)>200||typeof v.foreground!=="string"||!color.test(v.foreground)||typeof v.background!=="string"||!color.test(v.background)||typeof v.css!=="string"||typeof v.gestures!=="boolean"||![v.left,v.right,v.up,v.down].every(x=>gestures.includes(x as Gesture)))throw Error("Invalid appearance settings");
    validateCss(v.css);if(v.scheme==="custom"&&contrast(v.foreground,v.background)<4.5)throw Error("Custom text and background contrast must reach 4.5:1");return {...v} as Style;
}
export function exactOrigin(s:unknown):string|null {const u=webUrl(s);if(!u||u.pathname!=="/"||u.search||u.hash)return null;return u.origin;}
export function validateAppearance(v:unknown):Appearance {
    if(v===undefined)return defaultAppearance();
    if(!record(v)||!keys(v,["version","enabled","automatic","global","sites"])||v.version!==1||typeof v.enabled!=="boolean"||typeof v.automatic!=="boolean"||!Array.isArray(v.sites)||v.sites.length>64)throw Error("Invalid appearance configuration");
    const seen=new Set<string>(),sites:Site[]=[];for(const s of v.sites){if(!record(s)||!keys(s,["origin","enabled","style"])||typeof s.enabled!=="boolean"||typeof s.origin!=="string"||exactOrigin(s.origin)!==s.origin||seen.has(s.origin))throw Error("Invalid or duplicate site override");seen.add(s.origin);sites.push({origin:s.origin,enabled:s.enabled,style:validateStyle(s.style)});}
    return {version:1,enabled:v.enabled,automatic:v.automatic,global:validateStyle(v.global),sites};
}
export function effectiveStyle(c:Appearance,url:string):Style|null {const u=webUrl(url);if(!u||!c.enabled)return null;const s=c.sites.find(s=>s.origin===u.origin);return s?(s.enabled?s.style:null):c.global;}
export function cssFor(s:Style):string {
    s=validateStyle(s);const palette:Partial<Record<Scheme,[string,string]>>={light:["#202020","#ffffff"],dark:["#eeeeee","#171717"],amoled:["#eeeeee","#000000"],sepia:["#463725","#f4ecd8"],custom:[s.foreground,s.background]};const p=palette[s.scheme];let css="";
    if(p)css+=`html {color-scheme:${["dark","amoled"].includes(s.scheme)||s.scheme==="custom"&&luminance(p[1])<.18?"dark":"light"} !important;}\nhtml,body {color:${p[0]} !important;background-color:${p[1]} !important;}\n`;
    if(s.scale!==100)css+=`html {font-size:${s.scale}% !important;}\n`;
    if(s.font!=="stock")css+=`body {font-family:${s.font} !important;}\n`;
    return css+validateCss(s.css);
}
