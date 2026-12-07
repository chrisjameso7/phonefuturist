import type { APIRoute } from 'astro';
import { safeNext } from '../../lib/security';
import { APP_AUTH_SCHEME } from '../../lib/app-auth';
export const GET: APIRoute = async ({ url, locals, redirect }) => {
  const code = url.searchParams.get('code');
  if (!code || code.length > 4096) return redirect('/login?error=callback', 303);
  // Google sign-in from the PF Labs app: hand the code back to the app, which holds the PKCE verifier.
  if (url.searchParams.get('app') === '1') {
    return new Response(null, { status: 303, headers: { location: `${APP_AUTH_SCHEME}?code=${encodeURIComponent(code)}`, 'cache-control': 'no-store' } });
  }
  if (!locals.supabase) return redirect('/login?error=callback', 303);
  const { error } = await locals.supabase.auth.exchangeCodeForSession(code);
  return redirect(error ? '/login?error=callback' : safeNext(url.searchParams.get('next')), 303);
};
