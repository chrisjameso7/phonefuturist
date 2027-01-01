import { pageCache } from './lib/page-cache';
import { defineMiddleware } from 'astro:middleware';
import { settings } from './lib/supabase';
import { validOrigin,corsHeaders } from './lib/security';
import { PFLABS_HOST, PFLABS_ROOT, movedToPflabs, pflabsRoute } from './lib/labs/site';
import { removedPage } from './lib/removed';
import { staffSite } from './lib/staff/gate';
import { isStaffHost } from './lib/staff/site';

function pflabsHeaders(response: Response) {
  const csp = response.headers.get('Content-Security-Policy');
  response.headers.set('Content-Security-Policy', [csp, "frame-ancestors 'none'; object-src 'none'"].filter(Boolean).join('; '));
  response.headers.set('X-Content-Type-Options', 'nosniff');
  response.headers.set('X-Frame-Options', 'DENY');
  response.headers.set('Referrer-Policy', 'strict-origin');
  response.headers.set('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');
  response.headers.set('Strict-Transport-Security', 'max-age=31536000');
  if (!response.headers.has('cache-control')) response.headers.set('Cache-Control', response.status === 200 ? 'public, max-age=60' : 'no-store');
  return response;
}

export const onRequest = defineMiddleware(async (context, next) => {
  const path = context.url.pathname;
  // Photos are public, carry no identity and set their own year-long caching.
  if (path.startsWith('/media/') && ['GET', 'HEAD'].includes(context.request.method)) return next();
  // pflabs.phonefuturist.com: public product pages only. No accounts, cookies or ads there.
  if (context.url.hostname === PFLABS_HOST && !path.startsWith('/_')) {
    context.locals.supabase = null; context.locals.user = null; context.locals.access = null;
    if (!['GET', 'HEAD'].includes(context.request.method)) return new Response('Not found.', { status: 404 });
    const to = pflabsRoute(path);
    if ('redirect' in to) return context.redirect(to.redirect + context.url.search, 302);
    return pflabsHeaders(await next(to.page + context.url.search));
  }
  if (isStaffHost(context.url.hostname) && !path.startsWith('/_')) return staffSite(context, next);
  const moved = movedToPflabs(path);
  // Local previews have no second address, so the pages stay reachable there.
  if (moved && ['GET', 'HEAD'].includes(context.request.method)) {
    if (!['localhost', '127.0.0.1'].includes(context.url.hostname)) return context.redirect(moved + context.url.search, 301);
    if (path.startsWith(PFLABS_ROOT)) {
      context.locals.supabase = null; context.locals.user = null; context.locals.access = null;
      return pflabsHeaders(await next());
    }
  }
  // Server-to-server webhook: verified by its own signature, never sent with a browser Origin.
  // The PF Labs app sends no browser Origin. Its endpoints use bearer tokens, never cookies, and check Play Integrity where it matters.
  const signedWebhook = path === '/api/inbound-email' || path === '/api/labs/app-results' || path === '/api/labs/app-tests' || path.startsWith('/api/app/');
  // Readers never sign in here, so no request carries an identity.
  context.locals.supabase = null; context.locals.user = null; context.locals.access = null; context.locals.adAudience = 'free';
  const read = ['GET', 'HEAD'].includes(context.request.method);
  const gone = path.startsWith('/staff') ? { hidden: true } as const : removedPage(path);
  let response: Response;
  const config = settings();
  const origin=context.request.headers.get('origin');
  if(context.request.method==='OPTIONS'){
    if(!config||!validOrigin(origin,config.origin,config.allowedOrigins))response=new Response('Request origin not allowed.',{status:403});
    else{
      const requested=(context.request.headers.get('access-control-request-headers')??'').split(',').map(h=>h.trim().toLowerCase()).filter(Boolean);
      const supported=['content-type','accept','authorization','x-requested-with'];
      if(requested.some(h=>!supported.includes(h)))response=new Response('Request headers not allowed.',{status:403});
      else response=new Response(null,{status:204,headers:{'Access-Control-Allow-Methods':'GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS','Access-Control-Allow-Headers':supported.join(', '),'Access-Control-Max-Age':'600'}});
    }
  } else if (!signedWebhook && !['GET', 'HEAD'].includes(context.request.method) && (!config || !validOrigin(origin, config.origin,config.allowedOrigins))) {
    response = new Response('Request origin not allowed.', { status: 403 });
  } else if (gone && !read) response = new Response('Not found.', { status: 404 });
  else if (gone && 'redirect' in gone) response = context.redirect(gone.redirect, 301);
  else if (gone) response = await next('moved' in gone ? '/moved' : '/404');
  else response = await next();
  // Drop sessions left over from when the site had sign-in.
  for (const name of new Set((context.request.headers.get('cookie') ?? '').match(/(?<=^|;\s*)sb-[^=;\s]+(?==)/g) ?? []))
    response.headers.append('Set-Cookie', `${name}=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax`);
  if(config)for(const [name,value]of corsHeaders(origin,config.origin,config.allowedOrigins)) {if(name==='vary')response.headers.append('Vary',value);else response.headers.set(name,value);}
  response.headers.set('X-Content-Type-Options', 'nosniff');
  // Preserve Origin on native form POSTs; no-referrer can turn it into null.
  // Send only the origin to HTTPS destinations, never callback paths or codes.
  response.headers.set('Referrer-Policy', 'strict-origin');
  response.headers.set('X-Frame-Options', 'DENY');
  response.headers.set('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');
  // Preserve Astro's generated script/style policy (Astro may emit it as a header).
  const contentPolicy=response.headers.get('Content-Security-Policy');
  response.headers.set('Content-Security-Policy', [contentPolicy,"frame-ancestors 'none'; object-src 'none'"].filter(Boolean).join('; '));
  response.headers.set('Cache-Control', pageCache(context.request, response, path));
  response.headers.append('Vary', 'Cookie');
  if (context.url.protocol === 'https:') response.headers.set('Strict-Transport-Security', 'max-age=31536000');
  return response;
});
