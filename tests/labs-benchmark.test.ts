import { describe, expect, it } from 'vitest';
import {
  CPU_REFERENCE_MS, cleanDeviceLabel, deviceKey, floatWorkload, geometricMean, integerWorkload, multiCoreScore, overallScore,
  platformFromUserAgent, sieveWorkload, singleCoreScore, sortWorkload, textWorkload, validScores, workloadScore, EXPECTED_SIEVE_COUNT,
} from '../src/lib/labs/benchmark';
import { nominalRefreshRate } from '../src/lib/labs/device-info';

describe('PF Bench', () => {
  it('runs deterministic workloads', () => {
    expect(integerWorkload(1000)).toBe(integerWorkload(1000));
    expect(floatWorkload(20)).toBe(floatWorkload(20));
    expect(sortWorkload(5000)).toBe(sortWorkload(5000));
    expect(textWorkload(200)).toBe(textWorkload(200));
    expect(sieveWorkload(100)).toBe(25);
    expect(EXPECTED_SIEVE_COUNT).toBe(539777);
  });

  it('scores the reference time as 1,000 and faster runs higher', () => {
    expect(workloadScore('integer', CPU_REFERENCE_MS.integer)).toBe(1000);
    expect(workloadScore('sort', CPU_REFERENCE_MS.sort / 2)).toBe(2000);
    const reference = Object.entries(CPU_REFERENCE_MS).map(([id, ms]) => ({ id: id as keyof typeof CPU_REFERENCE_MS, ms, checksum: 0 }));
    expect(singleCoreScore(reference)).toBe(1000);
    const suite = Object.values(CPU_REFERENCE_MS).reduce((a, b) => a + b, 0);
    expect(multiCoreScore(4, suite)).toBe(4000);
  });

  it('combines scores with a geometric mean and leaves out a missing GPU', () => {
    expect(geometricMean([1000, 4000])).toBe(2000);
    expect(overallScore({ singleCore: 1000, multiCore: 4000, memory: 2000, gpu: null })).toBe(2000);
  });

  it('rejects impossible submissions', () => {
    expect(validScores({ singleCore: 1500, multiCore: 6000, gpu: 900, memory: 2000, overall: 2100 })).toBe(true);
    expect(validScores({ singleCore: 1500, multiCore: 6000, gpu: null, memory: 2000, overall: 2100 })).toBe(true);
    expect(validScores({ singleCore: 1500, multiCore: 6000, gpu: 900, memory: 2000, overall: 9e9 })).toBe(false);
    expect(validScores({ singleCore: 5000, multiCore: 100, gpu: 900, memory: 2000, overall: 2100 })).toBe(false);
    expect(validScores({ singleCore: 1.5, multiCore: 6000, gpu: 900, memory: 2000, overall: 2100 })).toBe(false);
  });

  it('normalises device names', () => {
    expect(deviceKey('Galaxy S26 Ultra')).toBe('galaxy-s26-ultra');
    expect(deviceKey('  SM-S948B ')).toBe('sm-s948b');
    expect(cleanDeviceLabel(' Pixel   11 <b> ')).toBe('Pixel 11 b');
    expect(platformFromUserAgent('Mozilla/5.0 (Linux; Android 16; SM-S948B)')).toBe('android');
    expect(platformFromUserAgent('Mozilla/5.0 (iPhone; CPU iPhone OS 26_1 like Mac OS X)')).toBe('ios');
  });

  it('snaps measured refresh rates to common panel rates', () => {
    expect(nominalRefreshRate(119)).toBe(120);
    expect(nominalRefreshRate(61)).toBe(60);
    expect(nominalRefreshRate(110)).toBe(110);
  });
});
