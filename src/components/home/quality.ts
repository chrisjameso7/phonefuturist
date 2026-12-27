const profiles = {
  low:        { fps: 0,  pixelRatio: 1,    textureSize: 0,    bevel: 0 },
  lite:       { fps: 24, pixelRatio: 1,    textureSize: 512,  bevel: 1 },
  medium:     { fps: 24, pixelRatio: 1.25, textureSize: 512,  bevel: 1 },
  mobileLite: { fps: 30, pixelRatio: 1,    textureSize: 512,  bevel: 1 },
  mobile:     { fps: 60, pixelRatio: 1.25, textureSize: 512,  bevel: 1 },
  high:       { fps: 60, pixelRatio: 2,    textureSize: 2048, bevel: 3 },
};

export function heroQuality(cores: number, memory: number | undefined, maxTexture: number, mobile: boolean,
  floatTargets = true, frameMs = 0) {
  if (cores < 4 || (memory !== undefined && memory < 4) || maxTexture < 4096 || frameMs > 55) return 'low';
  // A fast phone can earn more frames, never the desktop graphics pipeline.
  const limited = cores === 4 || memory === 4 || maxTexture < 8192 || frameMs > 32;
  if (mobile) return limited || cores < 8 || frameMs > 21 ? 'mobileLite' : 'mobile';
  if (limited) return 'lite';
  if (!floatTargets || cores < 8 || maxTexture < 16384 || frameMs > 21) return 'medium';
  return 'high';
}

export type HeroTier = keyof typeof profiles;
export type LiveTier = Exclude<HeroTier, 'low'>;
export function heroProfile(tier: HeroTier) {
  return profiles[tier];
}

export function bufferSize(tier: LiveTier, w: number, h: number, dpr: number, scale: number, mobile: boolean) {
  // Also enforce the cap during a viewport change before the media query fires.
  const budget = tier === 'high' && (mobile || w < 1024) ? 'mobile' : tier;
  const ceiling = budget === 'high' ? 3840 * 2160 : budget === 'lite' ? 500_000 : 1_200_000;
  const ratio = Math.min(dpr, profiles[budget].pixelRatio, Math.sqrt(ceiling / (w * h)),
    3840 / Math.max(w, h), 2160 / Math.min(w, h)) * scale;
  const pixels = budget === 'mobile' || budget === 'mobileLite' ? Math.floor : Math.round;
  return [Math.max(1, pixels(w * ratio)), Math.max(1, pixels(h * ratio))];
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

// Count rendered intervals during motion only. Keep sampling after the hero:
// the camera close-up may be the first expensive second on a long feed.
export function scrollFrameGuard() {
  let elapsed = 0, frames = 0;
  return (delta: number) => {
    if (delta <= 0) return false;
    elapsed += delta;
    frames++;
    if (elapsed < 1000) return false;
    const slow = frames * 1000 < 45 * elapsed - .001;
    elapsed = frames = 0;
    return slow;
  };
}
