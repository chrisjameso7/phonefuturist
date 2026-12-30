import { readFileSync } from 'node:fs';
import { expect, it } from 'vitest';

it('keeps the branded chip in the hero without mounting a scroll scene or spacer', () => {
  const hero = readFileSync('src/components/home/HomeHero.astro', 'utf8');
  const home = readFileSync('src/components/NewsroomHome.astro', 'utf8');
  expect(hero).toContain('/assets/home-chip.webp');
  expect(hero).toContain('/interactive-leaks#simulator');
  expect(hero).not.toMatch(/client:|<canvas|Signature/);
  expect(home).toContain('<HomeHero />');
  expect(home).not.toMatch(/SignatureFrame|signature-stage|signature-live/);
});
