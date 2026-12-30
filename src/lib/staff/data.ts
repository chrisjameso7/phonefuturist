import { labAdmin } from '../labs/admin';

export type Overview = {
  stories7: number; storiesBefore: number; readers7: number; readersBefore: number; reads7: number;
  waiting: number; drafts: number; failed7: number; top: { id: string; title: string; path: string; reads: number; finished: number }[];
};
export type Growth = {
  active7: number; active30: number; returning30: number; installs: number; verifiedShare30: number | null;
  models: number; models5: number; passports30: number;
  weekly: { week: string; active: number; new: number; runs: number }[];
  topModels: { key: string; label: string; installs: number; verified: number }[];
};
export const UPDATE_DB = 'Run the Staff database update in Supabase to turn this on.';

async function call<T>(name: string, args?: Record<string, unknown>): Promise<T | null> {
  const db = labAdmin();
  if (!db) return null;
  const { data, error } = await db.rpc(name, args);
  if (error) { console.error('staff_data_failed', { name, code: error.code }); return null; }
  return data as T;
}
export const overview = () => call<Overview>('staff_overview');
export const growth = () => call<Growth>('app_growth_metrics');
export async function storyReads(ids: string[]): Promise<Map<string, number> | null> {
  if (!ids.length) return new Map();
  const rows = await call<{ id: string; reads: number }[]>('staff_story_reads', { p_ids: ids });
  return rows && new Map(rows.map(r => [r.id, Number(r.reads)]));
}

export const n = (v: number | null | undefined) => v == null ? '–' : v.toLocaleString('en-US');
/** "6 more than last week", in words rather than a percentage of a tiny number. */
export function change(now: number, before: number): string {
  if (now === before) return 'Same as last week';
  return `${n(Math.abs(now - before))} ${now > before ? 'more' : 'fewer'} than last week`;
}
export const day = (iso: string) => new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' });

export type StoryStatus = { state: string; public_revision: number | null; current_revision: number; withdrawn: boolean };
export function storyStatus(s: StoryStatus): { text: string; warn?: true } {
  if (s.withdrawn) return { text: 'Withdrawn', warn: true };
  if (s.state === 'submitted') return { text: 'Waiting for review', warn: true };
  if (s.state === 'changes_requested') return { text: 'Changes asked for', warn: true };
  if (s.public_revision) return { text: s.public_revision < s.current_revision ? 'Published, edits not live' : 'Published' };
  return { text: s.state === 'approved' ? 'Approved' : 'Draft' };
}
export const sectionName = (s?: string) => s ? s.charAt(0).toUpperCase() + s.slice(1) : '';

export type WriterStory = StoryStatus & { id: string; title: string | null; section: string; updated_at: string; canonical_path: string | null; reads: number; reads7: number; finished: number | null };
export type Writer = {
  published: number; readsAll: number; reads7: number; readsBefore: number; readers7: number; finished30: number | null;
  days: { week: string; active: number }[]; stories: WriterStory[];
};
export const writer = (user: string) => call<Writer>('staff_writer', { p_user: user });
export type StoryStats = { reads: number; readers: number; reads7: number; finished: number | null };
export const storyStats = (id: string) => call<StoryStats>('staff_story_stats', { p_article: id });
export const pct = (v: number | null | undefined) => v == null ? '–' : `${v}%`;
