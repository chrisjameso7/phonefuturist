import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { getSecret } from 'astro:env/server';
import { json, smallJson, LAB_PROJECT } from '../../../lib/labs/http';
import { decodeIntegrityToken, judgeVerdict, sha256Hex, type Integrity, type ServiceAccount } from '../../../lib/labs/app-results';
import { parsePassportSubmission, passportNonce, randomId } from '../../../lib/labs/passport';

export const prerender = false;

function secrets() {
  const e = env as Record<string, unknown>;
  let secretKey: string | null = null;
  for (const name of ['SUPABASE_SECRET_KEY', 'SUPABASE_SERVICE_ROLE_KEY']) {
    const v = e[name];
    if (typeof v === 'string' && (v.startsWith('sb_secret_') || v.split('.').length === 3)) { secretKey = v; break; }
  }
  let sa: ServiceAccount | null = null;
  if (typeof e.PLAY_INTEGRITY_SERVICE_ACCOUNT === 'string') {
    try {
      const p = JSON.parse(e.PLAY_INTEGRITY_SERVICE_ACCOUNT);
      if (typeof p.client_email === 'string' && typeof p.private_key === 'string') sa = p;
    } catch { sa = null; }
  }
  return { secretKey, serviceAccount: sa };
}

function admin() {
  const { secretKey } = secrets();
  const url = getSecret('SUPABASE_URL');
  if (!secretKey || !url || new URL(url).hostname !== LAB_PROJECT + '.supabase.co') return null;
  return createClient(url, secretKey, { auth: { persistSession: false, autoRefreshToken: false } });
}

// Takes a shared report down. Needs the key the app got when it shared.
async function remove(db: NonNullable<ReturnType<typeof admin>>, body: any) {
  if (typeof body?.id !== 'string' || !/^[A-Za-z0-9]{10}$/.test(body.id) || typeof body?.deleteKey !== 'string' || body.deleteKey.length !== 24) return json({ error: 'Invalid request.' }, 400);
  const { data, error } = await db.rpc('delete_app_passport', { p_id: body.id, p_delete_hash: await sha256Hex('passport-delete:' + body.deleteKey) });
  if (error) return json({ error: 'Could not remove this report.' }, 400);
  return json({ ok: true, removed: data === true });
}

// Shares a Device Passport report (or removes one with action "remove"). Returns its public link and a key that can delete it.
export const POST: APIRoute = async context => {
  const db = admin();
  if (!db) return json({ error: 'Sharing is not set up yet.' }, 503);
  let body: unknown;
  try { body = await smallJson(context.request, 32_768); } catch { return json({ error: 'Invalid JSON request.' }, 400); }
  if ((body as { action?: unknown })?.action === 'remove') return remove(db, body);
  const s = parsePassportSubmission(body);
  if (typeof s === 'string') return json({ error: s }, 400);

  const { serviceAccount } = secrets();
  let integrity: Integrity = 'unverified';
  if (serviceAccount) {
    if (!s.integrityToken) integrity = 'failed';
    else {
      try { integrity = judgeVerdict(await decodeIntegrityToken(serviceAccount, s.integrityToken), await passportNonce(s)); }
      catch { console.warn('play_integrity_unavailable'); integrity = 'unverified'; }
    }
  }

  let ip = context.request.headers.get('cf-connecting-ip');
  if (!ip) { try { ip = context.clientAddress; } catch { ip = 'unknown'; } }
  const day = new Date().toISOString().slice(0, 10);
  const id = randomId();
  const deleteKey = randomId(24);
  const d = s.parsed.device;
  const { data, error } = await db.rpc('post_app_passport', {
    p: {
      id, integrity,
      install_hash: await sha256Hex('install:' + s.installId),
      device_label: `${d.maker} ${d.model}`.slice(0, 120),
      report: s.parsed,
      delete_hash: await sha256Hex('passport-delete:' + deleteKey),
      ip_hash: await sha256Hex(`ip:${day}:${ip}`),
    },
  });
  if (error) return json({ error: 'Could not save this report.' }, 400);
  if (data === 'rate_limited') return json({ error: 'Too many reports from this network. Try again in an hour.' }, 429);
  const site = new URL(context.request.url).origin;
  return json({ ok: true, id, integrity, url: `${site}/labs/passport/${id}`, deleteKey }, 201);
};

