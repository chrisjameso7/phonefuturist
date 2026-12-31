import { readFileSync, statSync } from 'node:fs';
import { expect, it } from 'vitest';

const hero = readFileSync('src/components/home/HomeHero.astro', 'utf8');

it('renders the simulator link and silent hero without a scroll scene or spacer', () => {
  const home = readFileSync('src/components/NewsroomHome.astro', 'utf8');
  expect(hero).toContain('/interactive-leaks#simulator');
  expect(hero).not.toMatch(/client:|<canvas|Signature/);
  expect(home).toContain('<HomeHero />');
  expect(home).not.toMatch(/SignatureFrame|signature-stage|signature-live/);
  expect(hero).toMatch(/<video\s+muted loop playsinline preload="none"/);
  expect(hero).not.toMatch(/<video[^>]*\s(?:autoplay|src=)/);
  expect(hero).toContain('prefers-reduced-motion');
  expect(hero).toContain('IntersectionObserver');
  expect(hero).toContain('disconnectedCallback');
});

it('ships every local poster and playback asset, with a smaller mobile rendition', () => {
  const files = [...hero.matchAll(/(?:poster|data-small|data-large|data-webm)="(\/assets\/[^"]+)"/g)];
  expect(files).toHaveLength(4);
  for (const [, file] of files) expect(statSync('public' + file).size).toBeGreaterThan(0);
  expect(statSync('public/assets/s22-hero-mobile.mp4').size).toBeLessThan(
    statSync('public/assets/s22-hero.mp4').size,
  );
});
