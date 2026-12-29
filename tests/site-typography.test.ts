import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';

const source = (path: string) => readFileSync(new URL('../src/' + path, import.meta.url), 'utf8');

describe('website typography', () => {
  it('uses the shared Manrope family for story text and metadata', () => {
    const fonts = source('styles/editorial-fonts.css');
    const tokens = source('styles/editorial-tokens.css');
    expect(fonts).toMatch(/--font-ui:\s*['"]Manrope['"]/);
    for (const role of ['data', 'body', 'headline']) {
      expect(tokens).toMatch(new RegExp('--font-' + role + ':\\s*var\\(--font-ui\\)'));
    }
    expect(source('styles/newsroom.css')).toMatch(/\.story-meta\s*\{[^}]*var\(--font-data\)/);
  });

  it.each(['Page', 'LabsSite'])('loads the shared font in %s without obsolete font preloads', layout => {
    const page = source('layouts/' + layout + '.astro');
    expect(page).toContain('styles/editorial-fonts.css');
    expect(page.match(/href="\/fonts\/[^"]+"/g)).toEqual(['href="/fonts/manrope-latin.woff2"']);
  });
});
