import fonts from '../../styles/editorial-fonts.css?raw';
import type { APIRoute } from 'astro';
import { safeNext } from '../../lib/security';
import { APP_AUTH_SCHEME } from '../../lib/app-auth';
export const GET: APIRoute = async ({ url, locals, redirect }) => {
  const code = url.searchParams.get('code');
  // From the PF Labs app (Google in a browser tab, or the sign-up confirmation email): hand the
  // code back to the app, which holds the PKCE verifier. A page rather than a bare redirect, so
  // browsers that block jumps into apps still show a button.
  if (url.searchParams.get('app') === '1') {
    const ok = !!code && code.length <= 4096;
    const target = ok ? `${APP_AUTH_SCHEME}?code=${encodeURIComponent(code!)}` : APP_AUTH_SCHEME;
    return new Response(appPage(target, ok), { status: 200, headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store', 'referrer-policy': 'no-referrer' } });
  }
  if (!code || code.length > 4096) return redirect('/login?error=callback', 303);
  if (!locals.supabase) return redirect('/login?error=callback', 303);
  const { error } = await locals.supabase.auth.exchangeCodeForSession(code);
  return redirect(error ? '/login?error=callback' : safeNext(url.searchParams.get('next')), 303);
};

function appPage(target: string, ok: boolean) {
  const title = ok ? 'Back to PF Labs' : 'This link has expired';
  const text = ok ? 'Opening PF Labs to finish signing in.' : 'Open PF Labs and sign in again.';
  const href = target.replace(/&/g, '&amp;').replace(/"/g, '&quot;');
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex"><title>${title}</title>
<style>${fonts}body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0e1215;color:#eef2f5;font:16px/1.5 var(--font-ui)}main{max-width:340px;padding:32px;text-align:center}h1{font-size:24px;margin:0 0 8px}p{color:#9aa7b1;margin:0 0 24px}a{display:block;padding:16px;border-radius:999px;background:#2f80ff;color:#fff;font-weight:600;text-decoration:none}</style></head>
<body><main><h1>${title}</h1><p>${text}</p><a href="${href}">Open PF Labs</a></main>${ok ? `<script>location.replace(${JSON.stringify(target)})</script>` : ''}</body></html>`;
}
