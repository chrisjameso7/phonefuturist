import { MEDIA_SIZES, isMediaFile, type MediaSize } from './media-url';

type Stored = { body: ReadableStream; httpMetadata?: { contentType?: string } };
export type Bucket = {
  get(key: string): Promise<Stored | null>;
  put(key: string, value: ArrayBuffer | string, options?: { httpMetadata?: { contentType?: string } }): Promise<unknown>;
};
export type Images = { input(stream: ReadableStream): { transform(o: object): { output(o: object): Promise<{ response(): Response }> } } };
export type MediaDeps = { bucket?: Bucket; images?: Images; storage: string; fetch: typeof fetch; later(work: Promise<unknown>): void };

const MAX_BYTES = 20 * 1024 * 1024;
const YEAR = 'public, max-age=31536000, immutable';
const SHORT = 'public, max-age=3600';

function reply(body: BodyInit, type: string, cache: string) {
  return new Response(body, { headers: {
    'Content-Type': type, 'Cache-Control': cache, 'X-Content-Type-Options': 'nosniff', 'Content-Security-Policy': "default-src 'none'",
  } });
}
const missing = () => new Response('Not found.', { status: 404, headers: { 'Cache-Control': 'public, max-age=60' } });
const stream = (bytes: ArrayBuffer) => new Response(bytes).body!;

/** The resized copy, or the original from R2, or the original from Supabase, which then never has to send it again. */
export async function serveMedia(size: string, path: string, deps: MediaDeps): Promise<Response> {
  if (!Object.hasOwn(MEDIA_SIZES, size) || !isMediaFile(path)) return missing();
  const { bucket, images, later } = deps;
  const { width, format } = MEDIA_SIZES[size as MediaSize];
  const key = `${size}/${path}`, originalKey = `original/${path}`;
  const save = (name: string, bytes: ArrayBuffer, type: string) => {
    if (bucket) later(bucket.put(name, bytes, { httpMetadata: { contentType: type } }).catch(() => console.error('media_save_failed')));
  };
  const read = (name: string) => bucket ? bucket.get(name).catch(() => null) : Promise.resolve(null);

  const ready = await read(key);
  if (ready) return reply(ready.body, ready.httpMetadata?.contentType ?? format, YEAR);

  const kept = await read(originalKey);
  let bytes: ArrayBuffer, type: string;
  if (kept) {
    bytes = await new Response(kept.body).arrayBuffer();
    type = kept.httpMetadata?.contentType ?? 'application/octet-stream';
  } else {
    const source = await deps.fetch(`${deps.storage}/storage/v1/object/public/${path}`).catch(() => null);
    if (!source?.ok) { await source?.body?.cancel(); return source && source.status < 500 && source.status !== 402 && source.status !== 429 ? missing() : new Response('Unavailable.', { status: 503, headers: { 'Cache-Control': 'no-store' } }); }
    type = source.headers.get('content-type')?.split(';')[0] ?? '';
    if (!/^image\/(?:jpeg|png|webp|avif)$/.test(type)) { await source.body?.cancel(); return missing(); }
    bytes = await source.arrayBuffer();
    if (bytes.byteLength > MAX_BYTES) return missing();
    save(originalKey, bytes, type);
  }

  if (images) try {
    const made = (await images.input(stream(bytes))
      .transform({ width, fit: 'scale-down', ...(format === 'image/jpeg' ? { background: '#ffffff' } : {}) })
      .output({ format, quality: 82 })).response();
    const small = await made.arrayBuffer();
    if (made.ok && small.byteLength) { save(key, small, format); return reply(small, format, YEAR); }
  } catch { console.error('media_resize_failed'); }
  // The full photo is better than none. Kept briefly so a smaller copy can replace it.
  return reply(bytes, type, SHORT);
}
