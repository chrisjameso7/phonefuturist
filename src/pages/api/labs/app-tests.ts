import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { getSecret } from 'astro:env/server';
import { labClient, json, smallJson, LAB_PROJECT } from '../../../lib/labs/http';
import { settings } from '../../../lib/supabase';
import { bearer } from '../../../lib/app-auth';
import { APP_FORM_FACTORS, decodeIntegrityToken, judgeVerdict, sha256Hex, type AppFormFactor, type Integrity, type ServiceAccount } from '../../../lib/labs/app-results';
import { APP_TESTS, APP_TEST_IDS, boardScores, parseTestSubmission, testDeviceKey, testNonce, type AppTest } from '../../../lib/labs/app-tests';

export const prerender = false;

// Same configuration as /api/labs/app-results (PF Bench).
function secrets() {
  const e = env as Record<string, unknown>;
  let secretKey: string | null = null;
  for (const name of ['SUPABASE_SECRET_KEY', 'SUPABASE_SERVICE_ROLE_KEY']) {
    const value = e[name];
    if (typeof value === 'string' && (value.startsWith('sb_secret_') || value.split('.').length === 3)) { secretKey = value; break; }
  }
  let sa: ServiceAccount | null = null;
  if (typeof e.PLAY_INTEGRITY_SERVICE_ACCOUNT === 'string') {
    try {
      const parsed = JSON.parse(e.PLAY_INTEGRITY_SERVICE_ACCOUNT);
      if (typeof parsed.client_email === 'string' && typeof parsed.private_key === 'string') sa = parsed;
    } catch { sa = null; }
  }
  return { secretKey, serviceAccount: sa, requireVerified: e.PLAY_INTEGRITY_REQUIRED === 'true' };
}

// Public board for PF Bench real work, PF Volume or PF Camera: GET ?test=full|volume|camera&form=phone
export const GET: APIRoute = async context => {
  const client = labClient(context);
  if (!client) return json({ error: 'Labs storage unavailable.' }, 503);
  const test = (context.url.searchParams.get('test') ?? 'full') as AppTest;
  const form = (context.url.searchParams.get('form') ?? 'phone') as AppFormFactor;
  if (!APP_TEST_IDS.includes(test)) return json({ error: 'Unknown test.' }, 400);
  if (!APP_FORM_FACTORS.includes(form)) return json({ error: 'Unknown device type.' }, 400);
  const version = APP_TESTS[test].version;
  const { data, error } = await client.rpc('app_test_board', {
    p_test: test, p_version: version, p_form_factor: form, p_include_unverified: !secrets().requireVerified,
  });
  if (error) return json({ error: 'Leaderboard unavailable.' }, 503);
  return new Response(JSON.stringify({ test, version, form, results: data ?? [] }), {
    headers: { 'content-type': 'application/json', 'cache-control': 'public, max-age=60' },
  });
};

export const POST: APIRoute = async context => {
  const { secretKey, serviceAccount } = secrets();
  const url = getSecret('SUPABASE_URL');
  if (!secretKey || !url || new URL(url).hostname !== LAB_PROJECT + '.supabase.co') return json({ error: 'Posting is not set up yet.' }, 503);

  let body: unknown;
  try { body = await smallJson(context.request, 32_768); } catch { return json({ error: 'Invalid JSON request.' }, 400); }
  const s = parseTestSubmission(body);
  if (typeof s === 'string') return json({ error: s }, 400);
  const key = testDeviceKey(s);
  if (key.length < 2) return json({ error: 'Missing device name.' }, 400);

  let integrity: Integrity = 'unverified';
  if (serviceAccount) {
    if (!s.integrityToken) integrity = 'failed';
    else {
      try { integrity = judgeVerdict(await decodeIntegrityToken(serviceAccount, s.integrityToken), await testNonce(s)); }
      catch { console.warn('play_integrity_unavailable'); integrity = 'unverified'; }
    }
  }

  let userId: string | null = null;
  const token = bearer(context.request);
  const config = settings();
  if (token && config) {
    const pub = createClient(config.url, config.key, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data } = await pub.auth.getUser(token);
    userId = data.user?.id ?? null;
  }

  let ip = context.request.headers.get('cf-connecting-ip');
  if (!ip) { try { ip = context.clientAddress; } catch { ip = 'unknown'; } }
  const day = new Date().toISOString().slice(0, 10);
  const { a, b } = boardScores(s);
  const admin = createClient(url, secretKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data, error } = await admin.rpc('post_app_test', {
    p: {
      install_hash: await sha256Hex('install:' + s.installId), test: s.test, test_version: APP_TESTS[s.test].version,
      device_key: key, device_label: s.device, model_code: s.modelCode, chip: s.chip, form_factor: s.formFactor,
      score_a: a, score_b: b, scores: s.scores, complete: s.complete, charging: s.charging, integrity, user_id: userId,
      ip_hash: await sha256Hex(`ip:${day}:${ip}`),
    },
  });
  if (error) return json({ error: 'Could not save this result.' }, 400);
  if (data === 'rate_limited') return json({ error: 'Too many posts from this network. Try again in an hour.' }, 429);
  const reason = s.charging ? "Runs on a charger don't count on the leaderboard."
    : !s.complete ? 'Some tests were missing, so this run won’t count.'
    : integrity === 'failed' ? "Google Play couldn't confirm this is the Play Store app on a genuine phone." : null;
  return json({ ok: true, integrity, counted: reason === null, reason }, 201);
};
