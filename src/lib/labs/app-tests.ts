/**
 * PF Labs app: posting PF Bench Full and PF Volume results (PF Bench itself uses app-results.ts).
 * Same trust model: no account needed, Play Integrity when configured, one row per install per
 * test version, a per-network rate limit in the database and medians on the board.
 */
import { cleanDeviceLabel, cleanModelCode, deviceKey } from './benchmark';
import { APP_FORM_FACTORS, type AppFormFactor, sha256Hex } from './app-results';

/** Each test's version and the scores it posts, in the order they go into the integrity nonce. */
export const APP_TESTS = {
  full: { version: 'pf-bench-full-3', scores: ['multiCore', 'singleCore', 'physics', 'text', 'photo', 'wiki', 'document', 'map', 'gpu'] as const, optional: ['photo', 'wiki', 'map', 'gpu'] as const },
  volume: { version: 'pf-volume-2', scores: ['score', 'stability'] as const, optional: [] as const },
} as const;
export type AppTest = keyof typeof APP_TESTS;
export const APP_TEST_IDS = Object.keys(APP_TESTS) as AppTest[];

export type TestSubmission = {
  test: AppTest;
  installId: string;
  timestamp: number;
  device: string;
  modelCode: string | null;
  chip: string | null;
  formFactor: AppFormFactor;
  scores: Record<string, number | null>;
  complete: boolean;
  charging: boolean;
  integrityToken: string | null;
};

const LIMIT = 1_000_000;
const BOARD_KEYS = ['multiCore', 'singleCore', 'score'];
const okScore = (n: unknown) => Number.isInteger(n) && (n as number) >= 1 && (n as number) <= LIMIT;

function cleanChip(value: unknown) {
  if (typeof value !== 'string') return null;
  const chip = value.replace(/[\u0000-\u001f<>]/g, '').replace(/\s+/g, ' ').trim().slice(0, 60);
  return chip.length >= 2 ? chip : null;
}

export function parseTestSubmission(body: unknown, now = Date.now()): TestSubmission | string {
  if (!body || typeof body !== 'object') return 'Invalid request.';
  const b = body as Record<string, unknown>;
  if (!APP_TEST_IDS.includes(b.test as AppTest)) return 'Unknown test.';
  const test = b.test as AppTest;
  const spec = APP_TESTS[test];
  if (b.version !== spec.version) return 'Update PF Labs to post results.';
  if (typeof b.installId !== 'string' || !/^[0-9a-f-]{36}$/.test(b.installId)) return 'Invalid install.';
  if (typeof b.timestamp !== 'number' || !Number.isInteger(b.timestamp) || Math.abs(now - b.timestamp) > 7 * 86_400_000) return 'This result is too old to post.';
  const device = typeof b.device === 'string' ? cleanDeviceLabel(b.device) : '';
  if (device.length < 2) return 'Missing device name.';
  if (!APP_FORM_FACTORS.includes(b.formFactor as AppFormFactor)) return 'Unknown device type.';
  const raw = b.scores as Record<string, unknown> | null;
  if (!raw || typeof raw !== 'object') return 'These scores look invalid.';
  const scores: Record<string, number | null> = {};
  for (const key of spec.scores) {
    const v = raw[key];
    if (v === null && (spec.optional as readonly string[]).includes(key)) scores[key] = null;
    else if (key === 'stability' ? Number.isInteger(v) && (v as number) >= 0 && (v as number) <= 100
      : BOARD_KEYS.includes(key) ? okScore(v)
      // A sub-test that failed on this phone scores 0; it is kept as 0 rather than refusing the whole run.
      : Number.isInteger(v) && (v as number) >= 0 && (v as number) <= LIMIT) scores[key] = v as number;
    else return 'These scores look invalid.';
  }
  if (test === 'full' && (scores.multiCore as number) < (scores.singleCore as number) * 0.5) return 'These scores look invalid.';
  if (typeof b.complete !== 'boolean' || typeof b.charging !== 'boolean') return 'Invalid run conditions.';
  const token = b.integrityToken;
  if (!(token === null || (typeof token === 'string' && token.length > 20 && token.length < 16_000))) return 'Invalid integrity token.';
  return {
    test, installId: b.installId, timestamp: b.timestamp, device, modelCode: cleanModelCode(b.modelCode), chip: cleanChip(b.chip),
    formFactor: b.formFactor as AppFormFactor, scores, complete: b.complete, charging: b.charging, integrityToken: token as string | null,
  };
}

export const testDeviceKey = (s: TestSubmission) => deviceKey(s.modelCode ?? s.device);

/** The string the app hashes into its Play Integrity nonce. Must match AppPost.testCanonical in the app. */
export function testCanonical(s: TestSubmission) {
  const spec = APP_TESTS[s.test];
  return [s.test, spec.version, s.installId, s.timestamp, ...spec.scores.map(k => s.scores[k] ?? '')].join('|');
}

const b64url = (buf: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(buf))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
export async function testNonce(s: TestSubmission) {
  return b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(testCanonical(s))));
}

/** Board ranking: PF Bench Full by multi-core, PF Volume by its score. */
export const boardScores = (s: TestSubmission) =>
  s.test === 'full' ? { a: s.scores.multiCore as number, b: s.scores.singleCore as number } : { a: s.scores.score as number, b: s.scores.stability as number };

export { sha256Hex };
