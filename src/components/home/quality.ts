// Low keeps the hero poster. Lite runs the same choreography at a lower cost.
const profiles = {
  low:    { fps: 0,  pixelRatio: 1,   textureSize: 0,    bevel: 0 },
  lite:   { fps: 24, pixelRatio: 1,   textureSize: 512,  bevel: 1 },
  medium: { fps: 30, pixelRatio: 1.5, textureSize: 1024, bevel: 2 },
  high:   { fps: 60, pixelRatio: 2,   textureSize: 1024, bevel: 3 },
};

export function heroQuality(cores: number, memory: number | undefined, maxTexture: number, touch: boolean, floatTargets = true) {
  if (cores < 4 || (memory !== undefined && memory < 4) || maxTexture < 4096) return 'low';
  // Browser hardware hints can be rounded down. Try a bounded WebGL2 scene
  // at the old cutoffs instead of excluding those phones outright.
  if (cores === 4 || memory === 4 || maxTexture < 8192) return 'lite';
  if (!floatTargets || touch || cores < 8 || maxTexture < 16384) return 'medium';
  return 'high';
}

export type HeroTier = keyof typeof profiles;
export function heroProfile(tier: HeroTier) {
  return profiles[tier];
}
