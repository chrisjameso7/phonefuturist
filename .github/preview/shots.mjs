import { chromium } from 'playwright';
const base = process.argv[2];
const pages = [['home','/'],['article','/reports/galaxy-s27-pro-ultra-hands-on-dummy-units-why-are-there-stil'],['article-noimg','/analysis/the-smartphone-camera-war-has-moved-beyond-megapixels'],['newsroom','/articles']];
const browser = await chromium.launch();
for (const [theme] of [['light'],['dark']]) for (const [w,h,tag] of [[1440,1000,'desk'],[390,844,'phone']]) for (const [name,path] of pages) {
  if (!['light-phone-home','light-phone-article','dark-phone-home','light-desk-home'].includes(`${theme}-${tag}-${name}`)) continue;
  const ctx = await browser.newContext({ viewport:{width:w,height:h}, deviceScaleFactor:1 });
  await ctx.addInitScript(t=>{try{localStorage.setItem('phonefuturist-theme',t)}catch{}}, theme);
  const p = await ctx.newPage();
  const errs=[]; p.on('pageerror',e=>errs.push(String(e)));
  const r = await p.goto(base+path,{waitUntil:'networkidle',timeout:45000}).catch(e=>null);
  await p.evaluate(async()=>{for(let y=0;y<document.body.scrollHeight;y+=500){window.scrollTo(0,y);await new Promise(r=>setTimeout(r,60));}window.scrollTo(0,0);});
  await p.waitForTimeout(1200);
  if (tag==='phone' && name==='home') { const s2=await (async()=>{await p.click('.nr-mmenu>summary');await p.waitForTimeout(300);const b=await p.screenshot({type:'jpeg',quality:55});await p.click('.nr-mmenu>summary');return b;})().catch(e=>null); if(s2){console.log(`SHOT-BEGIN ${theme}-phone-menu status=200 errors=`);const b=s2.toString('base64');for(let i=0;i<b.length;i+=120)console.log(b.slice(i,i+120));console.log('SHOT-END');} }
  const buf = await p.screenshot({ fullPage:true, type:'jpeg', quality:55, clip: undefined });
  console.log(`SHOT-BEGIN ${theme}-${tag}-${name} status=${r?.status()} errors=${errs.join('|')}`);
  const b=buf.toString('base64'); for(let i=0;i<b.length;i+=120) console.log(b.slice(i,i+120));
  console.log('SHOT-END');
  await ctx.close();
}
await browser.close();
