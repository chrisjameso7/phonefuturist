import { describe, expect, it } from 'vitest';
import { parsePassportSubmission, passportCanonical, passportNonce, randomId } from '../src/lib/labs/passport';

const now = 1_765_000_000_000;
const installId = '00000000-0000-4000-8000-000000000000';
const report = JSON.stringify({
  v: 1, createdAt: now,
  device: { maker: 'Samsung', model: 'SM-A065F', modelCode: 'a06', chip: 'MT6769', android: '15', securityPatch: '2026-10-01' },
  checks: [{ id: 'software', label: 'Software', status: 'ok', value: 'No signs of rooting', detail: '' }],
  metrics: { capacityPct: 91.5, cycles: null },
});

describe('Device Passport', () => {
  it('accepts a clean report and rejects bad ones', () => {
    const s = parsePassportSubmission({ installId, report, integrityToken: null }, now);
    expect(typeof s).toBe('object');
    expect(parsePassportSubmission({ installId: 'x', report, integrityToken: null }, now)).toBe('Invalid install id.');
    expect(parsePassportSubmission({ installId, report, integrityToken: null }, now + 8 * 86_400_000)).toBe('Report is too old. Run a new check.');
    const bad = JSON.parse(report); bad.checks[0].status = 'great';
    expect(parsePassportSubmission({ installId, report: JSON.stringify(bad), integrityToken: null }, now)).toBe('A check is malformed.');
    const badMetric = JSON.parse(report); badMetric.metrics['a b'] = 1;
    expect(parsePassportSubmission({ installId, report: JSON.stringify(badMetric), integrityToken: null }, now)).toBe('Metrics are malformed.');
  });

  it('hashes the exact report text into the nonce', async () => {
    const s = parsePassportSubmission({ installId, report, integrityToken: null }, now);
    if (typeof s === 'string') throw new Error(s);
    const canonical = await passportCanonical(s);
    expect(canonical.startsWith(`pf-passport-1|${installId}|${now}|`)).toBe(true);
    expect(canonical.split('|')[3]).toMatch(/^[0-9a-f]{64}$/);
    const edited = parsePassportSubmission({ installId, report: report.replace('91.5', '99.5'), integrityToken: null }, now);
    if (typeof edited === 'string') throw new Error(edited);
    expect(await passportNonce(edited)).not.toBe(await passportNonce(s));
    expect(await passportNonce(s)).toMatch(/^[A-Za-z0-9_-]{43}$/);
  });

  it('makes link ids the database accepts', () => {
    for (let i = 0; i < 50; i++) expect(randomId()).toMatch(/^[A-Za-z0-9]{10}$/);
  });
});
