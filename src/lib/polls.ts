import type { AstroCookies } from 'astro';
import { labAdmin } from './labs/admin';
import { validUuid } from './editorial';

export type Poll = {
  id: string; question: string; closesAt: string; open: boolean; winner: string | null; source: string | null;
  hidden: boolean; total: number; mine: string | null; options: { text: string; votes: number }[];
};
const COOKIE = 'pf_reader';

/** The same anonymous browser id story views use, hashed. Null until something has set it. */
export async function readerKey(cookies: AstroCookies, create: false | URL): Promise<string | null> {
  let id = cookies.get(COOKIE)?.value;
  if (!validUuid(id)) {
    if (!create) return null;
    id = crypto.randomUUID();
    cookies.set(COOKIE, id, { path: '/', httpOnly: true, secure: create.protocol === 'https:', sameSite: 'lax', maxAge: 31536000 });
  }
  const hash = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(id));
  return [...new Uint8Array(hash)].map(b => b.toString(16).padStart(2, '0')).join('');
}

/** Null when polls can't be loaded, so callers can leave them out. */
export async function listPolls(voter: string | null, staff = false): Promise<Poll[] | null> {
  const db = labAdmin();
  if (!db) return null;
  const { data, error } = await db.rpc('polls_list', { p_voter: voter, p_staff: staff });
  if (error) { console.error('polls_list_failed', { code: error.code }); return null; }
  return data as Poll[];
}

export type VoteResult = 'ok' | 'already' | 'closed' | 'invalid' | 'failed';
export async function vote(poll: string, choice: string, voter: string): Promise<VoteResult> {
  const db = labAdmin();
  if (!db) return 'failed';
  const { data, error } = await db.rpc('poll_vote', { p_poll: poll, p_choice: choice, p_voter: voter });
  return error ? 'failed' : data as VoteResult;
}

/** Results stay covered until you vote or the poll closes, so they don't steer anyone. */
export const showResults = (p: Poll) => !p.open || p.mine !== null;
export const share = (votes: number, total: number) => total ? Math.round(votes / total * 100) : 0;

export type NewPoll = { topic: string; forks: string[]; closes: string };
export function readNewPoll(form: URLSearchParams, now = Date.now()): NewPoll | string {
  const topic = (form.get('question') ?? '').trim(), days = Number(form.get('days'));
  const forks = form.getAll('option').map(o => o.trim()).filter(Boolean);
  if (topic.length < 5 || topic.length > 300) return 'Write a question between 5 and 300 characters.';
  if (forks.length < 2 || forks.length > 4) return 'Add two to four answers.';
  if (forks.some(f => f.length > 120)) return 'Keep each answer under 120 characters.';
  if (new Set(forks.map(f => f.toLowerCase())).size !== forks.length) return 'Two answers are the same.';
  if (![1, 3, 7, 14, 30].includes(days)) return 'Choose how long the poll runs.';
  return { topic, forks, closes: new Date(now + days * 86400000).toISOString() };
}
