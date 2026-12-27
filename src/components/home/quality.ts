// Lite is the lower-memory variant of the 24 fps path. Neither variant needs
// a studio map, shadow map, sharpening buffer or high-resolution downloads.
const profiles = {
  low:    { fps: 0,  pixelRatio: 1,    textureSize: 0,    bevel: 0 },
  lite:   { fps: 24, pixelRatio: 1,    textureSize: 512,  bevel: 1 },
  medium: { fps: 24, pixelRatio: 1.25, textureSize: 1024, bevel: 2 },
  high:   { fps: 60, pixelRatio: 2,    textureSize: 2048, bevel: 3 },
};

export function heroQuality(cores: number, memory: number | undefined, maxTexture: number, touch: boolean,
  floatTargets = true, frameMs = 0) {
  if (cores < 4 || (memory !== undefined && memory < 4) || maxTexture < 4096 || frameMs > 55) return 'low';
  if (cores === 4 || memory === 4 || maxTexture < 8192 || frameMs > 32) return 'lite';
  if (!floatTargets || cores < 8 || maxTexture < 16384 || frameMs > 21 ||
    (touch && (!memory || memory < 8 || frameMs > 18))) return 'medium';
  return 'high';
}

export type HeroTier = keyof typeof profiles;
export type LiveTier = Exclude<HeroTier, 'low'>;
export function heroProfile(tier: HeroTier) {
  return profiles[tier];
}

export function bufferSize(tier: LiveTier, w: number, h: number, dpr: number, scale: number, touch: boolean) {
  const ceiling = tier === 'high' ? (touch ? 2_400_000 : 3840 * 2160) : tier === 'lite' ? 500_000 : 1_200_000;
  const ratio = Math.min(dpr, profiles[tier].pixelRatio, Math.sqrt(ceiling / (w * h)),
    3840 / Math.max(w, h), 2160 / Math.min(w, h)) * scale;
  return [Math.max(1, Math.round(w * ratio)), Math.max(1, Math.round(h * ratio))];
}

// Change resolution only after sustained pressure. Ignore idle gaps and wait
// longer before upgrading so one good frame can't cause resize oscillation.
export function resolutionController() {
  let slow = 0, fast = 0, step = 0;
  return (elapsed: number) => {
    slow = elapsed > 20 ? slow + 1 : Math.max(0, slow - 1);
    fast = elapsed > 0 && elapsed < 18 ? fast + 1 : 0;
    if (slow >= 12 && step < 5) {
      step++;
      slow = 0;
    } else if (fast >= 150 && step > 0) {
      step--;
      fast = 0;
    }
    return 1 - step * .1;
  };
}

// Preserve fractional deadlines (24 Hz on a 60 Hz screen alternates two and
// three refreshes). Discard missed frames instead of catching up after idle.
export function deadline(now: number, next: number, interval: number) {
  return !next || now - next >= interval ? now + interval : next + interval;
}
