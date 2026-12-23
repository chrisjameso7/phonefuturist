import type { APIRoute } from 'astro';
import { publishedArticles } from '../lib/publication';
import { isPublic, loadPhones } from '../lib/labs/phones';

export const prerender = false;

const SITE = 'https://phonefuturist.com';
const PAGES = ['/', '/articles', '/labs', '/labs/leaderboard', '/interactive-leaks', '/about', '/partners', '/newsletter', '/privacy'];
const xml = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

/** Every public page, for search engines: fixed pages, stories and phone score pages. */
export const GET: APIRoute = async () => {
  const urls: { path: string; updated?: string }[] = PAGES.map(path => ({ path }));
  for (let offset = 0; offset < 1200; offset += 30) {
    const { articles, unavailable } = await publishedArticles(null, offset);
    // A sitemap with stories missing would tell search engines they're gone.
    if (unavailable) return new Response('Unavailable', { status: 503, headers: { 'retry-after': '600' } });
    for (const a of articles) if (!a.withdrawn) urls.push({ path: a.canonical_path, updated: a.updated_at });
    if (articles.length < 30) break;
  }
  const phones = ((await loadPhones()) ?? []).filter(isPublic);
  if (phones.length) urls.push({ path: '/phones' }, ...phones.map(p => ({ path: `/phones/${p.slug}` })));
  const body = `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${urls.map(u =>
    `<url><loc>${xml(SITE + u.path)}</loc>${u.updated ? `<lastmod>${new Date(u.updated).toISOString()}</lastmod>` : ''}</url>`).join('\n')}\n</urlset>\n`;
  return new Response(body, { headers: { 'content-type': 'application/xml; charset=utf-8', 'cache-control': 'public, max-age=3600' } });
};
