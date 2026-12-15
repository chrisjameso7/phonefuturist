/**
 * Device Passport reports from the PF Labs app. The app hashes the exact report text into its
 * Play Integrity nonce, so a verified report is the one that phone produced, unedited.
 */
export const PASSPORT_VERSION = 'pf-passport-1';
const STATUSES = ['ok', 'warn', 'info', 'unknown', 'todo'] as const;
export type PassportStatus = typeof STATUSES[number];
export type PassportCheck = { id: string; label: string; status: PassportStatus; value: string; detail: string };
export type PassportReport = {
  v: 1;
  createdAt: number;
  device: { maker: string; model: string; modelCode: string; chip: string | null; android: string; securityPatch: string | null };
  checks: PassportCheck[];
  metrics: Record<string, number | null>;
};
export type PassportSubmission = { installId: string; report: string; parsed: PassportReport; integrityToken: string | null };

const str = (v: unknown, max: number) => typeof v === 'string' && v.trim().length > 0 && v.length <= max;
const optStr = (v: unknown, max: number) => v === null || v === undefined || (typeof v === 'string' && v.length <= max);
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function parseReport(text: string, now = Date.now()): PassportReport | string {
  let r: any;
  try { r = JSON.parse(text); } catch { return 'Report is not valid JSON.'; }
  if (!r || r.v !== 1) return 'Unknown report version.';
  if (!Number.isInteger(r.createdAt) || Math.abs(now - r.createdAt) > 7 * 86_400_000) return 'Report is too old. Run a new check.';
  const d = r.device;
  if (!d || !str(d.maker, 60) || !str(d.model, 80) || !str(d.modelCode, 80) || !str(d.android, 20) || !optStr(d.chip, 80) || !optStr(d.securityPatch, 20)) return 'Device details are missing.';
  if (!Array.isArray(r.checks) || r.checks.length < 1 || r.checks.length > 30) return 'Checks are missing.';
  for (const c of r.checks) {
    if (!c || !str(c.id, 40) || !str(c.label, 60) || !STATUSES.includes(c.status) || !str(c.value, 160) || !optStr(c.detail, 200)) return 'A check is malformed.';
  }
  if (!r.metrics || typeof r.metrics !== 'object' || Array.isArray(r.metrics) || Object.keys(r.metrics).length > 40) return 'Metrics are malformed.';
  for (const [k, v] of Object.entries(r.metrics)) {
    if (!/^[A-Za-z]{1,30}$/.test(k) || !(v === null || (typeof v === 'number' && Number.isFinite(v)))) return 'Metrics are malformed.';
  }
  return {
    v: 1, createdAt: r.createdAt,
    device: { maker: d.maker, model: d.model, modelCode: d.modelCode, chip: d.chip ?? null, android: d.android, securityPatch: d.securityPatch ?? null },
    checks: r.checks.map((c: any) => ({ id: c.id, label: c.label, status: c.status, value: c.value, detail: c.detail ?? '' })),
    metrics: r.metrics,
  };
}

export function parsePassportSubmission(body: unknown, now = Date.now()): PassportSubmission | string {
  const b = body as any;
  if (!b || typeof b !== 'object') return 'Invalid request.';
  if (typeof b.installId !== 'string' || !UUID.test(b.installId)) return 'Invalid install id.';
  if (typeof b.report !== 'string' || b.report.length > 20_000) return 'Report missing or too large.';
  if (!(b.integrityToken === null || b.integrityToken === undefined || (typeof b.integrityToken === 'string' && b.integrityToken.length < 12_000))) return 'Invalid integrity token.';
  const parsed = parseReport(b.report, now);
  if (typeof parsed === 'string') return parsed;
  return { installId: b.installId, report: b.report, parsed, integrityToken: b.integrityToken ?? null };
}

const hex = (buf: ArrayBuffer) => [...new Uint8Array(buf)].map(b => b.toString(16).padStart(2, '0')).join('');
const b64url = (buf: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(buf))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const sha = (t: string) => crypto.subtle.digest('SHA-256', new TextEncoder().encode(t));

/** Must match Passport.canonical in the app. */
export async function passportCanonical(s: PassportSubmission) {
  return [PASSPORT_VERSION, s.installId, s.parsed.createdAt, hex(await sha(s.report))].join('|');
}
export async function passportNonce(s: PassportSubmission) {
  return b64url(await sha(await passportCanonical(s)));
}

const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';
export function randomId(length = 10) {
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  return [...bytes].map(b => ALPHABET[b % ALPHABET.length]).join('');
}
