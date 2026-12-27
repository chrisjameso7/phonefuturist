import type { APIRoute } from 'astro';
import { PFLABS_SITE } from '../../lib/labs/site';
export const prerender = false;
export const GET: APIRoute = () => new Response(
  `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${['/', '/leaderboard', '/support', '/privacy'].map(p => `<url><loc>${PFLABS_SITE}${p}</loc></url>`).join('\n')}\n</urlset>\n`,
  { headers: { 'content-type': 'application/xml; charset=utf-8', 'cache-control': 'public, max-age=3600' } });
