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
  const approach = assembly - Math.min((assembly - escape) * .86, windowHeight * .42);
  const reveal = assembly + Math.min((finish - assembly) * .86, windowHeight * .36);
  return { release: escape * .14, escape, approach, assembly, reveal, finish, end };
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

export function pose(p: number) {
  return {
    escape: ramp(p, .12, .28),
    layers: ramp(p, .13, .28) * (1 - ramp(p, .315, .38)),
    board: joint(p, .28, .346),
    contacts: ramp(p, .305, .366),
    dock: joint(p, .321, .393),
    glint: ramp(p, .373, .383) * (1 - ramp(p, .383, .408)),
    memory: joint(p, .376, .419),
    storage: joint(p, .388, .432),
    powerIC: joint(p, .401, .44),
    cooling: joint(p, .392, .427),
    spreader: joint(p, .404, .438),
    shields: joint(p, .432, .462),
    tray: joint(p, .405, .447),
    battery: joint(p, .419, .466),
    connector: joint(p, .455, .481),
    sensor: joint(p, .466, .5),
    prism: joint(p, .487, .51),
    cameras: joint(p, .475, .515),
    optics: ramp(p, .485, .516) * (1 - ramp(p, .519, .553)),
    glass: joint(p, .518, .559),
    speaker: joint(p, .534, .574),
    haptic: joint(p, .546, .586),
    port: joint(p, .558, .598),
    antenna: joint(p, .57, .61),
    flex: joint(p, .586, .622),
    wireless: joint(p, .569, .624),
    switches: joint(p, .607, .642),
    keys: joint(p, .633, .665),
    seal: joint(p, .613, .661),
    frame: joint(p, .602, .651),
    close: joint(p, .615, .666),
    display: joint(p, .635, .704),
    selfie: joint(p, .665, .709),
    bezel: joint(p, .689, .723),
    cover: .54 * ramp(p, .685, .723) + .46 * joint(p, .723, .768),
    screws: joint(p, .755, .8),
    macro: ramp(p, .46, .516) * (1 - ramp(p, .516, .573)),
    orbit: ramp(p, .52, .664),
    edge: ramp(p, .574, .666) * (1 - ramp(p, .666, .776)),
    turn: ramp(p, .80, .91),
    power: ramp(p, .887, .95),
  };
}

export type Pose = ReturnType<typeof pose>;
