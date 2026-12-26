import {describe,it,expect} from 'vitest';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
const script=readFileSync(new URL('../src/lib/theme-init.js',import.meta.url),'utf8');
function appearance(saved:string|null=null,light=false,blocked=false){
 const dataset:Record<string,string>={},controls=[{value:''},{value:''}],events:Record<string,Function>={},windowEvents:Record<string,Function>={},mediaEvents:Record<string,Function>={};let stored=saved;
 const group=(name:string)=>['light','dark','system'].map(value=>({name,type:'radio',value,checked:false,matches:()=>true}));
 const radios=group('menu-theme'),footer=group('footer-theme');
 const media={matches:light,addEventListener:(name:string,fn:Function)=>{mediaEvents[name]=fn;}};
 runInNewContext(script,{document:{documentElement:{dataset},querySelectorAll:()=>[...controls,...radios,...footer],addEventListener:(name:string,fn:Function)=>{events[name]=fn;}},window:{dispatchEvent:()=>{},addEventListener:(name:string,fn:Function)=>{windowEvents[name]=fn;}},Event:class{constructor(public type:string){}},matchMedia:()=>media,localStorage:{getItem:()=>{if(blocked)throw Error('blocked');return stored;},setItem:(_key:string,value:string)=>{if(blocked)throw Error('blocked');stored=value;}}});
 return {dataset,controls,radios,footer,events,windowEvents,media,mediaEvents,get stored(){return stored;},choose(value:string){events.change({target:{value,matches:()=>true}});}};
}
describe('Publication appearance',()=>{
 it('defaults to light without overwriting a saved preference',()=>{const a=appearance();expect(a.dataset.theme).toBe('light');expect(a.stored).toBeNull();expect(appearance('dark').dataset.theme).toBe('dark');});
 it('synchronizes selectors and persists explicit choices',()=>{const a=appearance();a.choose('light');expect(a.controls.map(c=>c.value)).toEqual(['light','light']);expect(a.stored).toBe('light');expect(a.dataset.theme).toBe('light');a.choose('invalid');expect(a.stored).toBe('light');});
 it('follows OS appearance only for System',()=>{const a=appearance('system',true);expect(a.dataset.theme).toBe('light');a.media.matches=false;a.mediaEvents.change();expect(a.dataset.theme).toBe('dark');a.choose('light');a.mediaEvents.change();expect(a.dataset.theme).toBe('light');});
 it('syncs drawer radios without overwriting their values when the system theme changes',()=>{
  const a=appearance('system',true);
  const selected=()=>a.radios.filter(r=>r.checked).map(r=>r.value);
  expect(selected()).toEqual(['system']);
  a.media.matches=false;
  a.mediaEvents.change();
  expect(selected()).toEqual(['system']);
  a.choose('light');
  expect(selected()).toEqual(['light']);
  a.choose('dark');
  expect(selected()).toEqual(['dark']);
  expect(a.controls.map(c=>c.value)).toEqual(['dark','dark']);
 });
 it('keeps both segmented controls in sync across preference changes',()=>{
  const a=appearance('dark',true);
  function expectPreference(value:string){
   for(const group of [a.footer,a.radios]){
    expect(group.filter(r=>r.checked).map(r=>r.value)).toEqual([value]);
   }
   expect(a.controls.map(c=>c.value)).toEqual([value,value]);
   expect(a.stored).toBe(value);
  }
  expectPreference('dark');
  a.events.change({target:a.footer.find(r=>r.value==='system')});
  expectPreference('system');
  expect(a.dataset.theme).toBe('light');
  a.media.matches=false;
  a.mediaEvents.change();
  expectPreference('system');
  expect(a.dataset.theme).toBe('dark');
  a.events.change({target:a.radios.find(r=>r.value==='light')});
  expectPreference('light');
  a.choose('dark');
  expectPreference('dark');
 });
 it('keeps both thumbs on System across tabs and OS changes until the preference is cleared',()=>{
  const a=appearance('dark',true);
  const selected=()=>[a.dataset.themePreference,...[a.footer,a.radios].map(group=>group.find(r=>r.checked)?.value)];
  a.windowEvents.storage({key:'phonefuturist-theme',newValue:'system'});
  expect(selected()).toEqual(['system','system','system']);
  expect(a.dataset.theme).toBe('light');
  a.media.matches=false;
  a.mediaEvents.change();
  expect(a.dataset.theme).toBe('dark');
  expect(selected()).toEqual(['system','system','system']);
  a.windowEvents.storage({key:'phonefuturist-theme',newValue:null});
  expect(selected()).toEqual(['light','light','light']);
 });
 it('restores the saved theme and both radio groups on a history cache return',()=>{
  const a=appearance('system',true);
  a.events.DOMContentLoaded();
  a.media.matches=false;
  a.windowEvents.pageshow({persisted:true});
  expect(a.dataset.theme).toBe('dark');
  expect(a.dataset.themePreference).toBe('system');
  for(const group of [a.radios,a.footer]){
   expect(group.filter(r=>r.checked).map(r=>r.value)).toEqual(['system']);
  }
 });
 it('works when local storage is unavailable',()=>{const a=appearance(null,false,true);a.choose('light');expect(a.dataset.theme).toBe('light');expect(a.controls[0].value).toBe('light');});
});
