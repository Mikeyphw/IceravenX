// executeScript returns the final expression; nothing is installed persistently.
(() => {
  const limit=1000;const items:{url:string;label:string;kind:string}[]=[];const seen=new Set<string>();let truncated=false;
  const add=(raw:string|null|undefined,label:string,kind:string)=>{
    if(!raw||raw.length>4096||/[\u0000-\u001f\u007f\\]/u.test(raw))return;
    try{const u=new URL(raw,document.baseURI);if(!["http:","https:"].includes(u.protocol)||u.username||u.password||u.href.length>4096||seen.has(u.href))return;
      if(items.length>=limit){truncated=true;return;}seen.add(u.href);items.push({url:u.href,label:label.trim().slice(0,200),kind});}catch{/* invalid href */}
  };
  // The DOM, not the network, is the only source; currentSrc reflects responsive media selection.
  const roots:(Document|ShadowRoot)[]=[document];let scanned=0;
  for(let i=0;i<roots.length&&i<128;i++){
    const root=roots[i];if(!root)continue;
    const walker=document.createTreeWalker(root,NodeFilter.SHOW_ELEMENT);
    for(let node=walker.nextNode();node;node=walker.nextNode()){
      if(++scanned>50000){truncated=true;break;}
      const el=node as Element;if(el.shadowRoot&&roots.length<128)roots.push(el.shadowRoot);
      if(el.matches("a[href],area[href]"))add(el.getAttribute("href"),el.getAttribute("aria-label")||el.getAttribute("title")||el.textContent?.slice(0,200)||"","link");
      else if(el instanceof HTMLImageElement)add(el.currentSrc||el.getAttribute("src"),el.alt||el.title,"image");
      else if(el instanceof HTMLMediaElement){const kind=el instanceof HTMLVideoElement?"video":"audio";add(el.currentSrc||el.getAttribute("src"),el.title,kind);if(el instanceof HTMLVideoElement)add(el.getAttribute("poster"),el.title,"image");}
      else if(el instanceof HTMLSourceElement&&el.parentElement instanceof HTMLMediaElement)add(el.getAttribute("src"),"",el.parentElement instanceof HTMLVideoElement?"video":"audio");
      if(truncated)break;
    }
    if(truncated)break;
  }
  return {version:1,documentUrl:location.href,top:window===window.top,items,truncated};
})();
