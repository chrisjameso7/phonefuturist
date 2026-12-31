import type { APIRoute } from 'astro';
import { pageSize, searchPage } from '../../lib/article-search';
import { publishedArticles } from '../../lib/publication';

export const prerender = false;

// Search text stays in the browser. Use the same anonymous public feed as
// the newsroom, with one bounded page per request and no article bodies.
export const GET: APIRoute = async ({ url }) => {
  const offset = Number(url.searchParams.get('offset') ?? 0);
  if (!Number.isSafeInteger(offset) || offset < 0 || offset > 100000 || offset % pageSize !== 0) {
    return new Response(null, { status: 400 });
  }
  try {
    const { articles, unavailable } = await publishedArticles(null, offset);
    if (!unavailable) return Response.json(searchPage(articles, offset));
  } catch {
    // A transient fetch failure must not be presented as a valid empty result.
  }
  return new Response(null, { status: 503 });
};
