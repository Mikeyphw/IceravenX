"""Local real-DOM regression of the built unsigned XPI, with fake BrowserApi.

Requires Playwright Python and an installed Chromium (no browser download).
Never uses an actual browsing tab, real extension credentials or network APIs.
Physical Gecko/Android and TalkBack acceptance remain independent.
"""
from __future__ import annotations

import argparse
import re
from html import escape
from pathlib import Path
from zipfile import ZipFile

from playwright.sync_api import expect, sync_playwright

FIXTURE = r"""
(() => {
 const clone = v => structuredClone(v);
 if(!crypto.randomUUID)Object.defineProperty(crypto,"randomUUID",{value:()=>"fixture-00000000-0000-0000-0000-000000000000"});
 const defaults={version:1,enabled:true,images:true,media:true,frames:false,downloads:false};
 const style={scheme:'stock',scale:100,font:'stock',foreground:'#eeeeee',background:'#151515',css:'',gestures:false,left:'forward',right:'back',up:'bottom',down:'top'};
 const appearance={version:1,enabled:false,automatic:false,global:style,sites:[]};
 const media={version:1,enabled:true,defaultRate:1,sites:[{origin:'https://example.org',rate:1.5}],positions:[]};
 const listeners=new Set(), removed=new Set();
 const fixture={store:{settings:clone(defaults),'appearance-v1':clone(appearance),'media-settings-v1':clone(media)},calls:[],grants:new Set(['https://example.org/*']),apis:new Set(['activeTab','storage','downloads']),clipboard:[],fail:null,malformed:false,mediaToken:'doc-1',delay:0};
 fixture.change=(key,value)=>{const oldValue=fixture.store[key];fixture.store[key]=clone(value);for(const cb of listeners)cb({[key]:{oldValue,newValue:clone(value)}},'local');};
 const event=set=>({addListener:f=>set.add(f),removeListener:f=>set.delete(f)});
 const player=(patch={})=>({id:'1',kind:'video',label:'Public video',paused:true,rate:1,position:12,duration:120,width:1920,height:1080,format:'MP4',sourceEligible:true,sourceReason:'DIRECT_CANDIDATE',audioOnly:false,audioOnlySupported:true,...patch});
 Object.defineProperty(navigator,'clipboard',{value:{writeText:async text=>{fixture.clipboard.push(text);}},configurable:true});
 Object.defineProperty(navigator,'share',{value:async value=>{fixture.calls.push(['share',value]);},configurable:true});
 window.fixture=fixture;
 window.browser={runtime:{id:'fixture',getURL:p=>location.origin+'/'+p,openOptionsPage:async()=>fixture.calls.push(['options']),sendMessage:async m=>{fixture.calls.push(['message',clone(m),location.href]);if(fixture.delay)await new Promise(r=>setTimeout(r,fixture.delay));if(fixture.fail)return {ok:false,reason:fixture.fail,error:fixture.fail};if(m.type==='collect')return {ok:true,token:'collection',frames:1,truncated:false,capabilities:{download:true},items:fixture.malformed?[{url:'javascript:bad'}]:[{url:'https://example.org/a.zip',kind:'link',label:'Archive',origin:'https://example.org',frame:0},{url:'https://example.org/private?token=x',kind:'link',label:'Sensitive',origin:'https://example.org',frame:0},{url:'https://cdn.example.org/movie.mp4',kind:'video',label:'Movie',origin:'https://example.org',frame:0}]};if(m.type==='download')return {ok:true,results:m.urls.map(url=>({url,state:'UNKNOWN'}))};if(m.type==='appearance')return {ok:true,reason:m.mode==='remove'?'REMOVED':'APPLIED'};if(m.type==='media'){if(m.action==='scan')return {ok:true,token:fixture.mediaToken,items:[player(),player({id:'2',label:'Protected video',sourceEligible:false,sourceReason:'PROTECTED',audioOnlySupported:false})],limited:false};if(m.action==='source')return {ok:true,url:'https://example.org/public.mp4',item:player()};return {ok:true,item:player({id:m.id,paused:m.action!=='play',audioOnly:m.action==='audio'})};}throw Error('Unexpected message');}},
 storage:{local:{get:async key=>({[key]:clone(fixture.store[key])}),set:async data=>{fixture.calls.push(['write',clone(data)]);for(const [key,value] of Object.entries(data))fixture.change(key,value);}},onChanged:event(listeners)},
 permissions:{getAll:async()=>({origins:[...fixture.grants],permissions:[...fixture.apis]}),request:async p=>{fixture.calls.push(['permission',clone(p)]);for(const x of p.origins??[])fixture.grants.add(x);for(const x of p.permissions??[])fixture.apis.add(x);return true;},remove:async p=>{fixture.calls.push(['revoke',clone(p)]);for(const x of p.origins??[])fixture.grants.delete(x);for(const x of p.permissions??[])fixture.apis.delete(x);for(const cb of removed)cb(p);return true;},onRemoved:event(removed)}};
})();
"""


def mount(page, archive, name):
    # No network access: the exact packaged HTML/CSS and compiled controllers
    # are read from the XPI. Only fixture resource addressing is translated to
    # inline CSS/srcdoc and blob module URLs. BrowserApi is explicitly fake.
    html = archive.read('ui/' + name).decode()
    css = archive.read('ui/style.css').decode()
    script_names = re.findall(r'<script type="module" src="../build/([^"<>]+)"></script>', html)
    html = re.sub(r'<script type="module" src="../build/[^"<>]+"></script>', '', html)
    html = html.replace('<link rel="stylesheet" href="style.css">', '<style>'+css+'</style>')
    if name == 'options.html':
        preview = archive.read('ui/appearance-preview.html').decode().replace('<link rel="stylesheet" href="style.css">','<style>'+css+'</style>')
        html = html.replace('src="appearance-preview.html"','srcdoc="'+escape(preview, quote=True)+'"')
    page.set_content(html)
    page.evaluate(FIXTURE)
    modules = {n.split('/')[-1]: archive.read(n).decode() for n in archive.namelist() if n.startswith('build/') and n.endswith('.js')}
    page.evaluate(r"""async ({modules,entries})=>{
        const urls=new Map(),busy=new Set();
        const resolve=name=>{if(urls.has(name))return urls.get(name);if(!Object.hasOwn(modules,name)||busy.has(name))throw Error('Invalid module dependency');busy.add(name);const source=modules[name].replace(/(from\s*["'])\.\/([A-Za-z0-9-]+\.js)(["'])/g,(_m,a,b,c)=>a+resolve(b)+c);const url=URL.createObjectURL(new Blob([source],{type:'text/javascript'}));urls.set(name,url);busy.delete(name);return url;};
        try{for(const name of entries)await import(resolve(name));}finally{for(const url of urls.values())URL.revokeObjectURL(url);}
    }""", {'modules': modules, 'entries': script_names})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--xpi', type=Path, required=True)
    parser.add_argument('--chromium', type=Path, required=True)
    args = parser.parse_args()
    count = 0
    with ZipFile(args.xpi) as archive:
        assert archive.testzip() is None
        with sync_playwright() as playwright:
            browser = playwright.chromium.launch(executable_path=str(args.chromium), headless=True, args=['--no-sandbox'])
            context = browser.new_context(viewport={'width': 320, 'height': 680}, offline=True)
            context.route('**/*', lambda route: route.abort())
            page = context.new_page()
            errors = []
            page.on('pageerror', lambda error: errors.append(str(error)))
            def test(name, callback):
                nonlocal count
                callback()
                assert not errors, errors
                count += 1
                print(f'PASS {name}', flush=True)
            def route(name):
                page.locator(f'button[data-route="{name}"]').click()
                expect(page.locator('#' + name)).to_be_visible()
                expect(page.locator(f'button[data-route="{name}"]')).to_have_attribute('aria-current', 'page')
            def confirm(label):
                page.get_by_role('dialog').get_by_role('button', name=label, exact=True).click()
            def calls(kind):
                return page.evaluate('(kind)=>fixture.calls.filter(x=>x[0]===kind)', kind)
            def layout():
                for width, height, scale, mode in ((320, 680, 100, 'light'),(850, 400, 100, 'dark'),(320,680,200,'dark')):
                    page.set_viewport_size({'width':width,'height':height})
                    page.emulate_media(color_scheme=mode)
                    page.evaluate('(scale)=>document.documentElement.style.fontSize=scale+"%"',scale)
                    for nav in page.locator('button[data-route]').all():
                        nav.click()
                        sizes=page.evaluate('()=>({w:document.documentElement.scrollWidth,v:innerWidth,small:[...document.querySelectorAll("button:not([disabled]),summary")].filter(x=>x.getClientRects().length&&x.getBoundingClientRect().height<47).map(x=>x.id||x.textContent)})')
                        assert sizes['w']<=sizes['v']+1, sizes
                        assert not sizes['small'], sizes
                page.evaluate('()=>document.documentElement.style.fontSize=""')
                page.set_viewport_size({'width':320,'height':680})
                page.emulate_media(color_scheme='light')
            mount(page,archive,'popup.html')
            expect(page.locator('#links-page')).to_be_visible()
            def initial():
                assert not calls('message')
                expect(page.locator('#copy')).to_be_disabled()
                route('media-page');expect(page.locator('#media-play')).to_be_disabled()
                route('appearance-page');page.locator('#ap-apply').click();expect(page.locator('#status')).to_contain_text('Appearance applied')
                assert calls('message')[-1][2]=='about:blank'
                page.go_back();expect(page.locator('#media-page')).to_be_visible();assert page.url=='about:blank'
                route('links-page');assert page.url=='about:blank'
            test('same_url_navigation_and_no_autocollect', initial)
            def links():
                page.locator('#collect').click();expect(page.locator('#count')).to_contain_text('3 collected')
                page.locator('#search').fill('Archive');page.locator('#select').click();expect(page.locator('#route')).to_be_enabled()
                page.locator('#copy').click();expect(page.locator('#output')).to_have_value('https://example.org/a.zip');assert page.evaluate('fixture.clipboard.at(-1)')=='https://example.org/a.zip'
                page.locator('#search').fill('Sensitive');expect(page.locator('#count')).to_contain_text('1 selected outside filters')
                page.locator('#select').click();expect(page.locator('#route')).to_be_disabled();expect(page.locator('#batch')).to_be_disabled();expect(page.locator('#download')).to_be_disabled();expect(page.locator('#output-panel')).to_be_hidden()
                expect(page.locator('#selected-urls li')).to_have_count(2)
                page.locator('#clear').click();page.locator('#search').fill('Archive');page.locator('#select').click()
                page.locator('#saveJson').click();expect(page.locator('#exportLink a')).to_have_attribute('download','iceravenx-links.json')
                page.locator('#download').click();expect(page.locator('#status')).to_contain_text('UNKNOWN is not safe to retry');expect(page.locator('#output')).to_have_value(re.compile('UNKNOWN'))
                assert [x[1] for x in calls('message') if x[1]['type']=='download']==[{'version':1,'type':'download','token':'collection','urls':['https://example.org/a.zip']}]
            test('link_selection_filters_and_real_reviewed_actions', links)
            def invalid():
                page.evaluate('fixture.malformed=true');page.locator('#collect').click();expect(page.locator('#status')).to_contain_text('Invalid collection row');expect(page.locator('#copy')).to_be_disabled();expect(page.locator('#output-panel')).to_be_hidden();page.evaluate('fixture.malformed=false')
            test('malformed_collection_fails_closed',invalid)
            def media_controls():
                route('media-page');page.locator('#media-scan').click();expect(page.locator('#media-list option')).to_have_count(2);expect(page.locator('#media-play')).to_be_enabled()
                page.locator('#media-list').select_option('2');expect(page.locator('#media-copy')).to_be_disabled();expect(page.locator('#media-audio')).to_be_disabled()
                page.locator('#media-list').select_option('1');expect(page.locator('#media-copy')).to_be_enabled()
                page.locator('#media-position').fill('');page.locator('#media-seek').click();expect(page.locator('#media-status')).to_contain_text('Enter seconds');expect(page.locator('#media-play')).to_be_enabled()
                page.locator('#media-handoff').click();expect(page.locator('#media-output')).to_have_value('ICX-W03/1\nhttps://example.org/public.mp4')
                page.evaluate("fixture.fail='STALE_MEDIA'");page.locator('#media-play').click();expect(page.locator('#media-status')).to_contain_text('Discover players again');expect(page.locator('#media-play')).to_be_disabled();expect(page.locator('#media-output')).to_be_hidden();page.evaluate('fixture.fail=null')
            test('media_selection_eligibility_and_stale_refusal',media_controls)
            def popup_access():
                route('access-page');page.locator('#origin').fill('https://site.example/path');expect(page.locator('#grant-preview')).to_contain_text('https://site.example/*');page.locator('#grant').click();expect(page.locator('#status')).to_contain_text('Granted https://site.example/*');assert calls('permission')[-1][1]=={'origins':['https://site.example/*']}
            test('explicit_popup_access_pattern',popup_access)
            test('popup_responsive_layout',layout)
            page.close();page=context.new_page();page.on('pageerror', lambda error: errors.append(str(error)));mount(page,archive,'options.html');expect(page.locator('#settings-state')).to_contain_text('Stored settings loaded')
            def settings():
                page.locator('#images').uncheck();route('media-settings');route('collector-settings');expect(page.locator('#images')).not_to_be_checked();assert not calls('write')
                page.locator('#save').click();expect(page.locator('#settings-state')).to_contain_text('saved and read back');assert page.evaluate('fixture.store.settings.images') is False
                page.locator('#media').uncheck();page.evaluate("fixture.change('settings',{...fixture.store.settings,frames:true})");page.locator('#save').click();expect(page.locator('#settings-state')).to_contain_text('Stored settings changed');assert page.evaluate('fixture.store.settings.media') is True
            test('collector_draft_persistence_and_stale_refusal',settings)
            def appearance():
                route('appearance-settings');page.locator('#ap-enabled').check();page.locator('#ap-scheme').select_option('amoled');page.locator('#ap-scale').fill('125');page.locator('#ap-preview').click();expect(page.locator('#ap-status')).to_contain_text('Preview updated');assert page.evaluate("document.getElementById('ap-preview-frame').contentDocument.getElementById('preview-style').textContent.includes('125%')")
                assert page.evaluate("fixture.store['appearance-v1'].enabled") is False
                page.locator('#ap-origin').fill('https://example.org');page.locator('#ap-add-site').click();expect(page.locator('#ap-sites')).to_have_value('https://example.org');page.locator('#ap-site-enabled').uncheck();page.locator('#ap-save').click();expect(page.locator('#ap-status')).to_contain_text('Saved and read back');assert page.evaluate("fixture.store['appearance-v1'].sites[0].enabled") is False
                page.locator('#ap-reset').click();confirm('Cancel');assert page.evaluate("fixture.store['appearance-v1'].sites.length") == 1
                page.locator('#ap-export').click();expect(page.locator('#ap-transfer')).not_to_be_empty();page.locator('#ap-import').click();expect(page.locator('#ap-status')).to_contain_text('Validated draft imported')
            test('appearance_preview_sites_export_and_reset_cancel',appearance)
            def media_settings():
                route('media-settings');expect(page.locator('#media-saved-summary')).to_contain_text('1 saved site speed');page.locator('#media-reset').click();confirm('Cancel');assert page.evaluate("fixture.store['media-settings-v1'].sites.length") == 1
                page.locator('#media-reset').click();confirm('Clear preferences');expect(page.locator('#media-options-status')).to_contain_text('cleared and read back');assert page.evaluate("fixture.store['media-settings-v1'].sites.length") == 0
            test('media_review_and_readback',media_settings)
            def permissions():
                route('permissions-settings');page.get_by_role('button',name='Revoke https://example.org/*',exact=True).click();confirm('Cancel');assert not calls('revoke')
                page.get_by_role('button',name='Revoke https://example.org/*',exact=True).click();confirm('Revoke access');expect(page.locator('#status')).to_contain_text('Access no longer reported');assert calls('revoke')[-1][1]=={'origins':['https://example.org/*']}
                page.get_by_role('button',name='Revoke downloads',exact=True).click();confirm('Revoke access');expect(page.get_by_role('button',name='Revoke downloads',exact=True)).to_have_count(0)
            test('permission_inventory_and_reviewed_revocation',permissions)
            def reset():
                route('recovery-settings');page.locator('#reset').click();confirm('Cancel');assert page.evaluate("fixture.store['appearance-v1'].enabled") is True
                page.locator('#reset').click();confirm('Reset and revoke');expect(page.locator('#status')).to_contain_text('Defaults restored and optional grants absent');route('appearance-settings');expect(page.locator('#ap-enabled')).not_to_be_checked();route('collector-settings');expect(page.locator('#images')).to_be_checked();route('media-settings');expect(page.locator('#media-enabled')).to_be_checked()
            test('global_reset_rehydrates_all_editors',reset)
            test('options_responsive_layout',layout)
            browser.close()

    print(f'{count}/{count} real packaged DOM fixtures passed')


if __name__=='__main__':
    main()
