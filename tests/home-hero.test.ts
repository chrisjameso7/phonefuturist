import { describe, expect, it } from 'vitest';
import { heroProfile, heroQuality } from '../src/components/home/quality';

describe('homepage graphics budget', () => {
  it('limits rendering when any one hardware constraint is present', () => {
    expect(heroQuality(4, 8, 16384, false)).toBe('low');
    expect(heroQuality(8, 4, 16384, false)).toBe('low');
    expect(heroQuality(8, 8, 4096, false)).toBe('low');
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
