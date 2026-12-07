import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { getSecret } from 'astro:env/server';
import { json, smallJson, LAB_PROJECT } from '../../../lib/labs/http';
import { sha256Hex } from '../../../lib/labs/app-results';

export const prerender = false;

const LOCALE = /^[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8}){0,2}$/;

function serverKey(e: Record<string, unknown>) {
  for (const name of ['SUPABASE_SECRET_KEY', 'SUPABASE_SERVICE_ROLE_KEY']) {
    const value = e[name];
    if (typeof value === 'string' && (value.startsWith('sb_secret_') || value.split('.').length === 3)) return value;
  }
  return null;
}

// "Request a language" from the PF Labs app. POST { language, appLanguage?, systemLocale? }.
export const POST: APIRoute = async context => {
  const secretKey = serverKey(env as Record<string, unknown>);
  const url = getSecret('SUPABASE_URL');
  if (!secretKey || !url || new URL(url).hostname !== LAB_PROJECT + '.supabase.co') return json({ error: 'Requests are not set up yet.' }, 503);

  let body: unknown;
  try { body = await smallJson(context.request); } catch { return json({ error: 'Invalid JSON request.' }, 400); }
  const b = (body ?? {}) as Record<string, unknown>;
  const language = typeof b.language === 'string' ? b.language.trim() : '';
  if (language.length < 2 || language.length > 60 || /[<>\p{Cc}]/u.test(language)) return json({ error: 'Enter a language name.' }, 400);
  const locale = (v: unknown) => (typeof v === 'string' && LOCALE.test(v) ? v : null);

  let ip = context.request.headers.get('cf-connecting-ip');
  if (!ip) { try { ip = context.clientAddress; } catch { ip = 'unknown'; } }
  const day = new Date().toISOString().slice(0, 10);
  const admin = createClient(url, secretKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data, error } = await admin.rpc('request_app_language', {
    p: { language, app_language: locale(b.appLanguage), system_locale: locale(b.systemLocale), ip_hash: await sha256Hex(`ip:${day}:${ip}`) },
  });
  if (error) return json({ error: 'Could not save this request.' }, 400);
  if (data === 'rate_limited') return json({ error: 'Too many requests from this network. Try again in an hour.' }, 429);
  return json({ ok: true }, 201);
};
