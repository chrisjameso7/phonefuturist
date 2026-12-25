// Keep the hero lightweight even on high-density screens. No tier uses postprocessing.
const profiles = {
  low:    { fps: 20, pixelRatio: 1,   textureSize: 512,  bevel: 1 },
  medium: { fps: 30, pixelRatio: 1.5, textureSize: 1024, bevel: 2 },
  high:   { fps: 60, pixelRatio: 2,   textureSize: 1024, bevel: 3 },
};

export function heroQuality(cores: number, memory: number | undefined, maxTexture: number, touch: boolean) {
  if (cores <= 4 || (memory !== undefined && memory <= 4) || maxTexture <= 4096) return 'low';
  if (touch || cores < 8 || maxTexture < 16384) return 'medium';
  return 'high';
}

export type HeroTier = keyof typeof profiles;
export function heroProfile(tier: HeroTier) {
  return profiles[tier];
}
