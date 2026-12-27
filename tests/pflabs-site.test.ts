import { describe, expect, it } from 'vitest';
import { movedToPflabs, pflabsRoute } from '../src/lib/labs/site';

describe('PF Labs address', () => {
  it('shows its own pages', () => {
    expect(pflabsRoute('/')).toEqual({ page: '/pflabs' });
    expect(pflabsRoute('/privacy/')).toEqual({ page: '/pflabs/privacy' });
    expect(pflabsRoute('/leaderboard')).toEqual({ page: '/pflabs/leaderboard' });
  });
  it('sends old addresses to the new ones', () => {
    expect(pflabsRoute('/labs/leaderboard')).toEqual({ redirect: '/leaderboard' });
    expect(pflabsRoute('/chart')).toEqual({ redirect: '/labs/chart' });
  });
  it('leaves everything else to the news site, and never to another host', () => {
    expect(pflabsRoute('/account')).toEqual({ redirect: 'https://phonefuturist.com/account' });
    expect(pflabsRoute('//evil.example')).toEqual({ redirect: 'https://phonefuturist.com//evil.example' });
  });
  it('moves the old PF Labs pages but keeps what apps and sent links use', () => {
    const site = 'https://pflabs.phonefuturist.com';
    expect(movedToPflabs('/labs')).toBe(site + '/');
    expect(movedToPflabs('/labs/leaderboard/')).toBe(site + '/leaderboard');
    expect(movedToPflabs('/privacy/labs')).toBe(site + '/privacy');
    expect(movedToPflabs('/pflabs/support')).toBe(site + '/support');
    for (const p of ['/labs/chart', '/labs/passport/abc', '/privacy', '/', '/laboratory', '/api/labs/app-results', '/api/app/pro']) expect(movedToPflabs(p)).toBeNull();
  });
});
