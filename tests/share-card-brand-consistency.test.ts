import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';

const page = readFileSync(new URL('../src/layouts/Page.astro', import.meta.url), 'utf8');
const simulator = readFileSync(new URL('../src/components/interactive-leaks/InteractiveLeaksSimulator.tsx', import.meta.url), 'utf8');
const logo = readFileSync(new URL('../public/assets/phonefuturist-mark.svg', import.meta.url), 'utf8');

describe('share card branding', () => {
  it('uses the monochrome mark in the masthead', () => {
    const headerLogo = readFileSync(new URL('../public/assets/phonefuturist-mark-mono.svg', import.meta.url), 'utf8');
    expect(page).toContain('src="/assets/phonefuturist-mark-mono.svg"');
    expect(headerLogo).toContain('<svg');
    expect(headerLogo).toContain('stroke="#000"');
  });

  it('uses the same full-color SVG for simulator preview and share card export', () => {
    const asset = '/assets/phonefuturist-mark.svg';
    expect(simulator).toContain(`brandLogo.src = '${asset}'`);
    expect(simulator).toContain(`src="${asset}"`);
    expect(logo).toContain('<svg');
  });

  it('keeps portrait export dimensions', () => {
    expect(simulator).toMatch(/canvas\.width\s*=\s*1080\s*;/);
    expect(simulator).toMatch(/canvas\.height\s*=\s*1350\s*;/);
  });

  it('fails clearly rather than silently exporting without the brand logo', () => {
    expect(simulator).toContain('PhoneFuturist logo could not be loaded for export.');
    expect(simulator).toContain('ctx.drawImage(brandLogo,');
  });
});
