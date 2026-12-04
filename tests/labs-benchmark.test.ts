import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import {
  CPU_WORKLOADS, checksumsValid, cleanBrowser, cleanDeviceLabel, cleanModelCode, deviceKey, formFactorFromUserAgent, geometricMean,
  memoryBandwidthGbps, memoryScore, multiCoreScore, overallScore, platformFromUserAgent, singleCoreScore, validScores, workloadScore,
} from '../src/lib/labs/benchmark';
import { nominalRefreshRate } from '../src/lib/labs/device-info';

type Exports = Record<string, (...args: number[]) => number>;

describe('PF Bench Lite engine', () => {
  it('returns the expected checksum for every WebAssembly workload', async () => {
    const { instance } = await WebAssembly.instantiate(readFileSync(new URL('../src/lib/labs/pf-bench.wasm', import.meta.url)), {});
    const e = instance.exports as unknown as Exports;
    const results = CPU_WORKLOADS.map(item => ({ id: item.id, ms: 1, checksum: e[item.exportName](item.size) >>> 0 }));
    for (const item of CPU_WORKLOADS) expect(results.find(r => r.id === item.id)!.checksum, item.id).toBe(item.checksum);
    expect(checksumsValid(results)).toBe(true);
    expect(e.mem_setup(4)).toBe(1);
    e.mem_copy();
  }, 30_000);

  it('discards a run with a wrong checksum', () => {
    const results = CPU_WORKLOADS.map(item => ({ id: item.id, ms: 1, checksum: item.checksum }));
    results[2] = { ...results[2], checksum: 1 };
    expect(checksumsValid(results)).toBe(false);
  });
});

describe('PF Bench scoring', () => {
  it('scores the reference time as 1,000 and faster runs higher', () => {
    const integer = CPU_WORKLOADS.find(item => item.id === 'integer')!;
    expect(workloadScore('integer', integer.referenceMs)).toBe(1000);
    expect(workloadScore('integer', integer.referenceMs / 2)).toBe(2000);
    expect(singleCoreScore(CPU_WORKLOADS.map(item => ({ id: item.id, ms: item.referenceMs, checksum: item.checksum })))).toBe(1000);
    const suite = CPU_WORKLOADS.reduce((sum, item) => sum + item.referenceMs, 0);
    expect(multiCoreScore(4, suite)).toBe(4000);
    expect(memoryScore(memoryBandwidthGbps(32, 32 * 1024 * 1024 * 2 / 10e9 * 1000))).toBe(1000);
  });

  it('combines scores with a geometric mean and leaves out a missing GPU', () => {
    expect(geometricMean([1000, 4000])).toBe(2000);
    expect(overallScore({ singleCore: 1000, multiCore: 4000, memory: 2000, gpu: null })).toBe(2000);
  });

  it('rejects impossible or inconsistent submissions', () => {
    const overall = overallScore({ singleCore: 1500, multiCore: 6000, gpu: 900, memory: 2000 });
    expect(validScores({ singleCore: 1500, multiCore: 6000, gpu: 900, memory: 2000, overall })).toBe(true);
    expect(validScores({ singleCore: 1500, multiCore: 6000, gpu: 900, memory: 2000, overall: overall + 50 })).toBe(false);
    expect(validScores({ singleCore: 5000, multiCore: 100, gpu: 900, memory: 2000, overall: 1000 })).toBe(false);
    expect(validScores({ singleCore: 1.5, multiCore: 6000, gpu: 900, memory: 2000, overall })).toBe(false);
  });
});

describe('PF Bench device details', () => {
  it('normalises names, model codes and browsers', () => {
    expect(deviceKey('SM-A065F')).toBe('sm-a065f');
    expect(cleanDeviceLabel(' Galaxy   A06 <b> ')).toBe('Galaxy A06 b');
    expect(cleanModelCode('SM-A065F')).toBe('SM-A065F');
    expect(cleanModelCode('<script>')).toBeNull();
    expect(cleanBrowser('Google Chrome 131')).toBe('Google Chrome 131');
  });

  it('separates phones, tablets and computers', () => {
    expect(formFactorFromUserAgent('Mozilla/5.0 (Linux; Android 14; SM-A065F) Mobile Safari/537.36')).toBe('phone');
    expect(formFactorFromUserAgent('Mozilla/5.0 (Linux; Android 14; SM-X210) Safari/537.36')).toBe('tablet');
    expect(formFactorFromUserAgent('Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0')).toBe('desktop');
    expect(platformFromUserAgent('Mozilla/5.0 (iPhone; CPU iPhone OS 26_1 like Mac OS X)')).toBe('ios');
  });

  it('snaps measured refresh rates to common panel rates', () => {
    expect(nominalRefreshRate(119)).toBe(120);
    expect(nominalRefreshRate(110)).toBe(110);
  });
});
