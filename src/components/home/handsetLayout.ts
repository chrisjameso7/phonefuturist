// Concept dimensions in mm. Origin at the display centre, +Z towards USB-C.
export const shell = { width: 73.77, length: 154.06, depth: 7.98 };
export const mm = 3 / shell.width;
export const soc = { x: 18, z: -62, width: 14.4 };
export const screenWidth = 6.48 * 25.4 / Math.hypot(1, 19.5 / 9);
export const cameras = [
  { x: -21, z: -62, r: 8.85, kind: 'main' },
  { x: -21, z: -42.5, r: 8.35, kind: 'wide' },
  { x: -3, z: -59.8, r: 5.55, kind: 'flash' },
  { x: -3, z: -44.5, r: 5.6, kind: 'tele' },
] as const;

// Shared by the offline SVG packer and the WebGL quads. Each tile has padding
// for mipmaps. Last two values locate its centre on the common drawing datum.
export const sheet = 320;
export const tiles = {
  oled:    [0,   0,   80, 160, 0, 0],
  frame:   [80,  0,   80, 160, 0, 0],
  back:    [160, 0,   80, 160, 0, 0],
  front:   [240, 0,   80, 160, 0, 0],
  battery: [0,   160, 80, 112, 0, 12],
  ports:   [0,   272, 80, 48,  0, 56],
  board:   [80,  160, 80, 64,  0, -49],
  thermal: [80,  224, 80, 72,  0, -43],
  camera:  [160, 160, 80, 56,  0, -52],
  optics:  [160, 216, 80, 56,  0, -52],
  mark:    [160, 272, 80, 48,  0, 0],
  pins:    [240, 160, 40, 40,  0, 0],
  substrate: [280, 160, 40, 40, 0, 0],
  interposer: [240, 200, 40, 40, 0, 0],
  die:     [280, 200, 40, 40,  0, 0],
  coil:    [240, 240, 80, 80,  0, 10],
} as const;
export type Tile = keyof typeof tiles;
