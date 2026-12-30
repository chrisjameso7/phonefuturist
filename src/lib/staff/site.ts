/** The team's own site. Same project as phonefuturist.com, at its own address. */
export const STAFF_HOST = 'staff.phonefuturist.com';
export const STAFF_SITE = `https://${STAFF_HOST}`;
/** The Worker's own address. Staff opens here too, so the team can get in if the custom domain has a problem. */
export const STAFF_BACKUP = 'phonefuturist-dev.phonefuturist.workers.dev';
/** Browsers send *.localhost to this machine, so the staff site can be opened while developing. */
export const isStaffHost = (host: string) => host === STAFF_HOST || host === STAFF_BACKUP || host === 'staff.localhost';

const PAGES = new Set(['/', '/stories', '/stories/new', '/newsletter', '/app', '/leaderboard', '/people', '/access', '/account', '/account/password', '/sign-in', '/forgot-password']);
/** Reachable without a session. */
export const OPEN_PAGES = new Set(['/sign-in', '/forgot-password']);
const ENDPOINTS = ['/studio/api', '/studio/api/team', '/studio/api/team-image', '/studio/media', '/studio/newsletter/preview', '/account/api/creator-profile', '/account/api/avatar'];
const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

/** Where an old Studio address lives now. */
export function fromStudio(path: string): string {
  const clean = path.replace(/\/+$/, '');
  if (clean === '/studio/new') return '/stories/new';
  const story = clean.match(/^\/studio\/articles\/([^/]+)$/);
  if (story && UUID.test(story[1])) return '/stories/' + story[1];
  const same: Record<string, string> = { '/studio': '/stories', '/studio/newsletter': '/newsletter', '/studio/team': '/people', '/studio/access': '/access', '/studio/growth': '/app' };
  return same[clean] ?? '/';
}

export type StaffRoute = { page: string; clean: string } | { through: true } | { redirect: string } | null;

/** What a request to the staff address gets: a page from src/pages/staff, an endpoint, or a new address. */
export function staffRoute(path: string): StaffRoute {
  const clean = path.length > 1 ? path.replace(/\/+$/, '') : path;
  if (PAGES.has(clean)) return { page: clean === '/' ? '/staff' : '/staff' + clean, clean };
  const story = clean.match(/^\/stories\/([^/]+)$/);
  if (story && UUID.test(story[1])) return { page: '/staff' + clean, clean };
  if (ENDPOINTS.includes(clean) || clean.startsWith('/auth/')) return { through: true };
  if (clean === '/login') return { redirect: '/sign-in' };
  if (clean === '/account/security') return { redirect: '/account' };
  if (clean === '/studio' || clean.startsWith('/studio/')) return { redirect: fromStudio(clean) };
  return null;
}

/** A path on this site to return to after signing in, or the Overview. */
export function safeReturn(value: string | null | undefined): string {
  const v = (value ?? '').trim();
  return /^\/(?![/\\])[^\\\s]*$/.test(v) && !v.startsWith('/auth') && !v.startsWith('/sign-in') ? v : '/';
}

export type Access = { active: boolean; verified: boolean; roles: string[]; mfa_required: boolean; aal: string; mfa_exception?: boolean; can_manage_mfa_exceptions?: boolean };
export const isStaff = (roles: string[]) => roles.some(r => ['writer', 'editor', 'publisher', 'admin'].includes(r));
/** Editors, publishers and admins see PF Labs numbers; writers only their stories. */
export const canSeeLabs = (roles: string[]) => roles.some(r => ['editor', 'publisher', 'admin'].includes(r));
export const isAdmin = (roles: string[]) => roles.includes('admin');

export type NavItem = { href: string; label: string };
export function staffNav(roles: string[]): { title: string | null; items: NavItem[] }[] {
  const labs = canSeeLabs(roles), admin = isAdmin(roles);
  return [
    { title: null, items: [{ href: '/', label: 'Overview' }] },
    { title: 'Newsroom', items: [{ href: '/stories', label: 'Stories' }, ...(admin ? [{ href: '/newsletter', label: 'Newsletter' }] : [])] },
    ...(labs ? [{ title: 'PF Labs', items: [{ href: '/app', label: 'App users' }, { href: '/leaderboard', label: 'Leaderboard' }] }] : []),
    ...(admin ? [{ title: 'Team', items: [{ href: '/people', label: 'People' }, { href: '/access', label: 'Access' }] }] : []),
  ];
}
