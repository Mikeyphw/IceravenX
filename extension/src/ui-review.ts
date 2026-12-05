/** One explicit, text-only review dialog. No storage or browser authority. */
let active=false;
export function reviewAction(title:string,description:string,actionLabel:string):Promise<boolean> {
    if(active)return Promise.resolve(false);
    const dialog=document.createElement("dialog");
    if(typeof dialog.showModal!=="function")return Promise.resolve(false);
    active=true;
    const focus=document.activeElement;
    const h=document.createElement("h2");h.textContent=title;h.id="icx-review-title";
    const p=document.createElement("p");p.textContent=description;p.id="icx-review-description";
    const buttons=document.createElement("div");buttons.className="actions";
    const cancel=document.createElement("button"),approve=document.createElement("button");
    cancel.type=approve.type="button";cancel.textContent="Cancel";approve.textContent=actionLabel;approve.className="destructive";
    dialog.setAttribute("aria-labelledby",h.id);dialog.setAttribute("aria-describedby",p.id);buttons.append(cancel,approve);dialog.append(h,p,buttons);document.body.append(dialog);
    return new Promise(resolve=>{
        let decided=false;
        const finish=(yes:boolean)=>{if(decided)return;decided=true;active=false;if(dialog.open)dialog.close();dialog.remove();if(focus instanceof HTMLElement&&focus.isConnected)focus.focus();resolve(yes);};
        cancel.onclick=()=>finish(false);approve.onclick=()=>finish(true);
        dialog.addEventListener("cancel",event=>{event.preventDefault();finish(false);});dialog.addEventListener("close",()=>finish(false));
        try{dialog.showModal();cancel.focus();}catch{finish(false);}
    });
}
