import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { getSecret } from 'astro:env/server';
import { labClient, json, smallJson, LAB_PROJECT } from '../../../lib/labs/http';
import { settings } from '../../../lib/supabase';
import { bearer } from '../../../lib/app-auth';
import {
  APP_BENCHMARK_VERSION, APP_FORM_FACTORS, decodeIntegrityToken, expectedNonce, judgeVerdict, parseSubmission, sha256Hex, submissionKey,
  type AppFormFactor, type Integrity, type ServiceAccount,
} from '../../../lib/labs/app-results';

export const prerender = false;

// Accepts the new Supabase secret key or a legacy service_role key, under either common name.
function serverKey(e: Record<string, unknown>) {
  for (const name of ['SUPABASE_SECRET_KEY', 'SUPABASE_SERVICE_ROLE_KEY']) {
    const value = e[name];
    if (typeof value === 'string' && (value.startsWith('sb_secret_') || value.split('.').length === 3)) return value;
  }
  return null;
}

function secrets() {
  const e = env as Record<string, unknown>;
  let sa: ServiceAccount | null = null;
  if (typeof e.PLAY_INTEGRITY_SERVICE_ACCOUNT === 'string') {
    try {
      const parsed = JSON.parse(e.PLAY_INTEGRITY_SERVICE_ACCOUNT);
      if (typeof parsed.client_email === 'string' && typeof parsed.private_key === 'string') sa = parsed;
    } catch { sa = null; }
  }
  return {
    secretKey: serverKey(e),
    serviceAccount: sa,
    // Until Play Integrity is set up, unverified results show on the board. Set to "true" to show only verified ones.
    requireVerified: e.PLAY_INTEGRITY_REQUIRED === 'true',
  };
}

// Public board: medians per model.
export const GET: APIRoute = async context => {
  const client = labClient(context);
  if (!client) return json({ error: 'Labs storage unavailable.' }, 503);
  const form = (context.url.searchParams.get('form') ?? 'phone') as AppFormFactor;
  if (!APP_FORM_FACTORS.includes(form)) return json({ error: 'Unknown device type.' }, 400);
  const { data, error } = await client.rpc('app_benchmark_board', {
    p_version: APP_BENCHMARK_VERSION, p_form_factor: form, p_include_unverified: !secrets().requireVerified,
  });
  if (error) return json({ error: 'Leaderboard unavailable.' }, 503);
  return new Response(JSON.stringify({ version: APP_BENCHMARK_VERSION, form, results: data ?? [] }), {
    headers: { 'content-type': 'application/json', 'cache-control': 'public, max-age=60' },
  });
};

// Posts from the PF Labs app. No account; checked by Play Integrity when configured.
export const POST: APIRoute = async context => {
  const { secretKey, serviceAccount } = secrets();
  const url = getSecret('SUPABASE_URL');
  if (!secretKey || !url || new URL(url).hostname !== LAB_PROJECT + '.supabase.co') return json({ error: 'Posting is not set up yet.' }, 503);

  let body: unknown;
  try { body = await smallJson(context.request, 32_768); } catch { return json({ error: 'Invalid JSON request.' }, 400); }
  const s = parseSubmission(body);
  if (typeof s === 'string') return json({ error: s }, 400);
  const key = submissionKey(s);
  if (key.length < 2) return json({ error: 'Missing device name.' }, 400);

  let integrity: Integrity = 'unverified';
  if (serviceAccount) {
    if (!s.integrityToken) integrity = 'failed';
    else {
      try {
        integrity = judgeVerdict(await decodeIntegrityToken(serviceAccount, s.integrityToken), await expectedNonce(s));
      } catch {
        console.warn('play_integrity_unavailable');
        integrity = 'unverified';
      }
    }
  }

  // Signed in is optional: a valid token links the post to the account.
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
  const admin = createClient(url, secretKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data, error } = await admin.rpc('post_app_benchmark', {
    p: {
      install_hash: await sha256Hex('install:' + s.installId),
      benchmark_version: APP_BENCHMARK_VERSION,
      device_key: key, device_label: s.device, model_code: s.modelCode, chip: s.chip, form_factor: s.formFactor,
      single_core: s.scores.singleCore, multi_core: s.scores.multiCore, gpu: s.scores.gpu, memory: s.scores.memory,
      storage: s.scores.storage, overall: s.scores.overall, coverage: s.coverage, charging: s.charging,
      start_temp_c: s.startTempC, integrity, user_id: userId,
      // Daily-rotating hash: enough to rate-limit a network, not to track it.
      ip_hash: await sha256Hex(`ip:${day}:${ip}`),
    },
  });
  if (error) return json({ error: 'Could not save this result.' }, 400);
  if (data === 'rate_limited') return json({ error: 'Too many posts from this network. Try again in an hour.' }, 429);
  const reason = s.charging ? "Runs on a charger don't count on the leaderboard."
    : s.coverage < 0.8 ? 'Too few parts of the test ran for it to count.'
    : integrity === 'failed' ? "Google Play couldn't confirm this is the Play Store app on a genuine phone." : null;
  return json({ ok: true, integrity, counted: reason === null, reason }, 201);
};
