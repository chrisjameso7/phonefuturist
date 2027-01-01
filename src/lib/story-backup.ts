import type { Bucket } from './media-serve';
import type { PublishedArticle } from './editorial';

/** A copy of the published stories in R2, so the site can still be read when the database can't be reached. */
const EVERY = 10 * 60_000;
const saved = new Map<string, number>();
const listKey = (offset: number, section: string | null) => `stories/list/${section ?? 'all'}/${offset}.json`;
const pageKey = (path: string) => `stories/page${path}.json`;

export function keepStories(bucket: Bucket | undefined, path: string | null, offset: number, section: string | null, articles: PublishedArticle[], later: (w: Promise<unknown>) => void, now = Date.now()) {
  if (!bucket || !articles.length) return;
  const key = path ? pageKey(path) : listKey(offset, section);
  if (now - (saved.get(key) ?? -Infinity) < EVERY) return;
  if (saved.size > 500) saved.clear();
  saved.set(key, now);
  later(bucket.put(key, JSON.stringify(articles), { httpMetadata: { contentType: 'application/json' } }).catch(() => { saved.delete(key); }));
}

export async function keptStories(bucket: Bucket | undefined, path: string | null, offset: number, section: string | null): Promise<PublishedArticle[] | null> {
  if (!bucket) return null;
  const read = async (key: string) => {
    try { const copy = await bucket.get(key); return copy ? await new Response(copy.body).json() as PublishedArticle[] : null; } catch { return null; }
  };
  if (!path) return read(listKey(offset, section));
  const page = await read(pageKey(path));
  if (page) return page;
  const match = (await read(listKey(0, null)))?.find(article => article.canonical_path === path);
  return match ? [match] : null;
}
