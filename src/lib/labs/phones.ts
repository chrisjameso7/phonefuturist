import { createClient, type SupabaseClient } from '@supabase/supabase-js';
import { settings } from '../supabase';
import { LAB_PROJECT } from './http';
import { deviceKey } from './benchmark';
import { APP_BENCHMARK_VERSION, APP_FORM_FACTORS, type AppFormFactor } from './app-results';
import { APP_TESTS } from './app-tests';

/**
 * Phone pages (/phones/<name>): every PF Labs score for one model, built from the leaderboards.
 * They only use runs Google Play verified, because these pages are public and searchable, and a
 * model stays hidden until one test has MIN_RUNS of them.
 */
export const MIN_RUNS = 3;

export const PHONE_TESTS = {
  bench: { name: 'PF Bench', main: 'Overall', about: 'Processor, graphics and memory speed.' },
  full: { name: 'Real work', main: 'Multi-core', about: 'The second half of PF Bench: physics, text and data, maps, documents and photo editing.' },
  volume: { name: 'PF Volume', main: 'Score', about: 'Graphics speed in a ray-traced scene.' },
  camera: { name: 'PF Camera', main: 'Score', about: 'Camera and video speed. Not photo quality.' },
} as const;
export type PhoneTest = keyof typeof PHONE_TESTS;
export const PHONE_TEST_IDS = Object.keys(PHONE_TESTS) as PhoneTest[];

export type PhoneScore = {
  score: number;
  details: [label: string, value: number][];
  runs: number;
  /** Place among models with enough runs; null while this one has too few. */
  rank: number | null;
  of: number;
};
export type Phone = {
  slug: string; name: string; chip: string | null; models: string[]; form: AppFormFactor;
  scores: Partial<Record<PhoneTest, PhoneScore>>;
};
export type BoardRow = Record<string, string | number | null>;
export type Boards = { form: AppFormFactor; test: PhoneTest; rows: BoardRow[] }[];

const DETAILS: Record<PhoneTest, [key: string, label: string][]> = {
  bench: [['single_core', 'Single-core'], ['multi_core', 'Multi-core'], ['gpu', 'GPU'], ['memory', 'Memory'], ['storage', 'Storage']],
  full: [['score_b', 'Single-core']],
  volume: [['score_b', 'Stability %']],
  camera: [['score_b', 'Speed']],
};

/** Joins the boards into one entry per phone name. Regional variants share a page; the one with more runs supplies the score. */
export function buildPhones(boards: Boards): Phone[] {
  const phones = new Map<string, Phone>();
  for (const { form, test, rows } of boards) {
    const best = new Map<string, { row: BoardRow; score: number; runs: number }>();
    for (const row of rows) {
      const name = String(row.device_label ?? '').trim();
      const slug = deviceKey(name);
      const score = Number(row[test === 'bench' ? 'overall' : 'score_a']);
      const runs = Number(row.runs);
      if (slug.length < 3 || !(score > 0) || !(runs > 0)) continue;
      const phone = phones.get(slug) ?? { slug, name, chip: null, models: [], form, scores: {} };
      phone.chip ??= row.chip ? String(row.chip) : null;
      const code = row.model_code ? String(row.model_code) : null;
      if (code && code !== name && !phone.models.includes(code)) phone.models.push(code);
      phones.set(slug, phone);
      const seen = best.get(slug);
      if (!seen || runs > seen.runs) best.set(slug, { row, score, runs });
    }
    const ranked = [...best.values()].filter(b => b.runs >= MIN_RUNS).map(b => b.score);
    for (const [slug, { row, score, runs }] of best) {
      phones.get(slug)!.scores[test] = {
        score, runs,
        details: DETAILS[test].filter(([key]) => typeof row[key] === 'number').map(([key, label]) => [label, row[key] as number]),
        rank: runs >= MIN_RUNS ? ranked.filter(s => s > score).length + 1 : null,
        of: ranked.length,
      };
    }
  }
  return [...phones.values()];
}

export const isPublic = (p: Phone) => Object.values(p.scores).some(s => s.runs >= MIN_RUNS);

/** Other public phones to compare: same chip first, then the closest scores in the first test both have. */
export function similarPhones(phone: Phone, all: Phone[], limit = 4): Phone[] {
  const gap = (other: Phone) => {
    const test = PHONE_TEST_IDS.find(t => phone.scores[t] && other.scores[t]);
    return test ? Math.abs(Math.log(other.scores[test]!.score / phone.scores[test]!.score)) : Infinity;
  };
  const sameChip = (other: Phone) => (phone.chip && other.chip === phone.chip ? 0 : 1);
  return all
    .filter(p => p.slug !== phone.slug && p.form === phone.form && isPublic(p) && Number.isFinite(gap(p)))
    .sort((a, b) => sameChip(a) - sameChip(b) || gap(a) - gap(b) || a.name.localeCompare(b.name))
    .slice(0, limit);
}

const escape = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** Whether text is about this exact model: "Galaxy S25" doesn't match "Galaxy S25 Ultra". */
export function mentions(text: string, name: string): boolean {
  const words = name.split(' ');
  const short = words.slice(1).join(' ');
  // "Galaxy A06" is clear without its brand; the "15" of "Xiaomi 15" isn't.
  const names = words.length >= 3 && /[a-z]{2}/i.test(short) ? [name, short] : [name];
  return names.some(n => new RegExp(`(?<![\\p{L}\\p{N}])${escape(n)}(?![\\p{L}\\p{N}+])(?!\\s*(?:ultra|plus|pro|max|fe|edge|mini|lite|fold|flip|neo|xl|slim)\\b)`, 'iu').test(text));
}

let cache: { at: number; phones: Phone[] } | null = null;
const TTL = 5 * 60_000;

/** Every phone with verified results, or null when the boards can't be read. Cached for five minutes per worker. */
export async function loadPhones(): Promise<Phone[] | null> {
  if (cache && Date.now() - cache.at < TTL) return cache.phones;
  const config = settings();
  if (!config) return null;
  const host = new URL(config.url).hostname;
  if (host !== LAB_PROJECT + '.supabase.co' && !['localhost', '127.0.0.1'].includes(host)) return null;
  const client: SupabaseClient = createClient(config.url, config.key, { auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false } });
  try {
    const boards = await Promise.all(APP_FORM_FACTORS.flatMap(form => PHONE_TEST_IDS.map(async test => {
      const { data, error } = test === 'bench'
        ? await client.rpc('app_benchmark_board', { p_version: APP_BENCHMARK_VERSION, p_form_factor: form, p_include_unverified: false })
        : await client.rpc('app_test_board', { p_test: test, p_version: APP_TESTS[test].version, p_form_factor: form, p_include_unverified: false });
      if (error) throw error;
      return { form, test, rows: (data ?? []) as BoardRow[] };
    })));
    cache = { at: Date.now(), phones: buildPhones(boards) };
    return cache.phones;
  } catch { return cache?.phones ?? null; }
}
