import type { APIRoute } from 'astro';
import { env } from 'cloudflare:workers';
import { validUuid } from '../../lib/editorial';
import { readerKey, vote } from '../../lib/polls';
import { boundedForm } from '../../lib/security';

/** A plain form post, so voting works without JavaScript. Always answers with a page. */
export const POST: APIRoute = async ({ request, cookies, url, redirect, clientAddress }) => {
  let form: URLSearchParams;
  try { form = await boundedForm(request); } catch { return redirect('/polls?vote=failed', 303); }
  const poll = form.get('poll'), choice = form.get('choice') ?? '';
  if (!validUuid(poll) || !choice || choice.length > 120) return redirect('/polls?vote=invalid', 303);
  const limiter = env.NEWSLETTER_LIMITER as { limit(o: { key: string }): Promise<{ success: boolean }> } | undefined;
  if (limiter && !(await limiter.limit({ key: 'poll:' + clientAddress })).success) return redirect('/polls?vote=wait', 303);
  const result = await vote(poll, choice, (await readerKey(cookies, url))!);
  const home = form.get('back') === '/' && result === 'ok';
  return redirect((home ? '/' : '/polls') + (result === 'ok' ? '' : '?vote=' + result) + '#poll-' + poll, 303);
};
