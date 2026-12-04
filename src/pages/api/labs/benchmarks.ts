import type { APIRoute } from 'astro';
import { labClient, json, smallJson } from '../../../lib/labs/http';
import {
  BENCHMARK_VERSION, FORM_FACTORS, cleanBrowser, cleanDeviceLabel, cleanModelCode, deviceKey, validScores, type FormFactor, type Platform,
} from '../../../lib/labs/benchmark';

const PLATFORMS: readonly Platform[] = ['android', 'ios', 'windows', 'macos', 'linux', 'chromeos', 'other'];

export const GET: APIRoute = async context => {
  const client = labClient(context);
  if (!client) return json({ error: 'Labs storage unavailable.' }, 503);
  const version = context.url.searchParams.get('version') ?? BENCHMARK_VERSION;
  const form = (context.url.searchParams.get('form') ?? 'phone') as FormFactor;
  if (!/^pf-bench-\d{1,3}$/.test(version)) return json({ error: 'Unknown benchmark version.' }, 400);
  if (!FORM_FACTORS.includes(form)) return json({ error: 'Unknown device type.' }, 400);
  const { data, error } = await client.rpc('benchmark_board', { p_version: version, p_form_factor: form });
  if (error) return json({ error: 'Leaderboard unavailable.' }, 503);
  return json({ version, form, results: data ?? [] });
};

export const POST: APIRoute = async context => {
  const client = labClient(context);
  if (!client) return json({ error: 'Labs storage unavailable.' }, 503);
  const { data: { user } } = await client.auth.getUser();
  if (!user) return json({ error: 'Sign in required.' }, 401);
  let body: Record<string, unknown>;
  try { body = await smallJson(context.request); } catch { return json({ error: 'Invalid JSON request.' }, 400); }
  if (body?.version !== BENCHMARK_VERSION) return json({ error: 'Run the latest benchmark version first.' }, 400);
  const label = typeof body.device === 'string' ? cleanDeviceLabel(body.device) : '';
  const modelCode = cleanModelCode(body.modelCode);
  const key = deviceKey(modelCode ?? label);
  if (label.length < 2 || key.length < 2) return json({ error: 'Enter a device name.' }, 400);
  if (!PLATFORMS.includes(body.platform as Platform)) return json({ error: 'Unknown platform.' }, 400);
  if (!FORM_FACTORS.includes(body.formFactor as FormFactor)) return json({ error: 'Unknown device type.' }, 400);
  if (!validScores(body.scores)) return json({ error: 'These scores look invalid.' }, 400);
  const s = body.scores;
  const { error } = await client.from('benchmark_results').upsert({
    user_id: user.id, device_key: key, device_label: label, model_code: modelCode, browser: cleanBrowser(body.browser),
    form_factor: body.formFactor as FormFactor, platform: body.platform as Platform, benchmark_version: BENCHMARK_VERSION,
    single_core: s.singleCore, multi_core: s.multiCore, gpu: s.gpu, memory: s.memory, overall: s.overall, submitted_at: new Date().toISOString(),
  }, { onConflict: 'user_id,device_key,benchmark_version' });
  if (error) return json({ error: 'Could not save this result.' }, 400);
  return json({ ok: true }, 201);
};
