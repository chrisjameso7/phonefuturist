import type { APIRoute } from 'astro';

export const prerender = false;

const MAX_BYTES = 25_000_000;
const CHUNK = 64 * 1024;

// Speed test for the PF Labs app.
// GET ?ping → tiny reply for latency. GET ?bytes=N → N random bytes (incompressible, never cached).
// POST → reads and discards the upload, replies with the byte count.
export const GET: APIRoute = ({ url }) => {
  const headers = { 'cache-control': 'no-store', 'content-type': 'application/octet-stream' };
  if (url.searchParams.has('ping')) return new Response('pong', { headers: { ...headers, 'content-type': 'text/plain' } });
  const bytes = Math.min(Math.max(Number(url.searchParams.get('bytes')) || 0, 0), MAX_BYTES);
  if (!bytes) return new Response('Ask for 1 to 25000000 bytes.', { status: 400 });
  const block = crypto.getRandomValues(new Uint8Array(CHUNK));
  let sent = 0;
  const body = new ReadableStream<Uint8Array>({
    pull(controller) {
      if (sent >= bytes) { controller.close(); return; }
      const n = Math.min(CHUNK, bytes - sent);
      controller.enqueue(n === CHUNK ? block : block.subarray(0, n));
      sent += n;
    },
  });
  return new Response(body, { headers: { ...headers, 'content-length': String(bytes) } });
};

export const POST: APIRoute = async ({ request }) => {
  const reader = request.body?.getReader();
  if (!reader) return new Response(JSON.stringify({ bytes: 0 }), { headers: { 'content-type': 'application/json' } });
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.length;
    if (total > MAX_BYTES) { await reader.cancel(); return new Response(JSON.stringify({ error: 'Too large.' }), { status: 413 }); }
  }
  return new Response(JSON.stringify({ bytes: total }), { headers: { 'content-type': 'application/json', 'cache-control': 'no-store' } });
};
