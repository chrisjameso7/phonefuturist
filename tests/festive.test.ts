import { describe, expect, it } from 'vitest';
import { festiveGreeting, isFestive } from '../src/lib/festive';

const at = (day: string) => new Date(`${day}T12:00:00Z`);

describe('Christmas lights', () => {
  it('go up on 1 December and come down after 6 January', () => {
    expect(['2026-11-30', '2026-12-01', '2026-12-25', '2027-01-06', '2027-01-07'].map(d => isFestive(at(d)))).toEqual([false, true, true, true, false]);
  });
  it('greet Christmas first, then the new year', () => {
    expect(festiveGreeting(at('2026-12-25'))).toContain('Merry Christmas');
    expect(festiveGreeting(at('2026-12-31'))).toContain('Happy New Year');
    expect(festiveGreeting(at('2027-01-07'))).toBeNull();
  });
});
