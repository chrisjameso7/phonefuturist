-- What a writer sees about their own work, and the numbers shown on each story. Server key only:
-- the Worker passes the signed-in person's id, or a story they are allowed to open.
create or replace function public.staff_writer(p_user uuid)
returns jsonb language sql stable security definer set search_path = '' as $$
  with mine as (
    select a.id, a.state, a.current_revision, a.public_revision, a.withdrawn, a.updated_at, a.canonical_path,
      r.payload->>'title' as title, r.payload->>'section' as section
    from private.articles a join private.article_revisions r on r.article_id = a.id and r.revision = a.current_revision
    where a.creator_id = p_user
  ), reads as (select d.* from private.article_reads d join mine m on m.id = d.article_id)
  select jsonb_build_object(
    'published', (select count(*) from mine where public_revision is not null and not withdrawn),
    'readsAll', (select count(*) from reads),
    'reads7', (select count(*) from reads where started_at > now() - interval '7 days'),
    'readsBefore', (select count(*) from reads where started_at > now() - interval '14 days' and started_at <= now() - interval '7 days'),
    'readers7', (select count(distinct reader_key) from reads where started_at > now() - interval '7 days'),
    'finished30', (select round(100.0 * count(completed_at) / nullif(count(*), 0)) from reads where started_at > now() - interval '30 days'),
    'days', (select jsonb_agg(jsonb_build_object('week', to_char(g.day, 'YYYY-MM-DD'), 'active', (select count(*) from reads where read_day = g.day::date)) order by g.day)
      from generate_series((now() at time zone 'UTC')::date - 13, (now() at time zone 'UTC')::date, interval '1 day') g(day)),
    'stories', (select coalesce(jsonb_agg(to_jsonb(s) order by s.updated_at desc), '[]'::jsonb) from (
      select m.*, count(d.reader_key) as reads, count(d.reader_key) filter (where d.started_at > now() - interval '7 days') as reads7,
        round(100.0 * count(d.completed_at) / nullif(count(d.reader_key), 0)) as finished
      from mine m left join reads d on d.article_id = m.id
      group by m.id, m.state, m.current_revision, m.public_revision, m.withdrawn, m.updated_at, m.canonical_path, m.title, m.section
      order by m.updated_at desc limit 100) s)
  );
$$;
revoke all on function public.staff_writer(uuid) from public, anon, authenticated;
grant execute on function public.staff_writer(uuid) to service_role;

create or replace function public.staff_story_stats(p_article uuid)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('reads', count(*), 'readers', count(distinct reader_key),
    'reads7', count(*) filter (where started_at > now() - interval '7 days'),
    'finished', round(100.0 * count(completed_at) / nullif(count(*), 0)))
  from private.article_reads where article_id = p_article;
$$;
revoke all on function public.staff_story_stats(uuid) from public, anon, authenticated;
grant execute on function public.staff_story_stats(uuid) to service_role;
