import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { getSecret } from 'astro:env/server';
import { json, LAB_PROJECT } from '../../../lib/labs/http';
import { sha256Hex } from '../../../lib/labs/app-results';

export const prerender = false;

const KINDS = new Set(['java', 'native', 'anr', 'other']);
const MAX_BODY = 64 * 1024;

function serverKey(e: Record<string, unknown>) {
  for (const name of ['SUPABASE_SECRET_KEY', 'SUPABASE_SERVICE_ROLE_KEY']) {
    const value = e[name];
    if (typeof value === 'string' && (value.startsWith('sb_secret_') || value.split('.').length === 3)) return value;
  }
  return null;
}

const text = (v: unknown, max: number) => (typeof v === 'string' && v.trim() ? v.replace(/\u0000/g, '').trim().slice(0, max) : null);

// Crash report from the PF Labs app, sent when the person taps Send report.
export const POST: APIRoute = async context => {
  const secretKey = serverKey(env as Record<string, unknown>);
  const url = getSecret('SUPABASE_URL');
  if (!secretKey || !url || new URL(url).hostname !== LAB_PROJECT + '.supabase.co') return json({ error: 'Reports are not set up yet.' }, 503);

  const raw = await context.request.text();
  if (raw.length > MAX_BODY) return json({ error: 'Report too large.' }, 413);
  let b: Record<string, unknown>;
  try { b = (JSON.parse(raw) ?? {}) as Record<string, unknown>; } catch { return json({ error: 'Invalid JSON request.' }, 400); }

  const kind = typeof b.kind === 'string' && KINDS.has(b.kind) ? b.kind : 'other';
  const appVersion = text(b.appVersion, 40);
  const trace = text(b.trace, 40000);
  if (!appVersion || !trace) return json({ error: 'Missing report.' }, 400);
  const sdk = typeof b.sdk === 'number' && Number.isInteger(b.sdk) && b.sdk >= 21 && b.sdk <= 99 ? b.sdk : null;

  let ip = context.request.headers.get('cf-connecting-ip');
  if (!ip) { try { ip = context.clientAddress; } catch { ip = 'unknown'; } }
  const day = new Date().toISOString().slice(0, 10);
  const admin = createClient(url, secretKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data, error } = await admin.rpc('report_app_crash', {
    p: {
      kind, app_version: appVersion, sdk: sdk === null ? '' : String(sdk),
      manufacturer: text(b.manufacturer, 60) ?? '', model: text(b.model, 60) ?? '', soc: text(b.soc, 60) ?? '',
      screen: text(b.screen, 60) ?? '', description: text(b.description, 500) ?? '', trace,
      ip_hash: await sha256Hex(`ip:${day}:${ip}`),
    },
  });
  if (error) return json({ error: 'Could not save this report.' }, 400);
  if (data === 'rate_limited') return json({ error: 'Too many reports from this network. Try again in an hour.' }, 429);
  return json({ ok: true }, 201);
};
