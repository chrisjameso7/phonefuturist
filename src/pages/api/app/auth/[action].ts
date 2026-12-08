import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { settings } from '../../../../lib/supabase';
import { json, smallJson } from '../../../../lib/labs/http';
import { bearer, credentials, sessionJson, validChallenge, validVerifier } from '../../../../lib/app-auth';
import { validPassword } from '../../../../lib/security';

export const prerender = false;

function client(token?: string) {
  const config = settings();
  if (!config) return null;
  return {
    config,
    supabase: createClient(config.url, config.key, {
      auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
      global: token ? { headers: { authorization: 'Bearer ' + token } } : undefined,
    }),
  };
}

const MESSAGES: Record<string, string> = {
  invalid_credentials: 'Email or password is wrong.',
  email_not_confirmed: 'Confirm your email first. Check your inbox for the link.',
  user_already_exists: 'An account with this email already exists. Sign in instead.',
  over_request_rate_limit: 'Too many attempts. Wait a minute and try again.',
  over_email_send_rate_limit: 'Too many emails sent. Wait a few minutes and try again.',
  weak_password: 'Choose a stronger password.',
};
const authError = (e: { code?: string } | null, fallback: string) => json({ error: (e?.code && MESSAGES[e.code]) || fallback }, 400);

/**
 * Google OAuth web client of the PhoneFuturist Google Cloud project (public: Google shows it at
 * every sign-in). It's also the client set on Supabase's Google provider. GOOGLE_WEB_CLIENT_ID
 * on the Worker overrides it.
 */
const GOOGLE_WEB_CLIENT_ID = '1068958245853-3plr4islsoh5h119oallrreeqr3e808k.apps.googleusercontent.com';
function googleClientId(): string | null {
  const v = (env as Record<string, unknown>).GOOGLE_WEB_CLIENT_ID ?? GOOGLE_WEB_CLIENT_ID;
  return typeof v === 'string' && /^[0-9a-z-]+\.apps\.googleusercontent\.com$/.test(v) ? v : null;
}

// GET config: what the app needs before signing in. GET google: Google in a browser tab with the app's PKCE challenge.
export const GET: APIRoute = async ({ params, url }) => {
  if (params.action === 'config') {
    return new Response(JSON.stringify({ googleClientId: googleClientId() }), { headers: { 'content-type': 'application/json', 'cache-control': 'public, max-age=300' } });
  }
  if (params.action !== 'google') return json({ error: 'Not found.' }, 404);
  const c = client();
  if (!c) return json({ error: 'Account services unavailable.' }, 503);
  const challenge = url.searchParams.get('challenge');
  if (!validChallenge(challenge)) return json({ error: 'Invalid request.' }, 400);
  const authorize = new URL('/auth/v1/authorize', c.config.url);
  authorize.searchParams.set('provider', 'google');
  authorize.searchParams.set('redirect_to', `${c.config.origin}/auth/callback?app=1`);
  authorize.searchParams.set('code_challenge', challenge!);
  authorize.searchParams.set('code_challenge_method', 's256');
  return new Response(null, { status: 303, headers: { location: authorize.toString(), 'cache-control': 'no-store' } });
};

export const POST: APIRoute = async ({ params, request }) => {
  const action = params.action;
  let body: Record<string, unknown> = {};
  if (action !== 'signout' && action !== 'delete') {
    try { body = await smallJson(request); } catch { return json({ error: 'Invalid request.' }, 400); }
  }

  if (action === 'signin' || action === 'signup') {
    const c = client();
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    const creds = credentials(body);
    if (typeof creds === 'string') return json({ error: creds }, 400);
    if (action === 'signin') {
      const { data, error } = await c.supabase.auth.signInWithPassword(creds);
      const session = data.session && sessionJson(data.session);
      return session ? json({ session }) : authError(error, 'Email or password is wrong.');
    }
    // With the app's PKCE challenge, the confirmation email comes back to the app (see /auth/callback?app=1).
    const challenge = typeof body.challenge === 'string' ? body.challenge : null;
    if (validChallenge(challenge)) {
      const signup = new URL('/auth/v1/signup', c.config.url);
      signup.searchParams.set('redirect_to', `${c.config.origin}/auth/callback?app=1`);
      const res = await fetch(signup, {
        method: 'POST',
        headers: { apikey: c.config.key, 'content-type': 'application/json' },
        body: JSON.stringify({ ...creds, code_challenge: challenge, code_challenge_method: 's256' }),
      });
      const out = await res.json().catch(() => ({})) as Record<string, unknown>;
      if (!res.ok) return authError({ code: (out.error_code ?? out.code) as string | undefined }, 'Could not create the account. Try again later.');
      const session = typeof out.access_token === 'string' ? sessionJson(out as never) : null;
      return json(session ? { session } : { confirmEmail: true }, 201);
    }
    const { data, error } = await c.supabase.auth.signUp({ ...creds, options: { emailRedirectTo: `${c.config.origin}/auth/callback` } });
    if (error) return authError(error, 'Could not create the account. Try again later.');
    const session = data.session && sessionJson(data.session);
    return json(session ? { session } : { confirmEmail: true }, 201);
  }

  if (action === 'refresh') {
    const c = client();
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    const token = body.refreshToken;
    if (typeof token !== 'string' || token.length < 10 || token.length > 512) return json({ error: 'Invalid request.' }, 400);
    const { data, error } = await c.supabase.auth.refreshSession({ refresh_token: token });
    const session = data.session && sessionJson(data.session);
    return session ? json({ session }) : json({ error: 'Signed out.', code: error?.code ?? 'refresh_failed' }, 401);
  }

  if (action === 'recover') {
    const c = client();
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    const email = typeof body.email === 'string' ? body.email.trim() : '';
    if (!email || email.length > 254 || !email.includes('@')) return json({ error: 'Enter a valid email address.' }, 400);
    await c.supabase.auth.resetPasswordForEmail(email, { redirectTo: `${c.config.origin}/auth/reset` });
    // Same answer whether or not the account exists.
    return json({ ok: true });
  }

  // New password from the reset page (/auth/reset), using the token from the email link.
  if (action === 'password') {
    const c = client();
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    const token = body.accessToken, password = body.password;
    if (typeof token !== 'string' || token.length < 20 || token.length > 4096) return json({ error: 'This reset link is invalid. Request a new one from the app.' }, 400);
    if (typeof password !== 'string' || !validPassword(password)) return json({ error: 'Use a password with 8 to 128 characters.' }, 400);
    const res = await fetch(new URL('/auth/v1/user', c.config.url), {
      method: 'PUT',
      headers: { apikey: c.config.key, authorization: 'Bearer ' + token, 'content-type': 'application/json' },
      body: JSON.stringify({ password }),
    });
    if (res.ok) return json({ ok: true });
    const err = await res.json().catch(() => ({})) as { error_code?: string; code?: string };
    const code = err.error_code ?? err.code;
    if (res.status === 401 || res.status === 403 || code === 'bad_jwt' || code === 'session_not_found') return json({ error: 'This reset link has expired. Request a new one from the app.' }, 400);
    if (code === 'same_password') return json({ error: 'Choose a password different from your old one.' }, 400);
    if (code === 'weak_password') return json({ error: 'Choose a stronger password.' }, 400);
    return json({ error: 'Could not change the password. Try again.' }, 400);
  }

  // Google inside the app: an ID token from Android's account picker, with the nonce the app made.
  if (action === 'idtoken') {
    const c = client();
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    const idToken = body.idToken, nonce = body.nonce;
    if (typeof idToken !== 'string' || idToken.length < 100 || idToken.length > 4096 || typeof nonce !== 'string' || !/^[0-9a-f]{64}$/.test(nonce)) {
      return json({ error: 'Invalid request.' }, 400);
    }
    const res = await fetch(new URL('/auth/v1/token?grant_type=id_token', c.config.url), {
      method: 'POST',
      headers: { apikey: c.config.key, 'content-type': 'application/json' },
      body: JSON.stringify({ provider: 'google', id_token: idToken, nonce }),
    });
    const out = await res.json().catch(() => ({})) as Record<string, unknown>;
    const session = res.ok ? sessionJson(out as never) : null;
    if (session) return json({ session });
    // Supabase's reason (for example an audience or nonce mismatch) helps fix setup problems.
    const reason = String(out.msg ?? out.error_description ?? out.error ?? res.status).slice(0, 160);
    return json({ error: `Google sign-in did not finish (${reason}). Try again.` }, 400);
  }

  if (action === 'exchange') {
    const c = client();
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    const code = body.code;
    if (typeof code !== 'string' || code.length < 10 || code.length > 4096 || !validVerifier(body.verifier)) return json({ error: 'Invalid request.' }, 400);
    const res = await fetch(new URL('/auth/v1/token?grant_type=pkce', c.config.url), {
      method: 'POST',
      headers: { apikey: c.config.key, 'content-type': 'application/json' },
      body: JSON.stringify({ auth_code: code, code_verifier: body.verifier }),
    });
    const session = res.ok ? sessionJson(await res.json()) : null;
    return session ? json({ session }) : json({ error: 'Google sign-in did not finish. Try again.' }, 400);
  }

  if (action === 'signout' || action === 'delete') {
    const token = bearer(request);
    const c = client(token ?? undefined);
    if (!c) return json({ error: 'Account services unavailable.' }, 503);
    if (!token) return json({ error: 'Signed out.' }, 401);
    if (action === 'signout') {
      await fetch(new URL('/auth/v1/logout', c.config.url), { method: 'POST', headers: { apikey: c.config.key, authorization: 'Bearer ' + token } });
      return json({ ok: true });
    }
    const { data, error } = await c.supabase.rpc('delete_my_account');
    if (error) return json({ error: 'Could not delete the account. Try again later.' }, 503);
    if (data === 'deleted') return json({ ok: true });
    if (data === 'staff' || data === 'has_content') return json({ error: 'This account has PhoneFuturist staff access or published work. Email contact@phonefuturist.com to close it.' }, 409);
    return json({ error: 'Signed out.' }, 401);
  }

  return json({ error: 'Not found.' }, 404);
};
