/**
 * PF Labs app results: validation, the Play Integrity nonce and the verdict check.
 * The app posts without an account. Trust comes from Play Integrity (real app, real
 * device), the workload checksums the app verifies, one row per install, a per-network
 * rate limit in the database and medians on the board.
 */
import { cleanDeviceLabel, cleanModelCode, deviceKey } from './benchmark';

export const APP_PACKAGE = 'com.phonefuturist.labs';
export const APP_BENCHMARK_VERSION = 'pf-bench-native-4';
export const APP_FORM_FACTORS = ['phone', 'foldable', 'tablet'] as const;
export type AppFormFactor = typeof APP_FORM_FACTORS[number];
export type Integrity = 'verified' | 'unverified' | 'failed';

export type AppScores = { singleCore: number; multiCore: number; gpu: number | null; memory: number; storage: number | null; overall: number };

export type AppSubmission = {
  installId: string;
  timestamp: number;
  device: string;
  modelCode: string | null;
  chip: string | null;
  formFactor: AppFormFactor;
  scores: AppScores;
  coverage: number;
  charging: boolean;
  startTempC: number | null;
  integrityToken: string | null;
};

const LIMIT = 1_000_000;
const okScore = (n: unknown) => Number.isInteger(n) && (n as number) >= 1 && (n as number) <= LIMIT;

export function geometricMean(values: number[]) {
  const usable = values.filter(v => Number.isFinite(v) && v > 0);
  if (!usable.length) return 0;
  return Math.round(Math.exp(usable.reduce((s, v) => s + Math.log(v), 0) / usable.length));
}

/** Same rule as BenchScoring.overall in the app: CPU, GPU and memory parts that ran; storage is shown but not in overall. */
export function appOverall(s: Omit<AppScores, 'overall'>) {
  return geometricMean([s.singleCore, s.multiCore, s.memory, ...(s.gpu ? [s.gpu] : [])]);
}

export function validAppScores(value: unknown): value is AppScores {
  if (!value || typeof value !== 'object') return false;
  const s = value as Record<string, unknown>;
  if (!(okScore(s.singleCore) && okScore(s.multiCore) && okScore(s.memory) && okScore(s.overall))) return false;
  if (!(s.gpu === null || okScore(s.gpu)) || !(s.storage === null || okScore(s.storage))) return false;
  if ((s.multiCore as number) < (s.singleCore as number) * 0.5) return false;
  const expected = appOverall({ singleCore: s.singleCore as number, multiCore: s.multiCore as number, memory: s.memory as number, gpu: s.gpu as number | null, storage: s.storage as number | null });
  return Math.abs(expected - (s.overall as number)) <= 1;
}

function cleanChip(value: unknown) {
  if (typeof value !== 'string') return null;
  const chip = value.replace(/[\u0000-\u001f<>]/g, '').replace(/\s+/g, ' ').trim().slice(0, 60);
  return chip.length >= 2 ? chip : null;
}

export function parseSubmission(body: unknown, now = Date.now()): AppSubmission | string {
  if (!body || typeof body !== 'object') return 'Invalid request.';
  const b = body as Record<string, unknown>;
  if (b.version !== APP_BENCHMARK_VERSION) return 'Update PF Labs to post results.';
  if (typeof b.installId !== 'string' || !/^[0-9a-f-]{36}$/.test(b.installId)) return 'Invalid install.';
  if (typeof b.timestamp !== 'number' || !Number.isInteger(b.timestamp) || Math.abs(now - b.timestamp) > 7 * 86_400_000) return 'This result is too old to post.';
  const device = typeof b.device === 'string' ? cleanDeviceLabel(b.device) : '';
  if (device.length < 2) return 'Missing device name.';
  if (!APP_FORM_FACTORS.includes(b.formFactor as AppFormFactor)) return 'Unknown device type.';
  if (!validAppScores(b.scores)) return 'These scores look invalid.';
  if (typeof b.coverage !== 'number' || !(b.coverage >= 0 && b.coverage <= 1)) return 'Invalid coverage.';
  if (typeof b.charging !== 'boolean') return 'Invalid run conditions.';
  const temp = b.startTempC;
  if (!(temp === null || (typeof temp === 'number' && temp >= -20 && temp <= 80))) return 'Invalid run conditions.';
  const token = b.integrityToken;
  if (!(token === null || (typeof token === 'string' && token.length > 20 && token.length < 16_000))) return 'Invalid integrity token.';
  return {
    installId: b.installId, timestamp: b.timestamp, device, modelCode: cleanModelCode(b.modelCode), chip: cleanChip(b.chip),
    formFactor: b.formFactor as AppFormFactor, scores: b.scores, coverage: b.coverage, charging: b.charging,
    startTempC: temp as number | null, integrityToken: token as string | null,
  };
}

export function submissionKey(s: AppSubmission) {
  return deviceKey(s.modelCode ?? s.device);
}

const hex = (buf: ArrayBuffer) => [...new Uint8Array(buf)].map(b => b.toString(16).padStart(2, '0')).join('');
const b64url = (buf: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(buf))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

export async function sha256Hex(text: string) {
  return hex(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)));
}

/** The exact string the app hashes into its Play Integrity nonce. Must match IntegrityNonce in the app. */
export function canonicalPayload(s: AppSubmission) {
  const x = s.scores;
  return [APP_BENCHMARK_VERSION, s.installId, s.timestamp, x.overall, x.singleCore, x.multiCore, x.gpu ?? '', x.memory, x.storage ?? ''].join('|');
}

export async function expectedNonce(s: AppSubmission) {
  return b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(canonicalPayload(s))));
}

type Verdict = {
  requestDetails?: { requestPackageName?: string; nonce?: string; timestampMillis?: string };
  appIntegrity?: { appRecognitionVerdict?: string; packageName?: string };
  deviceIntegrity?: { deviceRecognitionVerdict?: string[] };
};

export type IntegrityProblem = 'no_answer' | 'mismatch' | 'not_from_play' | 'device';

/** Said in the app, which translates these exact sentences (android i18n files). */
export const INTEGRITY_REASONS: Record<IntegrityProblem, string> = {
  no_answer: "Google Play didn't answer, so this run couldn't be checked. Open the Play Store once, then try again.",
  mismatch: "Google Play's answer didn't match this result. Try again.",
  not_from_play: "Google Play doesn't recognise this copy of PF Labs. Install it from the Play Store, then run again.",
  device: "This phone didn't pass Google Play's device check.",
};

// Google may return the nonce with different base64 padding or alphabet; the bytes are what count.
const sameNonce = (a: string | undefined, b: string) => {
  const plain = (x: string) => x.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return a !== undefined && plain(a) === plain(b);
};

/** What's wrong with a verdict, or null for the real app from Play, on a device that passes, for this exact result, recently. */
export function verdictProblem(v: Verdict, nonce: string, now = Date.now()): IntegrityProblem | null {
  const req = v.requestDetails ?? {};
  if (req.requestPackageName !== APP_PACKAGE || !sameNonce(req.nonce, nonce)) return 'mismatch';
  const at = Number(req.timestampMillis);
  if (!Number.isFinite(at) || Math.abs(now - at) > 10 * 60_000) return 'mismatch';
  if (v.appIntegrity?.appRecognitionVerdict !== 'PLAY_RECOGNIZED' || v.appIntegrity.packageName !== APP_PACKAGE) return 'not_from_play';
  if (!(v.deviceIntegrity?.deviceRecognitionVerdict ?? []).includes('MEETS_DEVICE_INTEGRITY')) return 'device';
  return null;
}

export function judgeVerdict(v: Verdict, nonce: string, now = Date.now()): Integrity {
  return verdictProblem(v, nonce, now) === null ? 'verified' : 'failed';
}

/** Checks a post's token with Google. Unverified means Google couldn't be reached or isn't set up, which isn't the phone's fault. */
export async function checkIntegrity(sa: ServiceAccount | null, token: string | null, nonce: () => Promise<string>): Promise<{ integrity: Integrity; problem: IntegrityProblem | null }> {
  if (!sa) return { integrity: 'unverified', problem: null };
  if (!token) { console.warn('play_integrity_failed no_answer'); return { integrity: 'failed', problem: 'no_answer' }; }
  try {
    const verdict = await decodeIntegrityToken(sa, token);
    const problem = verdictProblem(verdict, await nonce());
    if (problem) console.warn('play_integrity_failed', problem, verdict.appIntegrity?.appRecognitionVerdict ?? 'none', (verdict.deviceIntegrity?.deviceRecognitionVerdict ?? []).join('+') || 'none');
    return { integrity: problem ? 'failed' : 'verified', problem };
  } catch (e) {
    console.warn('play_integrity_unavailable', e instanceof Error ? e.message : '');
    return { integrity: 'unverified', problem: null };
  }
}

export type ServiceAccount = { client_email: string; private_key: string };

function pemToBytes(pem: string) {
  const body = pem.replace(/-----[A-Z ]+-----/g, '').replace(/\s+/g, '');
  return Uint8Array.from(atob(body), c => c.charCodeAt(0));
}

export async function googleAccessToken(sa: ServiceAccount, scope = 'https://www.googleapis.com/auth/playintegrity') {
  const now = Math.floor(Date.now() / 1000);
  const enc = (o: unknown) => b64url(new TextEncoder().encode(JSON.stringify(o)).buffer as ArrayBuffer);
  const unsigned = enc({ alg: 'RS256', typ: 'JWT' }) + '.' + enc({
    iss: sa.client_email, scope,
    aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 600,
  });
  const key = await crypto.subtle.importKey('pkcs8', pemToBytes(sa.private_key), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(unsigned));
  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: unsigned + '.' + b64url(sig) }),
  });
  if (!res.ok) throw new Error('Google token request failed: ' + res.status);
  return (await res.json() as { access_token: string }).access_token;
}

/** Asks Google to decode the app's token. Throws when Google can't be reached. */
export async function decodeIntegrityToken(sa: ServiceAccount, token: string): Promise<Verdict> {
  const access = await googleAccessToken(sa);
  const res = await fetch(`https://playintegrity.googleapis.com/v1/${APP_PACKAGE}:decodeIntegrityToken`, {
    method: 'POST',
    headers: { authorization: 'Bearer ' + access, 'content-type': 'application/json' },
    body: JSON.stringify({ integrity_token: token }),
  });
  if (!res.ok) throw new Error('Play Integrity decode failed: ' + res.status);
  return (await res.json() as { tokenPayloadExternal: Verdict }).tokenPayloadExternal;
}
