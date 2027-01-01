import type { APIRoute } from 'astro';
import { env, waitUntil } from 'cloudflare:workers';
import { serveMedia, type Bucket, type Images } from '../../../lib/media-serve';
import { settings } from '../../../lib/supabase';

export const GET: APIRoute = ({ params }) => {
  const config = settings();
  if (!config) return new Response('Unavailable.', { status: 503, headers: { 'Cache-Control': 'no-store' } });
  return serveMedia(params.size ?? '', params.path ?? '', {
    bucket: env.MEDIA as Bucket | undefined, images: env.IMAGES as Images | undefined,
    storage: config.url, fetch: (...request) => fetch(...request), later: waitUntil,
  });
};
