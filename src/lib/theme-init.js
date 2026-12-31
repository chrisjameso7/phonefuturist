/* Password reset links land wherever Supabase sends them (the homepage if the redirect isn't
   allowed yet). Their token is in the #fragment, which only the browser sees: hand it to the reset page. */
(() => {
 if(typeof location==="undefined")return;
 const h=location.hash;
 if(location.pathname!=='/auth/reset'&&(/[#&]type=recovery(&|$)/.test(h)||/[#&]error_code=otp_expired/.test(h)))location.replace('/auth/reset'+h);
})();
/* Resolve appearance before first paint and keep the theme controls in sync. */
(() => {
 const root=document.documentElement,key='phonefuturist-theme';
 const valid=value=>['dark','light','system'].includes(value);
 let preference='light';
 try {const saved=localStorage.getItem(key);if(valid(saved))preference=saved;} catch {}
 const media=typeof matchMedia==='function'?matchMedia('(prefers-color-scheme: light)'):null;
 function apply() {
  root.dataset.themePreference=preference;
  root.dataset.theme=preference==='system'?(media?.matches?'light':'dark'):preference;
  document.querySelectorAll('[data-appearance]').forEach(control=>{
   if(control.type==='radio')control.checked=control.value===preference;
   else control.value=preference;
  });
  window.dispatchEvent(new Event('pf:theme-change'));
 }
 apply();
 // Limit the boot entrance to direct loads and reloads.
 const navigation=window.performance?.getEntriesByType('navigation')[0];
 if(navigation?.type==='reload'||(navigation?.type==='navigate'&&!document.referrer))root.dataset.boot='';
 window.addEventListener('pagereveal',event=>{if(event.viewTransition)delete root.dataset.boot;});
 document.addEventListener('astro:after-swap',apply);
 document.addEventListener('DOMContentLoaded',apply,{once:true});
 // A history restore can bring back an older document and its old radio values.
 window.addEventListener('pageshow',event=>{
  if(!event.persisted)return;
  try {const saved=localStorage.getItem(key);preference=valid(saved)?saved:'light';} catch {}
  apply();
 });
 document.addEventListener('change',event=>{
  const control=event.target;
  if(!control?.matches?.('[data-appearance]')||!valid(control.value))return;
  preference=control.value;
  try {localStorage.setItem(key,preference);} catch {}
  apply();
 });
 media?.addEventListener('change',()=>{if(preference==='system')apply();});
 window.addEventListener('storage',event=>{if(event.key===key){preference=valid(event.newValue)?event.newValue:'light';apply();}});
})();
