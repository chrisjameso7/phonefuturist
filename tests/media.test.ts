import { describe, expect, it, vi } from 'vitest';
import { mediaUrl } from '../src/lib/media-url';
import { serveMedia } from '../src/lib/media-serve';
import { keepStories, keptStories } from '../src/lib/story-backup';
const FILE = 'article-media/articles/2f92af6f-5630/179-371af838.png';
const STORED = 'https://fixture.supabase.co/storage/v1/object/public/' + FILE;

function setup(over: Record<string, unknown> = {}) {
  const store = new Map<string, { value: ArrayBuffer | string; type?: string }>(), work: Promise<unknown>[] = [];
  const bucket = {
    get: async (k: string) => { const o = store.get(k); return o ? { body: new Response(o.value).body!, httpMetadata: { contentType: o.type } } : null; },
    put: async (k: string, value: ArrayBuffer | string, o?: any) => { store.set(k, { value, type: o?.httpMetadata?.contentType }); },
  };
  const fetcher = vi.fn(async () => new Response('original', { headers: { 'content-type': 'image/png' } }));
  const images = { input: () => ({ transform: () => ({ output: async (o: any) => ({ response: () => new Response('small', { headers: { 'content-type': o.format } }) }) }) }) };
  return { store, work, bucket, fetcher, deps: { bucket, images, storage: 'https://fixture.supabase.co', fetch: fetcher as any, later: (w: Promise<unknown>) => { work.push(w); }, ...over } };
}
describe('photos come from our own address', () => {
  it('rewrites stored photos and leaves others alone', () => {
    expect(mediaUrl(STORED, 'card')).toBe('/media/card/' + FILE);
    for (const url of ['https://example.com/a.png', 'https://fixture.supabase.co/storage/v1/object/public/private/a.png']) expect(mediaUrl(url, 'card')).toBe(url);
  });
  it('asks Supabase once, whatever the size', async () => {
    const s = setup();
    for (const size of ['card', 'card', 'full', 'share']) {
      const r = await serveMedia(size, FILE, s.deps as any);
      expect(r.status).toBe(200); expect(await r.text()).toBe('small'); expect(r.headers.get('cache-control')).toContain('immutable');
      await Promise.all(s.work);
    }
    expect(s.fetcher).toHaveBeenCalledTimes(1);
    expect((await serveMedia('share', FILE, s.deps as any)).headers.get('content-type')).toBe('image/jpeg');
  });
  it('sends the original when it cannot be resized, still asking Supabase once', async () => {
    const s = setup({ images: { input: () => { throw new Error('9422'); } } });
    for (let i = 0; i < 2; i++) { const r = await serveMedia('card', FILE, s.deps as any); expect(await r.text()).toBe('original'); expect(r.headers.get('cache-control')).not.toContain('immutable'); await Promise.all(s.work); }
    expect(s.fetcher).toHaveBeenCalledTimes(1);
  });
  it('refuses anything that is not a public photo', async () => {
    const s = setup();
    for (const [size, path] of [['huge', FILE], ['toString', FILE], ['card', 'private/a.png'], ['card', 'avatars/../secret/a.png'], ['card', 'avatars/a.svg']])
      expect((await serveMedia(size, path, s.deps as any)).status).toBe(404);
    expect(s.fetcher).not.toHaveBeenCalled();
  });
  it('does not remember an outage as a missing photo', async () => {
    const s = setup({ fetch: async () => new Response('', { status: 402 }) });
    const r = await serveMedia('card', FILE, s.deps as any);
    expect(r.status).toBe(503); expect(r.headers.get('cache-control')).toBe('no-store'); expect(s.store.size).toBe(0);
  });
});
describe('stories stay readable without the database', () => {
  it('keeps lists and pages, and finds a story in the list', async () => {
    const s = setup(), story = { id: '1', canonical_path: '/news/a' } as any;
    keepStories(s.bucket, null, 0, null, [story], s.deps.later); await Promise.all(s.work);
    expect(await keptStories(s.bucket, null, 0, null)).toEqual([story]);
    expect(await keptStories(s.bucket, '/news/a', 0, null)).toEqual([story]);
    expect(await keptStories(s.bucket, '/news/b', 0, null)).toBeNull();
  });
});
