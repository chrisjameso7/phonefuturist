import { describe, expect, it } from 'vitest';
import { pflabsRoute } from '../src/lib/labs/site';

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
});
