import { describe, expect, it } from 'vitest';
import { chapterAt, countAt } from '../src/lib/labs/site-motion';

describe('PF Labs home scenes', () => {
  it('counts to the setting, then to what was really recorded', () => {
    expect(countAt(0)).toEqual({ second: false, lit: 0, text: '0' });
    expect(countAt(0.35)).toEqual({ second: false, lit: 30, text: '30' });
    expect(countAt(1)).toEqual({ second: true, lit: 30, text: '22.9' });
  });
  it('never shows two chapters of words at once, and always has a screen in the phone', () => {
    for (let p = 0; p <= 1; p += 0.005) {
      const now = [0, 1, 2, 3, 4].map(i => chapterAt(p, i, 5));
      expect(now.filter(c => c.o > 0).length).toBeLessThanOrEqual(1);
      expect(now.some(c => c.screen === 1)).toBe(true);
    }
    expect(chapterAt(1, 4, 5)).toEqual({ screen: 1, o: 1, y: 0 });
  });
});
