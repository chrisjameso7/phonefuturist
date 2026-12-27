// Millimetres. Origin at the middle of the display, +Y towards the rear,
// +Z towards USB-C. Envelope based on preliminary S27 Pro CAD reports.
// Internal clearances and package locations are a PhoneFuturist concept.
export const shell = { width: 73.77, length: 154.06, depth: 7.98, island: 12.23 };
export const mm = 3 / shell.width;
export const soc = { x: 18, z: -62, base: 3.26, width: 14.4, height: 1.16 };
export const screenWidth = 6.48 * 25.4 / Math.hypot(1, 19.5 / 9);
export const cameras = [
  { x: -21, z: -62, r: 8.85, kind: 'main' },
  { x: -21, z: -42.5, r: 8.35, kind: 'wide' },
  { x: -3, z: -59.8, r: 5.55, kind: 'flash' },
  { x: -3, z: -44.5, r: 5.6, kind: 'tele' },
] as const;

// The folded optical path runs across the notch under the application processor.
export const boardOutline = [
  [5, -72], [30, -72], [32, -70], [32, -30.5], [-12, -30.5],
  [-12, -37.5], [21, -37.5], [21, -51], [5, -51],
];
