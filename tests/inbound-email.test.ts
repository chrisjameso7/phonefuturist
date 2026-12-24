import { createHmac } from 'node:crypto';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { forwardReceivedEmail, verifyWebhook, webhookSigningSecret } from '../src/lib/inbound-email';

const secret = 'whsec_' + Buffer.from('a test signing secret').toString('base64');
const config = { apiKey: 're_test', webhookSecret: secret, forwardTo: 'owner@example.com', from: 'PhoneFuturist Inbox <inbox@phonefuturist.com>' };
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });
afterEach(() => vi.unstubAllGlobals());

describe('inbound email', () => {
  it('accepts only bodies Resend signed', async () => {
    const now = 1_800_000_000_000, time = String(now / 1000), body = '{"type":"email.received"}';
    const signature = createHmac('sha256', Buffer.from(secret.slice(6), 'base64')).update(`msg_1.${time}.${body}`).digest('base64');
    const headers = new Headers({ 'svix-id': 'msg_1', 'svix-timestamp': time, 'svix-signature': 'v1,' + signature });
    expect(await verifyWebhook(headers, body, secret, now)).toBe(true);
    expect(await verifyWebhook(headers, body + ' ', secret, now)).toBe(false);
    expect(await verifyWebhook(headers, body, secret, now + 600_000)).toBe(false);
  });

  it('reads the signing secret of our own webhook from Resend, once', async () => {
    const fetcher = vi.fn(async (url: string) => url.endsWith('/webhooks')
      ? json({ data: [{ id: 'other', endpoint: 'https://example.com/x' }, { id: 'ours', endpoint: 'https://phonefuturist.com/api/inbound-email' }] })
      : json({ signing_secret: url.endsWith('/ours') ? secret : 'wrong' }));
    vi.stubGlobal('fetch', fetcher);
    const get = () => webhookSigningSecret('re_a', 'https://phonefuturist.com/api/inbound-email', 1000);
    expect(await get()).toBe(secret);
    expect(await get()).toBe(secret);
    expect(fetcher).toHaveBeenCalledTimes(2);
  });

  it('has no secret when Resend refuses', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({}, 403)));
    expect(await webhookSigningSecret('re_b', 'https://phonefuturist.com/api/inbound-email', 1000)).toBeNull();
  });

  it('forwards mail to the owner with replies going to the sender, and never forwards its own', async () => {
    const sent: { to: string[]; reply_to: string[]; subject: string }[] = [];
    let from = 'Owner <owner@example.com>';
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      if (init?.method === 'POST') { sent.push(JSON.parse(String(init.body))); return json({ id: '1' }); }
      return url.endsWith('/attachments') ? json({ data: [] }) : json({ id: 'x', from, to: ['contact@phonefuturist.com'], subject: 'Hello', text: 'Hi' });
    }));
    expect(await forwardReceivedEmail(config, 'abcdefgh-1234')).toEqual({ status: 200, message: 'Forwarded.' });
    expect(sent[0]).toMatchObject({ to: ['owner@example.com'], reply_to: ['Owner <owner@example.com>'], subject: 'Hello' });
    from = 'PhoneFuturist Inbox <inbox@phonefuturist.com>';
    expect((await forwardReceivedEmail(config, 'abcdefgh-1234')).message).toBe('Skipped loop.');
    expect(sent).toHaveLength(1);
  });
});
