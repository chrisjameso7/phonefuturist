import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { forwardReceivedEmail, verifyWebhook, webhookSigningSecret, type InboundConfig } from '../../lib/inbound-email';
import { NEWSLETTER_TEST_ADDRESS } from '../../lib/newsletter-template';

export const prerender = false;

const ENDPOINT = 'https://phonefuturist.com/api/inbound-email';
const text = (value: unknown) => (typeof value === 'string' && value ? value : null);

async function settings(): Promise<InboundConfig | null> {
  const vars = env as Record<string, unknown>;
  const apiKey = text(vars.RESEND_API_KEY);
  if (!apiKey) return null;
  const webhookSecret = text(vars.RESEND_INBOUND_WEBHOOK_SECRET) ?? await webhookSigningSecret(apiKey, ENDPOINT);
  return webhookSecret
    ? { apiKey, webhookSecret, forwardTo: text(vars.INBOUND_FORWARD_TO) ?? NEWSLETTER_TEST_ADDRESS, from: 'PhoneFuturist Inbox <inbox@phonefuturist.com>' } : null;
}

// Resend Inbound webhook. Authenticated by its Svix signature, not by Origin.
export const POST: APIRoute = async ({ request }) => {
  if (!request.headers.get('svix-signature')) return new Response('Invalid signature.', { status: 401 });
  const config = await settings();
  if (!config) return new Response('Inbound email is not configured.', { status: 503 });
  const length = Number(request.headers.get('content-length') ?? 0);
  if (length > 256 * 1024) return new Response('Payload too large.', { status: 413 });
  const body = await request.text();
  if (body.length > 256 * 1024) return new Response('Payload too large.', { status: 413 });
  if (!await verifyWebhook(request.headers, body, config.webhookSecret)) return new Response('Invalid signature.', { status: 401 });

  let event: { type?: string; data?: { email_id?: string } };
  try { event = JSON.parse(body); } catch { return new Response('Invalid JSON.', { status: 400 }); }
  if (event.type !== 'email.received') return new Response('Ignored.', { status: 200 });
  if (!event.data?.email_id) return new Response('Missing email id.', { status: 400 });

  try {
    const result = await forwardReceivedEmail(config, event.data.email_id);
    if (result.status >= 500) console.warn('inbound_forward_failure', { status: result.status });
    return new Response(result.message, { status: result.status });
  } catch {
    console.warn('inbound_forward_failure', { status: 500 });
    return new Response('Forwarding failed.', { status: 500 });
  }
};
