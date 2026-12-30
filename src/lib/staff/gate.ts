import type { APIContext, MiddlewareNext } from 'astro';
import { serverClient, settings } from '../supabase';
import { OPEN_PAGES, isStaff, staffRoute, type Access } from './site';

const plain = (text: string, status: number) => new Response(text, { status, headers: { 'content-type': 'text/plain; charset=utf-8' } });

/** Everything on staff.phonefuturist.com goes through here: who you are first, then the page. */
export async function staffSite(context: APIContext, next: MiddlewareNext): Promise<Response> {
  return harden(await answer(context, next), context.url);
}

async function answer(context: APIContext, next: MiddlewareNext): Promise<Response> {
  const { url, request, locals } = context;
  locals.supabase = null; locals.user = null; locals.access = null; locals.adAudience = 'unknown';
  const write = !['GET', 'HEAD'].includes(request.method);
  // Only this site's own pages may post to it.
  if (write && request.headers.get('origin') !== url.origin) return plain('Request origin not allowed.', 403);
  const route = staffRoute(url.pathname);
  if (!route) return next('/staff/not-found');
  if ('redirect' in route) return context.redirect(route.redirect + url.search, 302);
  if (!settings()) return plain('Sign-in is not configured yet.', 503);

  const page = 'page' in route ? route : null;
  const open = page ? OPEN_PAGES.has(page.clean) : url.pathname.startsWith('/auth/');
  const go = () => page ? next(page.page + url.search) : next();
  const client = serverClient(context.cookies, request);
  locals.supabase = client;
  if (client && /(?:^|;\s*)sb-[^=;]+-auth-token(?:\.\d+)?=/.test(request.headers.get('cookie') ?? '')) {
    const { data, error } = await client.auth.getUser();
    if (!error && data.user) {
      locals.user = data.user;
      const { data: access, error: accessError } = await client.rpc('foundation_access');
      if (!accessError && access) locals.access = access as Access;
      else if (!open) return plain('Your access could not be checked. Try again in a minute.', 503);
    }
  }
  if (open) return page?.clean === '/sign-in' && locals.user && !write ? context.redirect('/', 303) : go();
  if (!locals.user) return context.redirect('/sign-in' + (url.pathname === '/' ? '' : '?next=' + encodeURIComponent(url.pathname + url.search)), 303);
  const access = locals.access!;
  if (!access.active || !access.verified || !isStaff(access.roles)) return next('/staff/no-access');
  // Two-step sign-in is finished on the account page.
  if (access.mfa_required && access.aal !== 'aal2' && page?.clean !== '/account') return context.redirect('/account', 303);
  return go();
}

function harden(response: Response, url: URL): Response {
  const preview = url.pathname === '/studio/newsletter/preview';
  const h = response.headers;
  h.set('Content-Security-Policy', [h.get('Content-Security-Policy'), `frame-ancestors ${preview ? "'self'" : "'none'"}; object-src 'none'`].filter(Boolean).join('; '));
  h.set('X-Frame-Options', preview ? 'SAMEORIGIN' : 'DENY');
  h.set('X-Content-Type-Options', 'nosniff');
  h.set('X-Robots-Tag', 'noindex, nofollow');
  h.set('Referrer-Policy', 'strict-origin');
  h.set('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');
  h.set('Cache-Control', 'private, no-store');
  if (url.protocol === 'https:') h.set('Strict-Transport-Security', 'max-age=31536000');
  return response;
}
