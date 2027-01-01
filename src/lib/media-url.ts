/** Photos live in Supabase Storage but are served from our own address: /media/<size>/<bucket>/<path>.
 *  Supabase charges for traffic and Cloudflare doesn't, so public pages must never link to Storage directly. */
export const MEDIA_SIZES = {
  card: { width: 960, format: 'image/webp' },
  full: { width: 1600, format: 'image/webp' },
  // Link previews: some apps still don't show WebP.
  share: { width: 1200, format: 'image/jpeg' },
} as const;
export type MediaSize = keyof typeof MEDIA_SIZES;

const STORED = /^https:\/\/[a-z0-9]+\.supabase\.co\/storage\/v1\/object\/public\/([^?#]+)/;
const FILE = /^(?:article-media|avatars)\/(?:[A-Za-z0-9_-]+\/)*[A-Za-z0-9_-]+\.(?:jpe?g|png|webp|avif)$/;

export const isMediaFile = (path: string) => path.length <= 300 && FILE.test(path);

/** Our address for a stored photo. Any other image keeps the address it has. */
export function mediaUrl(url: string, size: MediaSize): string {
  const path = STORED.exec(url)?.[1];
  return path && isMediaFile(path) ? `/media/${size}/${path}` : url;
}
