import { PGlite } from '@electric-sql/pglite';
import { readFileSync } from 'node:fs';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
const db = new PGlite();
const primary = '00000000-0000-0000-0000-000000000001', second = '00000000-0000-0000-0000-000000000002', editor = '00000000-0000-0000-0000-000000000003', reader = '00000000-0000-0000-0000-000000000004';
const story = '10000000-0000-0000-0000-000000000001';
const as = async (id: string) => { await db.exec('reset role'); await db.query("select set_config('request.jwt.claims',$1,false)", [JSON.stringify({ sub: id, session_id: id, aal: 'aal1' })]); await db.exec('set role authenticated'); };
beforeAll(async () => {
  await db.exec(`create role anon; create role authenticated; create role service_role; create schema auth; grant usage on schema auth to authenticated;
   create table auth.users(id uuid primary key,email text,email_confirmed_at timestamptz,banned_until timestamptz);
   create table auth.sessions(id uuid primary key,user_id uuid references auth.users(id));
   create table auth.mfa_factors(id uuid primary key,user_id uuid references auth.users(id),status text);
   create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
   create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
   create schema storage; create table storage.objects(id integer,bucket_id text,name text,owner_id text); create table storage.buckets(id text primary key,name text,public boolean,file_size_limit bigint,allowed_mime_types text[]);`);
  for (const file of ['20260917132534_foundation_identity', '20260917184133_studio_editorial_core', '20260918084405_privileged_mfa_exceptions', '20260924110530_simplify_publishing_and_studio_access', '20261207170000_app_benchmark_results', '20261208030000_app_test_results', '20261208050000_keep_every_app_run'])
    await db.exec(readFileSync(new URL(`../supabase/migrations/${file}.sql`, import.meta.url), 'utf8'));
  const reading = readFileSync(new URL('../supabase/migrations/20261028153211_article_reading_engagement.sql', import.meta.url), 'utf8');
  await db.exec(reading.slice(0, reading.indexOf('create function')));
  await db.exec(readFileSync(new URL('../supabase/migrations/20261230110000_staff_site.sql', import.meta.url), 'utf8'));
  await db.exec(readFileSync(new URL('../supabase/migrations/20261230140000_writer_dashboard.sql', import.meta.url), 'utf8'));
  await db.exec(`create table public.concept_polls (id uuid primary key default gen_random_uuid(), prediction_topic text not null, forks text[] not null, closes_at timestamptz not null, created_at timestamptz not null default now(), resolved boolean not null default false, winning_fork text, resolution_source text);`);
  await db.exec(readFileSync(new URL('../supabase/migrations/20261230130000_open_polls.sql', import.meta.url), 'utf8'));
  for (const [id, role] of [[primary, 'admin'], [second, 'admin'], [editor, 'editor'], [reader, '']]) {
    await db.query('insert into auth.users values($1,$2,now(),null)', [id, id.slice(-1) + '@example.test']);
    await db.query('insert into auth.sessions values($1,$1)', [id]);
    if (role) await db.query('insert into private.role_grants values($1,$2,now())', [id, role]);
    if (role === 'admin') await db.query("insert into private.privileged_mfa_exceptions(user_id,reason,authorized_by) values($1,'Approved for this test.',$1)", [id]);
  }
  await db.query('insert into private.access_policy(primary_admin) values($1)', [primary]);
}, 60000);
afterAll(() => db.close());

describe('staff database update', () => {
  it('lets every admin manage the team, and nobody else', async () => {
    await as(second);
    const { rows } = await db.query<{ r: { members: { email: string; role: string }[] } }>("select public.studio_access('4@example.test','writer') r");
    expect(rows[0].r.members).toContainEqual(expect.objectContaining({ email: '4@example.test', role: 'writer' }));
    await expect(db.query("select public.studio_access('4@example.test','admin')")).rejects.toThrow('Choose Writer');
    await expect(db.query("select public.studio_access('1@example.test','writer')")).rejects.toThrow('already has Admin');
    for (const id of [editor, reader]) { await as(id); await expect(db.query('select public.studio_access()')).rejects.toThrow('STUDIO_FORBIDDEN'); }
  });
  it('keeps the numbers to the server', async () => {
    for (const id of [primary, reader]) { await as(id); await expect(db.query('select public.staff_overview()')).rejects.toThrow('permission denied'); await expect(db.query("select * from public.staff_story_reads('{}')")).rejects.toThrow('permission denied'); }
  });
  it('counts stories, readers and reads', async () => {
    await db.exec('reset role');
    await db.query("insert into private.articles(id,creator_id,state,canonical_path,published_at) values($1,$2,'published','/news/a',now())", [story, primary]);
    await db.query("insert into private.article_revisions values($1,1,$2,now(),'{\"title\":\"A story\"}')", [story, primary]);
    await db.query('update private.articles set public_revision=1,current_revision=1 where id=$1', [story]);
    await db.query("insert into private.article_reads values($1,'reader-aaaa',current_date,now(),now()),($1,'reader-bbbb',current_date,now(),null),($1,'reader-aaaa',current_date-10,now()-interval '10 days',null)", [story]);
    const o = (await db.query<{ o: Record<string, unknown> }>('select public.staff_overview() o')).rows[0].o;
    expect(o).toMatchObject({ stories7: 1, storiesBefore: 0, readers7: 2, readersBefore: 1, reads7: 2, top: [{ title: 'A story', path: '/news/a', reads: 2, finished: 50 }] });
    expect((await db.query<{ reads: number }>('select * from public.staff_story_reads(array[$1]::uuid[])', [story])).rows).toEqual([{ id: story, reads: 3 }]);
  });
  it('shows a writer only their own stories, drafts included', async () => {
    const draft = '10000000-0000-0000-0000-000000000002';
    await db.query("insert into private.articles(id,creator_id,state,current_revision) values($1,$2,'draft',1)", [draft, reader]);
    await db.query("insert into private.article_revisions values($1,1,$2,now(),'{\"title\":\"My draft\"}')", [draft, reader]);
    const get = async (id: string) => (await db.query<{ w: Record<string, unknown> }>('select public.staff_writer($1) w', [id])).rows[0].w;
    expect(await get(primary)).toMatchObject({ published: 1, readsAll: 3, reads7: 2, readsBefore: 1, readers7: 2, stories: [{ id: story, reads: 3, reads7: 2 }] });
    expect(await get(reader)).toMatchObject({ published: 0, readsAll: 0, finished30: null, stories: [{ id: draft, title: 'My draft', reads: 0 }] });
    expect(((await get(reader)).days as unknown[]).length).toBe(14);
    expect((await db.query<{ s: unknown }>('select public.staff_story_stats($1) s', [story])).rows[0].s).toEqual({ reads: 3, readers: 2, reads7: 2, finished: 33 });
    await as(reader); await expect(db.query('select public.staff_writer($1)', [primary])).rejects.toThrow('permission denied'); await db.exec('reset role');
  });
  it('takes a hidden run off the public board without deleting it', async () => {
    const hash = (c: string) => c.repeat(64);
    for (const [c, multi] of [['a', 1600], ['b', 7000]] as const)
      await db.query("insert into public.app_benchmark_results(install_hash,benchmark_version,device_key,device_label,form_factor,single_core,multi_core,memory,overall,coverage,charging,integrity,ip_hash) values($1,'pf-bench-native-4','phone-'||$2,'Phone '||$2,'phone',400,$3,300,800,1,false,'verified',$1)", [hash(c), c, multi]);
    const board = async () => (await db.query<{ device_label: string }>("select * from public.app_benchmark_board('pf-bench-native-4','phone',false)")).rows.map(r => r.device_label).sort();
    expect(await board()).toEqual(['Phone a', 'Phone b']);
    await db.exec("update public.app_benchmark_results set hidden_at=now() where device_key='phone-b'");
    expect(await board()).toEqual(['Phone a']);
    await db.exec('update public.app_benchmark_results set hidden_at=null');
    expect(await board()).toHaveLength(2);
  });
  it('takes one vote per browser, only while a poll is open', async () => {
    await db.exec('reset role');
    const add = async (closes: string) => (await db.query<{ id: string }>(`insert into public.concept_polls(prediction_topic,forks,closes_at) values('Which phone wins?',array['A','B'],now()+interval '${closes}') returning id`)).rows[0].id;
    const open = await add('1 day'), done = await add('-1 day');
    const cast = async (id: string, choice: string, c: string) => (await db.query<{ r: string }>('select public.poll_vote($1,$2,$3) r', [id, choice, c.repeat(64)])).rows[0].r;
    expect([await cast(open, 'A', 'a'), await cast(open, 'B', 'a'), await cast(open, 'B', 'b'), await cast(open, 'C', 'c'), await cast(done, 'A', 'a')]).toEqual(['ok', 'already', 'ok', 'invalid', 'closed']);
    const list = async (staff = false) => (await db.query<{ l: Record<string, unknown>[] }>('select public.polls_list($1,$2) l', ['a'.repeat(64), staff])).rows[0].l;
    expect(await list()).toMatchObject([{ id: open, total: 2, mine: 'A', open: true, options: [{ text: 'A', votes: 1 }, { text: 'B', votes: 1 }] }]);
    expect(await list(true)).toHaveLength(2);
    await db.query('update public.concept_polls set hidden_at=now() where id=$1', [open]);
    expect([await list(), await cast(open, 'A', 'd')]).toEqual([[], 'closed']);
    for (const id of [primary, reader]) { await as(id); await expect(db.query("select public.poll_vote($1,'A',$2)", [open, 'e'.repeat(64)])).rejects.toThrow('permission denied'); }
    await db.exec('reset role');
  });
});
