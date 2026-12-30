import { expect, it, vi } from 'vitest';
vi.mock('../src/lib/labs/admin', () => ({ labAdmin: () => null }));
import { readNewPoll, share, showResults, type Poll } from '../src/lib/polls';
const form = (over: Record<string, string> = {}, options = ['Yes', 'No', '', '']) => { const f = new URLSearchParams({ question: 'Will the S27 cost more?', days: '7', ...over }); options.forEach(o => f.append('option', o)); return f; };
it('reads a new poll and says what is wrong with a bad one', () => {
  expect(readNewPoll(form(), 0)).toEqual({ topic: 'Will the S27 cost more?', forks: ['Yes', 'No'], closes: '1970-01-08T00:00:00.000Z' });
  expect(readNewPoll(form({}, ['Yes']))).toBe('Add two to four answers.');
  expect(readNewPoll(form({}, ['Yes', 'yes']))).toBe('Two answers are the same.');
  expect(readNewPoll(form({ question: 'Hm' }))).toContain('Write a question');
  expect(readNewPoll(form({ days: '900' }))).toContain('how long');
});
it('covers results until you vote or the poll closes', () => {
  const poll = { open: true, mine: null } as Poll;
  expect([showResults(poll), showResults({ ...poll, mine: 'Yes' }), showResults({ ...poll, open: false })]).toEqual([false, true, true]);
  expect([share(1, 3), share(0, 0)]).toEqual([33, 0]);
});
