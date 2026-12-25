import { describe, expect, it } from 'vitest';
import { appOverall, canonicalPayload, expectedNonce, judgeVerdict, parseSubmission, verdictProblem, validAppScores } from '../src/lib/labs/app-results';

const now = 1_765_000_000_000;
const installId = '00000000-0000-4000-8000-000000000000';
const scores = { singleCore: 1000, multiCore: 4000, gpu: null, memory: 1000, storage: 1000, overall: 1587 };
const body = {
  version: 'pf-bench-native-4', installId, timestamp: now, device: 'Samsung SM-A065F', modelCode: 'SM-A065F', chip: 'Mediatek MT6769',
  formFactor: 'phone', scores, coverage: 0.6, charging: false, startTempC: 29.5, integrityToken: null,
};

describe('PF Labs app results', () => {
  it('scores overall from the parts that ran, like the app', () => {
    expect(appOverall(scores)).toBe(1587);
    expect(validAppScores(scores)).toBe(true);
    expect(validAppScores({ ...scores, overall: 2000 })).toBe(false);
    expect(appOverall({ ...scores, storage: 5 })).toBe(1587);
    expect(validAppScores({ ...scores, multiCore: 400 })).toBe(false);
  });

  it('accepts a clean submission and rejects bad ones', () => {
    const s = parseSubmission(body, now);
    expect(typeof s).toBe('object');
    expect(parseSubmission({ ...body, version: 'pf-bench-2' }, now)).toBe('Update PF Labs to post results.');
    expect(parseSubmission({ ...body, timestamp: now - 8 * 86_400_000 }, now)).toBe('This result is too old to post.');
    expect(parseSubmission({ ...body, formFactor: 'desktop' }, now)).toBe('Unknown device type.');
    expect(parseSubmission({ ...body, device: '<b>' }, now)).toBe('Missing device name.');
  });

  it('hashes the same nonce as the app', async () => {
    const s = parseSubmission(body, now);
    if (typeof s === 'string') throw new Error(s);
    // Must match IntegrityNonce in the Android app and AppPostTest in the shared module.
    expect(canonicalPayload(s)).toBe('pf-bench-native-4|00000000-0000-4000-8000-000000000000|1765000000000|1587|1000|4000||1000|1000');
    expect(await expectedNonce(s)).toBe('IWhom_RoQYR5oHIbVyViY6rneFKpTT2ZOH3sa_t75gk');
  });

  it('only verifies a recognised app on a real device for this exact result', () => {
    const good = {
      requestDetails: { requestPackageName: 'com.phonefuturist.labs', nonce: 'n', timestampMillis: String(now) },
      appIntegrity: { appRecognitionVerdict: 'PLAY_RECOGNIZED', packageName: 'com.phonefuturist.labs' },
      deviceIntegrity: { deviceRecognitionVerdict: ['MEETS_DEVICE_INTEGRITY'] },
    };
    expect(judgeVerdict(good, 'n', now)).toBe('verified');
    expect(judgeVerdict(good, 'other', now)).toBe('failed');
    expect(judgeVerdict({ ...good, appIntegrity: { appRecognitionVerdict: 'UNRECOGNIZED_VERSION', packageName: 'com.phonefuturist.labs' } }, 'n', now)).toBe('failed');
    expect(judgeVerdict({ ...good, deviceIntegrity: { deviceRecognitionVerdict: [] } }, 'n', now)).toBe('failed');
    expect(judgeVerdict(good, 'n', now + 11 * 60_000)).toBe('failed');
    expect(verdictProblem({ ...good, appIntegrity: { appRecognitionVerdict: 'UNRECOGNIZED_VERSION', packageName: 'com.phonefuturist.labs' } }, 'n', now)).toBe('not_from_play');
    expect(verdictProblem({ ...good, deviceIntegrity: { deviceRecognitionVerdict: [] } }, 'n', now)).toBe('device');
  });

  it('accepts the same nonce however Google pads it', () => {
    const v = {
      requestDetails: { requestPackageName: 'com.phonefuturist.labs', nonce: 'a+b/cw==', timestampMillis: String(now) },
      appIntegrity: { appRecognitionVerdict: 'PLAY_RECOGNIZED', packageName: 'com.phonefuturist.labs' },
      deviceIntegrity: { deviceRecognitionVerdict: ['MEETS_DEVICE_INTEGRITY'] },
    };
    expect(verdictProblem(v, 'a-b_cw', now)).toBeNull();
    expect(verdictProblem(v, 'a-b_cx', now)).toBe('mismatch');
  });
});
