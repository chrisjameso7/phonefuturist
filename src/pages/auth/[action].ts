import type { APIRoute } from 'astro';
import { boundedForm, validPassword } from '../../lib/security';
import { settings } from '../../lib/supabase';
import { safeReturn } from '../../lib/staff/site';

export const POST: APIRoute = async ({ request, locals, params, redirect }) => {
  const client = locals.supabase; const config = settings(request);
  if (!client || !config) return new Response('Account services unavailable.', { status: 503 });
  const action = params.action;
  try {
    const form = await boundedForm(request);
    const email = (form.get('email') ?? '').trim(); const password = form.get('password') ?? '';
    if (action === 'signout') { const { error } = await client.auth.signOut(); return error ? new Response('Sign-out failed. Please retry.', { status: 503 }) : redirect('/sign-in', 303); }
    if (!email || email.length > 254 || !email.includes('@')) return redirect('/sign-in?error=auth', 303);
    if (action === 'recover') {
      await client.auth.resetPasswordForEmail(email, { redirectTo: `${config.origin}/auth/callback?next=/account/password` });
      return redirect('/sign-in?sent=1', 303);
    }
    if (!validPassword(password)) return redirect('/sign-in?error=auth', 303);
    if (action === 'login') {
      const { error } = await client.auth.signInWithPassword({ email, password });
      return redirect(error ? '/sign-in?error=auth' : safeReturn(form.get('next')), 303);
    }
    return new Response('Not found.', { status: 404 });
  } catch { return new Response('Unable to process this request. Please retry.', { status: 400 }); }
};
