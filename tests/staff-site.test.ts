import { beforeEach, describe, expect, it, vi } from 'vitest';
const mocks = vi.hoisted(() => ({ client: vi.fn() }));
vi.mock('../src/lib/supabase', () => ({ settings: () => ({}), serverClient: mocks.client }));
import { staffSite } from '../src/lib/staff/gate';
import { fromStudio, safeReturn, staffNav, staffRoute } from '../src/lib/staff/site';
import { heldBack, toRun, unusual, type Run } from '../src/lib/staff/runs';

const id = '8c14cb89-6a24-4545-a52b-09019e4017f0';
const access = (over = {}) => ({ active: true, verified: true, roles: ['admin'], mfa_required: false, aal: 'aal1', ...over });
async function visit(path: string, { signedIn = true, who = access(), method = 'GET', origin = 'https://staff.phonefuturist.com' } = {}) {
  mocks.client.mockReturnValue({ auth: { getUser: async () => ({ data: { user: signedIn ? { id } : null }, error: null }) }, rpc: async () => ({ data: who, error: null }) });
  const headers = new Headers(signedIn ? { cookie: 'sb-x-auth-token=s' } : {});
  if (method !== 'GET') headers.set('origin', origin);
  const request = new Request('https://staff.phonefuturist.com' + path, { method, headers });
  const next = vi.fn(async (_to?: string) => new Response('page'));
  const redirect = (location: string, status = 302) => new Response(null, { status, headers: { location } });
  const response = await staffSite({ request, url: new URL(request.url), cookies: {}, locals: {}, redirect } as never, next as never);
  return { response, next, to: response.headers.get('location') };
}
beforeEach(() => mocks.client.mockReset());

describe('staff address', () => {
  it('asks anyone signed out to sign in, and remembers the page', async () => {
    expect((await visit('/', { signedIn: false })).to).toBe('/sign-in');
    const { to, next } = await visit('/leaderboard?test=volume', { signedIn: false });
    expect(to).toBe('/sign-in?next=%2Fleaderboard%3Ftest%3Dvolume');
    expect(next).not.toHaveBeenCalled();
    for (const path of ['/studio/api', '/studio/media', '/account/api/avatar']) expect((await visit(path, { signedIn: false })).next).not.toHaveBeenCalled();
  });
  it('keeps out accounts without a role, unverified and suspended ones', async () => {
    for (const who of [access({ roles: [] }), access({ roles: ['moderator'] }), access({ verified: false }), access({ active: false })])
      expect((await visit('/access', { who })).next).toHaveBeenCalledWith('/staff/no-access');
  });
  it('finishes two-step sign-in before anything else', async () => {
    const who = access({ mfa_required: true });
    expect((await visit('/stories', { who })).to).toBe('/account');
    expect((await visit('/studio/api', { who })).to).toBe('/account');
    expect((await visit('/account', { who })).next).toHaveBeenCalledWith('/staff/account');
  });
  it('shows pages to the team, privately', async () => {
    const { next, response } = await visit('/stories/' + id);
    expect(next).toHaveBeenCalledWith('/staff/stories/' + id);
    expect(response.headers.get('cache-control')).toBe('private, no-store');
    expect(response.headers.get('x-robots-tag')).toContain('noindex');
    expect((await visit('/anything')).next).toHaveBeenCalledWith('/staff/not-found');
  });
  it('refuses posts from other sites', async () => {
    for (const origin of ['https://phonefuturist.com', 'https://evil.example']) expect((await visit('/access', { method: 'POST', origin })).response.status).toBe(403);
    expect((await visit('/access', { method: 'POST' })).next).toHaveBeenCalled();
  });
  it('maps the old Studio addresses', () => {
    expect(fromStudio('/studio/articles/' + id)).toBe('/stories/' + id);
    expect(fromStudio('/studio/')).toBe('/stories');
    expect(fromStudio('/studio/early-access')).toBe('/');
    expect(staffRoute('/studio/growth')).toEqual({ redirect: '/app' });
  });
  it('only returns to its own pages after sign-in', () => {
    expect(safeReturn('/leaderboard?show=held')).toBe('/leaderboard?show=held');
    for (const bad of ['https://evil.example', '//evil.example', '/\\evil.example', '/auth/signout', '', null]) expect(safeReturn(bad)).toBe('/');
  });
  it('shows each role only what it can open', () => {
    const links = (r: string) => staffNav([r]).flatMap(g => g.items.map(i => i.href));
    expect(links('writer')).toEqual(['/', '/stories', '/app', '/leaderboard']);
    expect(links('editor')).toContain('/leaderboard');
    expect(links('editor')).not.toContain('/access');
    expect(links('admin')).toContain('/access');
  });
});

describe('leaderboard runs', () => {
  const row = { id: 1, device_key: 'a06', device_label: 'Galaxy A06', chip: null, single_core: 460, multi_core: 1659, coverage: 1, charging: false, integrity: 'verified', submitted_at: '2026-12-30T00:00:00Z' };
  const run = (over: Partial<Run>) => ({ ...toRun('bench', row), ...over });
  it('says why a run is off the board', () => {
    expect(heldBack(toRun('bench', row))).toBeNull();
    expect(heldBack(toRun('bench', { ...row, charging: true }))).toBe('On a charger');
    expect(heldBack(toRun('bench', { ...row, coverage: 0.5 }))).toBe('Not every test ran');
    expect(heldBack(toRun('bench', { ...row, integrity: 'failed', charging: true }))).toBe('Failed Google’s check');
    expect(heldBack(toRun('bench', { ...row, hidden_at: '2026-12-30' }))).toBe('Hidden');
  });
  it('flags a run far from the others on the same phone, but never judges a phone with too few', () => {
    const runs = [run({ id: 1 }), run({ id: 2, b: 1700 }), run({ id: 3, b: 5000 })];
    expect([...unusual(runs).keys()]).toEqual([3]);
    expect(unusual(runs.slice(1)).size).toBe(0);
  });
});
