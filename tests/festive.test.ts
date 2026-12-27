import { describe, expect, it } from 'vitest';
import { festiveGreeting } from '../src/lib/festive';

const at = (day: string) => new Date(`${day}T12:00:00Z`);

describe('Seasonal dateline', () => {
  it('greets Christmas first, then the new year', () => {
    expect(festiveGreeting(at('2026-11-30'))).toBeNull();
    expect(festiveGreeting(at('2026-12-01'))).toContain('Merry Christmas');
    expect(festiveGreeting(at('2026-12-25'))).toContain('Merry Christmas');
    expect(festiveGreeting(at('2026-12-31'))).toContain('Happy New Year');
    expect(festiveGreeting(at('2027-01-07'))).toBeNull();
  });
});
