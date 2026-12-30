import { expect, it } from 'vitest';
import { readFileSync } from 'node:fs';

it('keeps the old /interactive-leaks/simulate address as a public redirect', () => {
  const redirect = readFileSync(new URL('../src/pages/interactive-leaks/simulate.astro', import.meta.url), 'utf8');
  expect(redirect).toContain("Astro.redirect('/interactive-leaks', 302)");
});
