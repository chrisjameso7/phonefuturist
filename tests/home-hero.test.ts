import { describe, expect, it } from 'vitest';
import { pose, progress, stops } from '../src/components/home/choreography';
import { heroProfile, heroQuality } from '../src/components/home/quality';

describe('homepage graphics budget', () => {
  it('keeps the poster on severely constrained hardware', () => {
    expect(heroQuality(2, 8, 16384, false)).toBe('low');
    expect(heroQuality(8, 2, 16384, true)).toBe('low');
    expect(heroQuality(8, 8, 2048, false)).toBe('low');
  });

  it('keeps scroll animation within a smaller budget at the old cutoffs', () => {
    expect(heroQuality(4, 8, 16384, false)).toBe('lite');
    expect(heroQuality(8, 4, 16384, true)).toBe('lite');
    expect(heroQuality(8, 8, 4096, false)).toBe('lite');
    expect(heroQuality(4, undefined, 8192, true, false)).toBe('lite');
    expect(heroProfile('lite')).toEqual({ fps: 24, pixelRatio: 1, textureSize: 512, bevel: 1 });
  });

  it('caps touch devices, midrange GPUs and six-core devices at medium', () => {
    expect(heroQuality(8, 8, 16384, true)).toBe('medium');
    expect(heroQuality(8, 8, 8192, false)).toBe('medium');
    expect(heroQuality(6, 8, 16384, false)).toBe('medium');
  });

  it('does not require a memory hint on a capable desktop', () => {
    expect(heroQuality(8, undefined, 16384, false)).toBe('high');
  });

  it('avoids floating-point reflection maps when the GPU lacks float render targets', () => {
    expect(heroQuality(8, 8, 16384, false, false)).toBe('medium');
  });

  it('caps resolution, geometry and frame rate by tier', () => {
    expect(heroProfile('low')).toEqual({ fps: 0, pixelRatio: 1, textureSize: 0, bevel: 0 });
    expect(heroProfile('medium')).toMatchObject({ fps: 30, pixelRatio: 1.5 });
    expect(heroProfile('high')).toMatchObject({ fps: 60, pixelRatio: 2 });
  });
});

describe('homepage scroll sequence', () => {
  it('releases while the hero is visible even on long feeds', () => {
    const anchors = stops(180, 2400, 5400, 6000);
    expect(anchors.release).toBeLessThan(90);
    expect(progress(anchors.release, anchors)).toBeCloseTo(.15);
    expect(progress(anchors.escape, anchors)).toBeCloseTo(.30);
    expect(progress(2400, anchors)).toBeCloseTo(.53);
    expect(progress(5400, anchors)).toBeCloseTo(.94);
  });

  it.each([1, 240, 1800, 8000])('clamps rubber-band overscroll and reverses across a %ipx feed', end => {
    const anchors = stops(350, 500, 1400, end);
    const samples = [-100, 0, anchors.release, anchors.escape, anchors.assembly, anchors.finish, end, end + 100];
    const values = samples.map(y => progress(y, anchors));
    expect(values).toEqual([...values].sort((a, b) => a - b));
    expect(values[0]).toBe(0);
    expect(values.at(-1)).toBe(1);
    const forward = values.map(pose);
    expect(samples.reverse().map(y => pose(progress(y, anchors)))).toEqual(forward.reverse());
  });

  it('keeps the lens dive, edge view and rear reveal inside the assembly opening', () => {
    const s = stops(180, 2000, 5200, 6000, 1400);
    expect(s.approach).toBeGreaterThan(1300);
    expect(s.reveal).toBeLessThan(2700);
    expect(progress(s.approach, s)).toBeCloseTo(.35);
    expect(progress(s.reveal, s)).toBeCloseTo(.75);
    expect(pose(.435)).toMatchObject({ macro: 1, cameras: 1, close: 0 });
    expect(pose(.61)).toMatchObject({ edge: 1, contacts: 1, optics: 0, macro: 0 });
    expect(pose(.75)).toMatchObject({ edge: 0, orbit: 1 });
  });

  it('can scrub back through each intermediate optical and assembly pose', () => {
    const s = stops(160, 720, 1450, 1700, 1300);
    const samples = Array.from({ length: 171 }, (_, i) => progress(i * 10, s));
    expect(samples).toEqual([...samples].sort((a, b) => a - b));
    const forward = samples.map(pose);
    for (const shot of forward) {
      expect(Object.values(shot).every(value => value >= 0 && value <= 1)).toBe(true);
    }
    expect(samples.reverse().map(pose)).toEqual(forward.reverse());
  });

  it('docks the same chip, closes the case and turns the display on last', () => {
    expect(pose(.15)).toMatchObject({ escape: 0, layers: 0, board: 0 });
    expect(pose(.31)).toMatchObject({ escape: 1, layers: 1, battery: 0 });
    expect(pose(.53)).toMatchObject({ dock: 1, layers: 0, board: 1, battery: 1, cameras: 1, close: 0 });
    expect(pose(.75)).toMatchObject({ close: 1, cover: 1, turn: 0, power: 0 });
    expect(pose(.94)).toMatchObject({ turn: 1, power: 1 });
  });
});
