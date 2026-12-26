// All channels are functions of position, not elapsed scroll time. The same
// position always gives the same assembly, including Back and reverse scrubs.
export function ramp(value: number, start: number, end: number) {
  const t = Math.max(0, Math.min(1, (value - start) / (end - start)));
  return t * t * (3 - 2 * t);
}

export interface Stops {
  release: number;
  escape: number;
  approach: number;
  assembly: number;
  reveal: number;
  finish: number;
  end: number;
}

// Anchor the timeline to the content. A fixed fraction of document height would
// hide the hero before release on a long feed. Allow short/empty newsrooms too.
export function stops(heroHeight: number, assemblyY: number, finishY: number, scrollRange: number, windowHeight = heroHeight): Stops {
  const end = Math.max(1, scrollRange);
  const finish = Math.min(end * .98, Math.max(end * .66, finishY));
  const assembly = Math.min(finish * .88, Math.max(Math.min(end * .22, heroHeight * 2), assemblyY));
  const escape = Math.min(assembly * .54, heroHeight * 1.35);
  // Keep the macro and closing shots in the clear space between stories.
  const approach = assembly - Math.min((assembly - escape) * .86, windowHeight * .43);
  const reveal = assembly + Math.min((finish - assembly) * .86, windowHeight * .33);
  return { release: escape * .14, escape, approach, assembly, reveal, finish, end };
}

export function progress(y: number, s: Stops) {
  if (y <= s.release) return .15 * Math.max(0, y) / s.release;
  if (y <= s.escape) return .15 + .15 * (y - s.release) / (s.escape - s.release);
  if (y <= s.approach) return .30 + .05 * (y - s.escape) / (s.approach - s.escape);
  if (y <= s.assembly) return .35 + .18 * (y - s.approach) / (s.assembly - s.approach);
  if (y <= s.reveal) return .53 + .22 * (y - s.assembly) / (s.reveal - s.assembly);
  if (y <= s.finish) return .75 + .19 * (y - s.reveal) / (s.finish - s.reveal);
  return .94 + .06 * Math.min(1, (y - s.finish) / (s.end - s.finish));
}

export function pose(p: number) {
  return {
    escape: ramp(p, .15, .3),
    layers: ramp(p, .16, .31) * (1 - ramp(p, .32, .45)),
    dock: ramp(p, .30, .46),
    board: ramp(p, .30, .415),
    contacts: ramp(p, .38, .575),
    macro: ramp(p, .355, .435) * (1 - ramp(p, .435, .53)),
    optics: ramp(p, .40, .443) * (1 - ramp(p, .443, .515)),
    orbit: ramp(p, .445, .61),
    edge: ramp(p, .53, .61) * (1 - ramp(p, .61, .74)),
    battery: ramp(p, .38, .49),
    cameras: ramp(p, .32, .398),
    frame: ramp(p, .435, .52),
    display: ramp(p, .46, .535),
    close: ramp(p, .59, .70),
    cover: ramp(p, .538, .61) * .55 + ramp(p, .61, .72) * .45,
    turn: ramp(p, .75, .89),
    power: ramp(p, .86, .94),
  };
}

export type Pose = ReturnType<typeof pose>;
