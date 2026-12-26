import { describe, expect, it } from 'vitest';
import { pageCache } from '../src/lib/page-cache';

const policy = (path: string, headers: Record<string, string> = {}, init: ResponseInit = {}) =>
  pageCache(new Request('https://phonefuturist.com' + path, { headers: { 'sec-purpose': 'prefetch', ...headers } }),
    new Response(null, { headers: { 'content-type': 'text/html; charset=utf-8' }, ...init }), path);

describe('private navigation prefetch', () => {
  it.each(['/', '/articles', '/leaks/example-1', '/labs', '/interactive-leaks'])('briefly reuses anonymous HTML for %s', path => {
    expect(policy(path)).toBe('private, max-age=15, must-revalidate');
  });
  it.each(['/account', '/studio', '/auth/reset', '/api/labs', '/news/story/preview'])('does not cache %s', path => {
    expect(policy(path)).toBe('private, no-store');
  });
  it('does not store navigations, credentials, failures or explicit cache policies', () => {
    expect(policy('/', { 'sec-purpose': '' })).toBe('private, no-store');
    expect(policy('/', { cookie: 'session=example' })).toBe('private, no-store');
    expect(policy('/', { authorization: 'Bearer example' })).toBe('private, no-store');
    expect(policy('/', {}, { status: 503 })).toBe('private, no-store');
    for (const header of ['set-cookie', 'cache-control']) {
      expect(policy('/', {}, { headers: { 'content-type': 'text/html', [header]: 'example' } })).toBe('private, no-store');
    }
  });
});
