import {readFileSync,readdirSync} from 'node:fs';
import assert from 'node:assert/strict';
const manifest=JSON.parse(readFileSync('manifest.json','utf8'));
assert.equal(manifest.manifest_version,2);assert.equal(manifest.incognito,'not_allowed');assert.deepEqual(manifest.permissions,['activeTab','storage']);assert.deepEqual(manifest.optional_permissions,['http://*/*','https://*/*','downloads','webNavigation']);assert(!manifest.content_scripts&&!manifest.externally_connectable);
for(const file of readdirSync('src').filter(x=>x.endsWith('.ts'))){const src=readFileSync('src/'+file,'utf8');assert(!/\b(?:eval|Function)\s*\(|\.innerHTML\s*=|\b(?:XMLHttpRequest|fetch)\s*\(|\b(?:sendNativeMessage|connectNative)\s*\(/.test(src),`Forbidden surface: ${file}`);}
for(const file of readdirSync('ui').filter(x=>x.endsWith('.html'))){const s=readFileSync('ui/'+file,'utf8');assert(!/<script(?![^>]*\bsrc=)|\son\w+=|javascript:/i.test(s),`Unsafe HTML ${file}`);}
console.log('Web source safety lint PASS');
