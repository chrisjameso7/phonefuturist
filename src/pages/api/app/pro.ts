import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { json, smallJson } from '../../../lib/labs/http';
import { labAdmin } from '../../../lib/labs/admin';
import { bearer } from '../../../lib/app-auth';
import { settings } from '../../../lib/supabase';
import { sha256Hex, type ServiceAccount } from '../../../lib/labs/app-results';
import { accountHash, checkPlayPurchase, currentPro, needsCheck, planOf, type EntitlementRow, type ProPlan } from '../../../lib/labs/pro';

export const prerender = false;

function serviceAccount(): ServiceAccount | null {
  const raw = (env as Record<string, unknown>).PLAY_INTEGRITY_SERVICE_ACCOUNT;
  if (typeof raw !== 'string') return null;
  try {
    const p = JSON.parse(raw);
    return typeof p.client_email === 'string' && typeof p.private_key === 'string' ? p : null;
  } catch { return null; }
}

async function userId(request: Request): Promise<string | null> {
  const token = bearer(request), config = settings();
  if (!token || !config) return null;
  const { data } = await createClient(config.url, config.key, { auth: { persistSession: false, autoRefreshToken: false } }).auth.getUser(token);
  return data.user?.id ?? null;
}

type Row = EntitlementRow & { id: string; source: string; purchase_ref: string };

// Does this account have Pro? The app asks after signing in, whichever device it was bought on.
export const GET: APIRoute = async ({ request }) => {
  const db = labAdmin();
  if (!db) return json({ error: 'Pro is not set up yet.' }, 503);
  const user = await userId(request);
  if (!user) return json({ error: 'Sign in first.' }, 401);
  const { data, error } = await db.from('app_pro_entitlements').select('id,source,product,active,expires_at,checked_at,purchase_ref').eq('user_id', user).limit(20);
  if (error) return json({ error: 'Could not check Pro.' }, 503);
  const rows = (data ?? []) as Row[], sa = serviceAccount();
  for (const r of rows) {
    if (r.source !== 'play' || !sa || !needsCheck(r)) continue;
    try {
      const p = await checkPlayPurchase(sa, r.product, r.purchase_ref);
      r.active = p?.active ?? false;
      if (p?.expiresAt) r.expires_at = p.expiresAt;
      await db.from('app_pro_entitlements').update({ active: r.active, expires_at: r.expires_at, checked_at: new Date().toISOString() }).eq('id', r.id);
    } catch { console.warn('play_purchase_check_unavailable'); }
  }
  return json(currentPro(rows));
};

// Checks a Google Play purchase and, when signed in, saves it to the account.
export const POST: APIRoute = async ({ request }) => {
  let body: any;
  try { body = await smallJson(request); } catch { return json({ error: 'Invalid JSON request.' }, 400); }
  const plan: ProPlan | null = planOf(body?.productId), token = body?.purchaseToken;
  if (!plan || typeof token !== 'string' || !/^[\w.\-]{8,2048}$/.test(token)) return json({ error: 'Invalid purchase.' }, 400);
  const sa = serviceAccount();
  if (!sa) return json({ error: 'Pro is not set up yet.' }, 503);
  let purchase;
  try { purchase = await checkPlayPurchase(sa, plan, token); }
  catch { console.warn('play_purchase_check_unavailable'); return json({ error: 'Google Play could not be reached.' }, 503); }
  if (!purchase?.active) return json({ valid: false, linked: false });

  const user = await userId(request), db = labAdmin();
  if (!user || !db) return json({ valid: true, linked: false });
  // Bought while signed in to another account: it stays there.
  if (purchase.accountHash && purchase.accountHash !== await accountHash(user)) return json({ valid: true, linked: false });
  const hash = await sha256Hex('play:' + token);
  const { data: owner, error: readError } = await db.from('app_pro_entitlements').select('user_id').eq('purchase_hash', hash).maybeSingle();
  if (readError) return json({ valid: true, linked: false });
  if (owner && owner.user_id !== user) return json({ valid: true, linked: false });
  const row = { user_id: user, source: 'play', product: plan, purchase_hash: hash, purchase_ref: token, active: true, expires_at: purchase.expiresAt, checked_at: new Date().toISOString() };
  // The unique hash settles a race: a second account's insert fails instead of taking the row over.
  const { error } = owner
    ? await db.from('app_pro_entitlements').update(row).eq('purchase_hash', hash).eq('user_id', user)
    : await db.from('app_pro_entitlements').insert(row);
  return json({ valid: true, linked: !error });
};
