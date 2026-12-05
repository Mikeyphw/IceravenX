/** Presentation only: stable routes, no extension permissions or storage.
 * The popup sender URL must stay exactly ui/popup.html (no fragment).
 */
export function workspaceRoute(state:unknown,routes:readonly string[]):string|null {
    const name=state&&typeof state==="object"?(state as Record<string,unknown>).icxRoute:null;
    return typeof name==="string"&&routes.includes(name)?name:routes[0]??null;
}
export function mountWorkspace(root:Document=document):void {
    const nav=root.querySelector<HTMLElement>("[data-workspace-nav]");
    if(!nav)return;
    const links=Array.from(nav.querySelectorAll<HTMLButtonElement>("button[data-route]"));
    const panels=Array.from(root.querySelectorAll<HTMLElement>("[data-panel]"));
    const routes=links.map(a=>a.dataset.route??"");
    if(!routes.length||new Set(routes).size!==routes.length||panels.length!==routes.length||routes.some(id=>!panels.some(p=>p.id===id)))return;
    let selected:string|null=null;
    const select=(id:string|null,focus:boolean)=>{
        selected=id;
        for(const a of links){if(a.dataset.route===id)a.setAttribute("aria-current","page");else a.removeAttribute("aria-current");}
        for(const panel of panels){panel.hidden=panel.id!==id;if(!panel.hidden&&focus){panel.querySelector<HTMLElement>("h2")?.focus({preventScroll:true});panel.scrollIntoView({block:"start"});}}
    };
    for(const a of links)a.addEventListener("click",()=>{
        const next=a.dataset.route??null;if(next!==selected){try{history.pushState({icxRoute:next},"");}catch{/* same-document fallback; never alter the sender URL */}}
        select(next,true);
    });
    root.querySelector("[data-skip-workspace]")?.addEventListener("click",event=>{event.preventDefault();root.getElementById("workspace")?.focus();root.getElementById("workspace")?.scrollIntoView({block:"start"});});
    window.addEventListener("popstate",event=>select(workspaceRoute(event.state,routes),true));
    const initial=workspaceRoute(history.state,routes);try{history.replaceState({icxRoute:initial},"");}catch{/* no History API on this host */}select(initial,false);
}
if(typeof document!=="undefined")mountWorkspace();
