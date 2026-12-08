import { describe, expect, it } from 'vitest';
import { ATLAS_SPECS, atlasChips } from '../src/lib/labs/silicon-atlas';

describe('Silicon Atlas', () => {
  it('lists ranked chips and spec-only chips', () => {
    const chips = atlasChips();
    expect(chips.some(c => c.name === 'Snapdragon 8 Elite Gen 5' && c.benchmarks !== null)).toBe(true);
    const g85 = chips.find(c => c.name === 'Helio G85');
    expect(g85?.benchmarks).toBeNull();
    expect(g85?.maker).toBe('MediaTek');
  });

  it('gives every spec a status and every non-unknown spec a source', () => {
    for (const [chip, specs] of Object.entries(ATLAS_SPECS)) {
      for (const [field, spec] of Object.entries(specs)) {
        if (field === 'aliases' || field === 'maker') continue;
        const s = spec as { status: string; source?: string };
        expect(['confirmed', 'rumoured', 'estimated', 'unknown'], `${chip}.${field}`).toContain(s.status);
        if (s.status !== 'unknown') expect(s.source, `${chip}.${field} needs a source`).toMatch(/^https:\/\//);
      }
    }
  });

  it('attaches measured efficiency curves where Geekerwan has them', () => {
    const sd = atlasChips().find(c => c.name === 'Snapdragon 8 Elite Gen 5');
    expect(sd?.efficiency.cpu?.points.length ?? 0).toBeGreaterThan(1);
  });
});
