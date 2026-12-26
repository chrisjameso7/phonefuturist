export function publicPrefetch(request: Request) {
  if (!request.headers.has('cookie') && !request.headers.has('authorization')) return 'hover';
}

// An intent prefetch gets a short reuse window in this browser only. Ordinary
// navigations, authenticated requests and API responses remain non-storable.
export function pageCache(request: Request, response: Response, path: string) {
  const purpose = request.headers.get('sec-purpose') ?? request.headers.get('purpose');
  const eligible = purpose === 'prefetch' && request.method === 'GET'
    && publicPrefetch(request)
    && response.status === 200 && response.headers.get('content-type')?.startsWith('text/html')
    && !response.headers.has('set-cookie') && !response.headers.has('cache-control')
    && (/^\/(?:articles|labs|interactive-leaks)?$/.test(path)
      || /^\/(?:news|leaks|analysis|reports)\/[a-z0-9-]+$/.test(path));
  return eligible ? 'private, max-age=15, must-revalidate' : 'private, no-store';
}
