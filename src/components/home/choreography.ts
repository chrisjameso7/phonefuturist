// All channels are functions of position, not elapsed scroll time. The same
// position always gives the same assembly, including Back and reverse scrubs.
export function ramp(value: number, start: number, end: number) {
  const t = Math.max(0, Math.min(1, (value - start) / (end - start)));
  return t * t * (3 - 2 * t);
}

export interface Stops {
  release: number;
  escape: number;
  assembly: number;
  finish: number;
  end: number;
}

// Anchor the timeline to the content. A fixed fraction of document height would
// hide the hero before release on a long feed. Allow short/empty newsrooms too.
export function stops(heroHeight: number, assemblyY: number, finishY: number, scrollRange: number): Stops {
  const end = Math.max(1, scrollRange);
  const finish = Math.min(end * .98, Math.max(end * .66, finishY));
  const assembly = Math.min(finish * .8, Math.max(end * .22, assemblyY));
  const escape = Math.min(assembly * .54, heroHeight * 1.35);
  return { release: escape * .14, escape, assembly, finish, end };
}

export function progress(y: number, s: Stops) {
  if (y <= s.release) return .15 * Math.max(0, y) / s.release;
  if (y <= s.escape) return .15 + .15 * (y - s.release) / (s.escape - s.release);
  if (y <= s.assembly) return .30 + .23 * (y - s.escape) / (s.assembly - s.escape);
  if (y <= s.finish) return .53 + .41 * (y - s.assembly) / (s.finish - s.assembly);
  return .94 + .06 * Math.min(1, (y - s.finish) / (s.end - s.finish));
}

export function pose(p: number) {
  return {
    escape: ramp(p, .15, .3),
    layers: ramp(p, .16, .31) * (1 - ramp(p, .32, .45)),
    dock: ramp(p, .30, .46),
    board: ramp(p, .30, .42),
    battery: ramp(p, .38, .49),
    cameras: ramp(p, .43, .52),
    frame: ramp(p, .435, .52),
    display: ramp(p, .46, .535),
    close: ramp(p, .55, .70),
    cover: ramp(p, .61, .75),
    turn: ramp(p, .75, .89),
    power: ramp(p, .86, .94),
  };
}

export type Pose = ReturnType<typeof pose>;
