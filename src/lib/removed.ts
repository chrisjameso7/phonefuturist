/** Accounts, Community and the Studio left phonefuturist.com in December 2026. What their old addresses do now. */
export type Removed = { moved: true } | { redirect: string } | null;
const under = (path: string, root: string) => path === root || path.startsWith(root + '/');

export function removedPage(raw: string): Removed {
  const path = raw.length > 1 ? raw.replace(/\/+$/, '') : raw;
  // Google Play needs a web page for deleting a PF Labs account.
  if (path === '/account/delete') return null;
  if (['/studio', '/account', '/login', '/forgot-password'].some(p => under(path, p))) return { moved: true };
  // App sign-in links finish on /auth/callback and /auth/reset. Everything else under /auth was for the website.
  if (under(path, '/auth') && path !== '/auth/callback' && path !== '/auth/reset') return { moved: true };
  if (under(path, '/creator') || path === '/join') return { redirect: '/' };
  if (['/interactive-leaks/explore', '/interactive-leaks/profile', '/interactive-leaks/simulation'].some(p => under(path, p))) return { redirect: '/interactive-leaks' };
  return null;
}
