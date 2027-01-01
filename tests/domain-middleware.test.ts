import {describe,it,expect,vi} from 'vitest';
const mocks=vi.hoisted(()=>({client:vi.fn(),settings:vi.fn(()=>({url:'https://fixture.supabase.co',key:'sb_publishable_fixture',origin:'https://phonefuturist-dev.phonefuturist.workers.dev',allowedOrigins:[]}))}));
vi.mock('astro:middleware',()=>({defineMiddleware:(handler:unknown)=>handler}));
vi.mock('../src/lib/supabase',()=>({settings:mocks.settings,serverClient:mocks.client}));
import {onRequest} from '../src/middleware';
async function run(method:string,origin:string|null,preflight?:string,cookie?:string,address='https://www.phonefuturist.com/api/newsletter'){
 const headers=new Headers();if(origin!==null)headers.set('Origin',origin);if(preflight)headers.set('Access-Control-Request-Headers',preflight);
 if(cookie)headers.set('Cookie',cookie);
 const request=new Request(address,{method,headers});
 const next=vi.fn(async()=>new Response('Route reached',{status:200,headers:{'Content-Security-Policy':"script-src 'self'; style-src 'self'"}}));const locals:any={};
 const response=await (onRequest as any)({request,url:new URL(request.url),cookies:{},locals,redirect:(location:string,status=302)=>new Response(null,{status,headers:{location}})},next);return {response,next,locals};
}
describe('deployed request guard and CORS',()=>{
 it('passes form POSTs from www and apex with exact credentialed CORS',async()=>{
  for(const origin of ['https://phonefuturist.com','https://www.phonefuturist.com']){const {response,next}=await run('POST',origin);expect(next).toHaveBeenCalled();expect(response.status).toBe(200);expect(response.headers.get('Access-Control-Allow-Origin')).toBe(origin);expect(response.headers.get('Access-Control-Allow-Credentials')).toBe('true');expect(response.headers.get('Vary')).toContain('Origin');expect(response.headers.get('Content-Security-Policy')).toContain("script-src 'self'");}
 });
 it('rejects hostile and missing origins without echoing CORS',async()=>{
  for(const origin of [null,'null','https://phonefuturist.com.evil.test']){const {response,next}=await run('POST',origin);expect(response.status).toBe(403);expect(next).not.toHaveBeenCalled();expect(response.headers.has('Access-Control-Allow-Origin')).toBe(false);}
 });
 it('handles valid preflight and rejects arbitrary request headers',async()=>{
  const {response,next}=await run('OPTIONS','https://www.phonefuturist.com','content-type');expect(response.status).toBe(204);expect(next).not.toHaveBeenCalled();expect(response.headers.get('Access-Control-Allow-Methods')).toContain('POST');
  expect((await run('OPTIONS','https://www.phonefuturist.com','x-untrusted')).response.status).toBe(403);
 });
});

describe('accounts, Community and the Studio are off the public site',()=>{
 const get=(path:string,cookie?:string)=>run('GET',null,undefined,cookie,'https://phonefuturist.com'+path);
 it('says the Studio has moved',async()=>{
  for(const path of ['/studio','/studio/articles/x','/login','/account','/account/security','/auth/google']){const {next}=await get(path);expect(next).toHaveBeenCalledWith('/moved');}
 });
 it('keeps what the PF Labs app and Google Play link to',async()=>{
  for(const path of ['/account/delete','/auth/reset','/auth/callback?app=1&code=abc']){const {next}=await get(path);expect(next).toHaveBeenCalledWith();}
 });
 it('sends Community pages to a live page',async()=>{
  expect((await get('/interactive-leaks/explore')).response.headers.get('location')).toBe('/interactive-leaks');
  expect((await get('/creator/someone')).response.headers.get('location')).toBe('/');
 });
 it('never serves staff pages, and refuses writes to the old addresses',async()=>{
  expect((await get('/staff/access')).next).toHaveBeenCalledWith('/404');
  expect((await run('POST','https://phonefuturist.com',undefined,undefined,'https://phonefuturist.com/studio/api')).response.status).toBe(404);
 });
 it('ignores and clears an old session',async()=>{
  const {response,locals}=await get('/','a=1; sb-x-auth-token.0=s; sb-x-auth-token.1=t');
  expect(locals.user).toBeNull();expect(mocks.client).not.toHaveBeenCalled();expect(response.headers.getSetCookie()).toHaveLength(2);
 });
});
it('lets photos keep their own caching on every address',async()=>{
 for(const host of ['phonefuturist.com','staff.phonefuturist.com'])expect((await run('GET',null,undefined,undefined,`https://${host}/media/card/article-media/a.png`)).response.headers.has('Cache-Control')).toBe(false);
});
