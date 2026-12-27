/** The PF Labs product site. It is served by this same project and lives at its own address. */
export const PFLABS_HOST = 'pflabs.phonefuturist.com';
export const PFLABS_SITE = `https://${PFLABS_HOST}`;
/** Where its pages sit in src/pages. */
export const PFLABS_ROOT = '/pflabs';
export const PLAY_STORE = 'https://play.google.com/store/apps/details?id=com.phonefuturist.labs';

/**
 * Where a PF Labs address on the news site moved to, or null for one that stays. The camera chart and
 * shared passports keep working where they are, because installed apps and sent links point at them.
 */
export function movedToPflabs(path: string): string | null {
  const clean = path.length > 1 ? path.replace(/\/+$/, '') : path;
  if (clean === '/labs/chart' || clean.startsWith('/labs/passport/')) return null;
  if (clean === '/labs/leaderboard') return PFLABS_SITE + '/leaderboard';
  if (clean === '/privacy/labs') return PFLABS_SITE + '/privacy';
  if (clean === '/labs' || clean.startsWith('/labs/') || clean === '/app' || clean === '/join') return PFLABS_SITE + '/';
  if (clean === PFLABS_ROOT || clean.startsWith(PFLABS_ROOT + '/')) return PFLABS_SITE + (clean.slice(PFLABS_ROOT.length) || '/');
  return null;
}

const PAGES = new Set(['/', '/leaderboard', '/privacy', '/support', '/sitemap.xml']);

/**
 * What to do with a request to the PF Labs address: show one of its pages, or send the reader to
 * the news site, which still owns everything else (accounts, stories, shared passports).
 */
export function pflabsRoute(path: string): { page: string } | { redirect: string } {
  const clean = path.length > 1 ? path.replace(/\/+$/, '') : path;
  if (PAGES.has(clean)) return { page: clean === '/' ? PFLABS_ROOT : PFLABS_ROOT + clean };
  // Addresses people may type or have saved.
  if (clean === '/labs' || clean === '/download' || clean === PFLABS_ROOT) return { redirect: '/' };
  if (clean === '/labs/leaderboard') return { redirect: '/leaderboard' };
  if (clean === '/chart') return { redirect: '/labs/chart' };
  return { redirect: 'https://phonefuturist.com' + path };
}
