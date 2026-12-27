import type { APIContext } from 'astro';
import { env } from 'cloudflare:workers';
import { labClient } from './http';
import { APP_BENCHMARK_VERSION, APP_FORM_FACTORS, type AppFormFactor } from './app-results';
import { APP_TESTS } from './app-tests';
import { deviceKey } from './benchmark';

/** The public PF Labs leaderboards: the same medians the app shows. */
export const BOARDS = {
  bench: { name: 'PF Bench', columns: [['overall', 'Overall'], ['single_core', 'Single-core'], ['multi_core', 'Multi-core'], ['gpu', 'GPU'], ['real_work', 'Real work']] },
  camera: { name: 'PF Camera', columns: [['score_a', 'Score'], ['score_b', 'Speed']] },
  volume: { name: 'PF Volume', columns: [['score_a', 'Score'], ['score_b', 'Stability %']] },
} as const;
export type BoardId = keyof typeof BOARDS;
export const FORM_NAMES: Record<AppFormFactor, string> = { phone: 'Phones', foldable: 'Foldables', tablet: 'Tablets' };
export type BoardRow = Record<string, string | number | null>;

export function pickBoard(q: URLSearchParams): { test: BoardId; form: AppFormFactor } {
  const t = q.get('test') ?? '', f = q.get('form') as AppFormFactor;
  return { test: Object.hasOwn(BOARDS, t) ? t as BoardId : 'bench', form: APP_FORM_FACTORS.includes(f) ? f : 'phone' };
}

/** Null when the scores can't be read right now. */
export async function loadBoard(context: Pick<APIContext, 'locals' | 'request' | 'cookies'>, test: BoardId, form: AppFormFactor): Promise<BoardRow[] | null> {
  const client = labClient(context as Parameters<typeof labClient>[0]);
  if (!client) return null;
  const p_include_unverified = (env as Record<string, unknown>).PLAY_INTEGRITY_REQUIRED !== 'true';
  const board = (id: 'full' | 'volume' | 'camera') => client.rpc('app_test_board', { p_test: id, p_version: APP_TESTS[id].version, p_form_factor: form, p_include_unverified });
  const { data, error } = test === 'bench'
    ? await client.rpc('app_benchmark_board', { p_version: APP_BENCHMARK_VERSION, p_form_factor: form, p_include_unverified })
    : await board(test);
  if (error) return null;
  const rows = (data ?? []) as BoardRow[];
  if (test !== 'bench' || !rows.length) return rows;
  // The real-work half of PF Bench has its own table. Without it the column just shows a dash.
  const { data: real } = await board('full');
  const byDevice = new Map(((real ?? []) as BoardRow[]).map(r => [deviceKey(String(r.device_label)), r.score_a]));
  return rows.map(r => ({ ...r, real_work: byDevice.get(deviceKey(String(r.device_label))) ?? null }));
}
