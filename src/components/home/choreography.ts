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
  // Leave at least a third of the closing scroll for the turn and power-on.
  const approach = assembly - Math.min((assembly - escape) * .86, windowHeight * .37);
  const reveal = assembly + Math.min((finish - assembly) * 2 / 3, windowHeight * .335);
  return { release: escape * .14, escape, approach, assembly, reveal, finish, end };
}

// Leave a short hold between power-on and the top of PF Labs reaching the phone.
export function labsFinish(labsTop: number, height: number, header: number) {
  const available = Math.max(1, height - header);
  const middle = header + available / 2;
  const slot = Math.min(530, available * .72);
  const end = labsTop - middle;
  return { middle, slot, end, finish: end - slot / 2 - height * .1 };
}

export function progress(y: number, s: Stops) {
  if (y <= s.release) return .12 * Math.max(0, y) / s.release;
  if (y <= s.escape) return .12 + .16 * (y - s.release) / (s.escape - s.release);
  if (y <= s.approach) return .28 + .04 * (y - s.escape) / (s.approach - s.escape);
  if (y <= s.assembly) return .32 + .23 * (y - s.approach) / (s.assembly - s.approach);
  if (y <= s.reveal) return .55 + .25 * (y - s.assembly) / (s.reveal - s.assembly);
  if (y <= s.finish) return .8 + .15 * (y - s.reveal) / (s.finish - s.reveal);
  return .95 + .05 * Math.min(1, (y - s.finish) / (s.end - s.finish));
}

// A short, critically timed return after contact. Drive it from scroll rather
// than a running spring so a direction change unwinds the exact same path.
export function joint(p: number, start: number, end: number) {
  const contact = start + .82 * (end - start);
  return 1.008 * ramp(p, start, contact) - .008 * ramp(p, contact, end);
}

// The same contact beats drive both the layer transforms and the brief highlight on seating.
export const joints = {
  board: [.322, .382],
  dock: [.347, .414],
  thermal: [.362, .439],
  battery: [.408, .49],
  camera: [.46, .529],
  optics: [.505, .575],
  ports: [.539, .605],
  coil: [.566, .633],
  frame: [.591, .667],
  oled: [.639, .716],
  back: [.682, .787],
} as const;
export type Joint = keyof typeof joints;

export function lockPhase(p: number, name: Joint) {
  const [start, end] = joints[name];
  const contact = start + .82 * (end - start);
  return ramp(p, contact - .012, contact + .034);
}

export function pose(p: number) {
  return {
    escape: ramp(p, .12, .28),
    layers: ramp(p, .145, .28) * (1 - ramp(p, .34, .414)),
    separation: ramp(p, .155, .245),
    dock: joint(p, ...joints.dock),
    spread: ramp(p, .278, .425) * (1 - ramp(p, .59, .763)),
    solid: ramp(p, .741, .8),
    turn: ramp(p, .8, .912),
    power: ramp(p, .89, .95),
  };
}
