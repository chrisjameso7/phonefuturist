/** Leaderboard runs as the team sees them: which count, which don't, and why. */
export const RUN_TABS = ['bench', 'volume', 'camera'] as const;
export type RunTab = typeof RUN_TABS[number];
export const isRunTab = (v: unknown): v is RunTab => RUN_TABS.includes(v as RunTab);

export type Run = {
  id: number; device: string; label: string; chip: string | null; a: number; b: number;
  charging: boolean; complete: boolean; integrity: 'verified' | 'unverified' | 'failed'; at: string; hidden: boolean;
};
type Row = Record<string, unknown>;

export function toRun(tab: RunTab, r: Row): Run {
  const bench = tab === 'bench';
  return {
    id: Number(r.id), device: String(r.device_key), label: String(r.device_label), chip: (r.chip as string) ?? null,
    a: Number(bench ? r.single_core : r.score_a), b: Number(bench ? r.multi_core : r.score_b),
    charging: r.charging === true, complete: bench ? Number(r.coverage) >= 0.8 : r.complete === true,
    integrity: r.integrity as Run['integrity'], at: String(r.submitted_at), hidden: r.hidden_at != null,
  };
}

/** Why a run is off the board, or null when it counts. */
export function heldBack(r: Run): string | null {
  if (r.hidden) return 'Hidden';
  if (r.integrity === 'failed') return 'Failed Google’s check';
  if (r.charging) return 'On a charger';
  if (!r.complete) return 'Not every test ran';
  return null;
}

const median = (v: number[]) => { const s = [...v].sort((x, y) => x - y); return s[Math.floor((s.length - 1) / 2)]; };
/** Runs that count but sit more than 30% away from the other runs of the same phone. */
export function unusual(runs: Run[]): Map<number, string> {
  const out = new Map<number, string>();
  const counted = runs.filter(r => !heldBack(r));
  for (const r of counted) {
    const others = counted.filter(o => o.device === r.device && o.id !== r.id);
    if (others.length < 2) continue;
    const usual = median(others.map(o => o.b || o.a)), off = (r.b || r.a) / usual - 1;
    if (Math.abs(off) > 0.3) out.set(r.id, `${Math.round(Math.abs(off) * 100)}% ${off > 0 ? 'above' : 'below'} the usual for this phone`);
  }
  return out;
}
