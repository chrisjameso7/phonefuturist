import { describe, expect, it } from 'vitest';
import { boardScores, cameraScores, parseTestSubmission, testCanonical } from '../src/lib/labs/app-tests';

const now = 1_800_000_000_000;
const base = {
  installId: '123e4567-e89b-12d3-a456-426614174000', timestamp: now - 1000, device: 'Samsung Galaxy A06',
  modelCode: 'SM-A065F', chip: 'MT6769V/CZ', formFactor: 'phone', complete: true, charging: false, integrityToken: null,
};

describe('PF Bench Full and PF Volume submissions', () => {
  it('accepts a full run and builds the nonce string the app hashes', () => {
    const s = parseTestSubmission({ ...base, test: 'full', version: 'pf-bench-full-3',
      scores: { multiCore: 1400, singleCore: 420, physics: 380, text: 450, photo: 430, wiki: 410, document: 390, map: 405, gpu: 520 } }, now);
    if (typeof s === 'string') throw new Error(s);
    expect(testCanonical(s)).toBe(`full|pf-bench-full-3|${base.installId}|${base.timestamp}|1400|420|380|450|430|410|390|405|520`);
  });

  it('allows a missing photo score but not a missing CPU score', () => {
    const ok = parseTestSubmission({ ...base, test: 'full', version: 'pf-bench-full-3', complete: false,
      scores: { multiCore: 1400, singleCore: 420, physics: 380, text: 450, photo: null, wiki: null, document: 390, map: null, gpu: null } }, now);
    expect(typeof ok).not.toBe('string');
    const bad = parseTestSubmission({ ...base, test: 'full', version: 'pf-bench-full-3',
      scores: { multiCore: null, singleCore: 420, physics: 380, text: 450, photo: 430, wiki: 410, document: 390, map: 405, gpu: 520 } }, now);
    expect(bad).toBe('These scores look invalid.');
  });

  it('keeps a run where one sub-test scored 0 instead of refusing it', () => {
    const s = parseTestSubmission({ ...base, test: 'full', version: 'pf-bench-full-3',
      scores: { multiCore: 1400, singleCore: 420, physics: 0, text: 450, photo: 430, wiki: 410, document: 390, map: 405, gpu: 520 } }, now);
    expect(typeof s).not.toBe('string');
    const zeroMulti = parseTestSubmission({ ...base, test: 'full', version: 'pf-bench-full-3',
      scores: { multiCore: 0, singleCore: 420, physics: 380, text: 450, photo: 430, wiki: 410, document: 390, map: 405, gpu: 520 } }, now);
    expect(zeroMulti).toBe('These scores look invalid.');
  });

  it('checks PF Volume stability is a percentage', () => {
    const ok = parseTestSubmission({ ...base, test: 'volume', version: 'pf-volume-2', scores: { score: 512, stability: 93 } }, now);
    if (typeof ok === 'string') throw new Error(ok);
    expect(testCanonical(ok)).toBe(`volume|pf-volume-2|${base.installId}|${base.timestamp}|512|93`);
    expect(parseTestSubmission({ ...base, test: 'volume', version: 'pf-volume-2', scores: { score: 512, stability: 140 } }, now)).toBe('These scores look invalid.');
  });

  it('recomputes the camera score the app posts', () => {
    // The same phone as CameraScoringTest.kt in the app.
    const scores = { score: 867, speed: 753, video: 999, start: 742, focus: 388, photo: 512, burst: 634, quality: 1480, width: 1920, height: 1080, target: 30, fpsX100: 2996, p99X100: 3412 };
    expect(cameraScores(scores)).toEqual({ score: 867, speed: 753, video: 999 });
    const post = (over: object) => parseTestSubmission({ ...base, test: 'camera', version: 'pf-camera-1', scores: { ...scores, ...over } }, now);
    const ok = post({});
    if (typeof ok === 'string') throw new Error(ok);
    expect(boardScores(ok)).toEqual({ a: 867, b: 753 });
    expect(testCanonical(ok)).toBe(`camera|pf-camera-1|${base.installId}|${base.timestamp}|867|753|999|742|388|512|634|1480|1920|1080|30|2996|3412`);
    expect(post({ score: 1500 })).toBe('These scores look invalid.');
    expect(post({ focus: null })).toBe('These scores look invalid.');
    expect(post({ start: null })).toBe('These scores look invalid.');
    const fixed = cameraScores({ ...scores, focus: null });
    expect(typeof post({ focus: null, ...fixed })).not.toBe('string');
  });

  it('rejects old app versions and unknown tests', () => {
    expect(parseTestSubmission({ ...base, test: 'full', version: 'pf-bench-full-2', scores: {} }, now)).toBe('Update PF Labs to post results.');
    expect(parseTestSubmission({ ...base, test: 'storage', version: 'x', scores: {} }, now)).toBe('Unknown test.');
  });
});
