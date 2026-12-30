-- staff.phonefuturist.com: numbers for the Overview, reads per story, a way to take a run off the
-- leaderboard without deleting it, and access management for every admin (not only the primary one).

alter table public.app_benchmark_results add column if not exists hidden_at timestamptz, add column if not exists hidden_by uuid;
alter table public.app_test_results add column if not exists hidden_at timestamptz, add column if not exists hidden_by uuid;

create or replace function public.staff_overview()
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'stories7', (select count(*) from private.articles where public_revision is not null and not withdrawn and published_at > now() - interval '7 days'),
    'storiesBefore', (select count(*) from private.articles where public_revision is not null and not withdrawn and published_at > now() - interval '14 days' and published_at <= now() - interval '7 days'),
    'readers7', (select count(distinct reader_key) from private.article_reads where started_at > now() - interval '7 days'),
    'readersBefore', (select count(distinct reader_key) from private.article_reads where started_at > now() - interval '14 days' and started_at <= now() - interval '7 days'),
    'reads7', (select count(*) from private.article_reads where started_at > now() - interval '7 days'),
    'waiting', (select count(*) from private.articles where state = 'submitted'),
    'drafts', (select count(*) from private.articles where state in ('draft', 'changes_requested') and public_revision is null),
    'failed7', (select count(*) from public.app_benchmark_results where integrity = 'failed' and submitted_at > now() - interval '7 days'),
    'top', (select coalesce(jsonb_agg(t), '[]'::jsonb) from (
      select a.id, r.payload->>'title' as title, a.canonical_path as path, count(*) as reads,
        round(100.0 * count(d.completed_at) / count(*)) as finished
      from private.article_reads d
      join private.articles a on a.id = d.article_id
      join private.article_revisions r on r.article_id = a.id and r.revision = a.public_revision
      where d.started_at > now() - interval '7 days' and not a.withdrawn
      group by a.id, r.payload->>'title', a.canonical_path order by count(*) desc, a.id limit 8) t)
  );
$$;
revoke all on function public.staff_overview() from public, anon, authenticated;
grant execute on function public.staff_overview() to service_role;

create or replace function public.staff_story_reads(p_ids uuid[])
returns table (id uuid, reads bigint) language sql stable security definer set search_path = '' as $$
  select article_id, count(*) from private.article_reads where article_id = any(p_ids) group by article_id;
$$;
revoke all on function public.staff_story_reads(uuid[]) from public, anon, authenticated;
grant execute on function public.staff_story_reads(uuid[]) to service_role;

-- As before, minus hidden runs.
create or replace function public.app_benchmark_board(p_version text, p_form_factor text, p_include_unverified boolean)
returns table (device_label text, model_code text, chip text, runs bigint, single_core integer, multi_core integer, gpu integer, memory integer, storage integer, overall integer)
language sql stable security definer set search_path = '' as $$
  with per_install as (
    select
      r.device_key,
      mode() within group (order by r.device_label) as device_label,
      max(r.model_code) as model_code,
      mode() within group (order by r.chip) as chip,
      count(*) as n,
      percentile_disc(0.5) within group (order by r.single_core) as single_core,
      percentile_disc(0.5) within group (order by r.multi_core) as multi_core,
      percentile_disc(0.5) within group (order by r.gpu) as gpu,
      percentile_disc(0.5) within group (order by r.memory) as memory,
      percentile_disc(0.5) within group (order by r.storage) as storage,
      percentile_disc(0.5) within group (order by r.overall) as overall
    from public.app_benchmark_results r
    where r.benchmark_version = p_version and r.form_factor = p_form_factor
      and not r.charging and r.coverage >= 0.8
      and (r.integrity = 'verified' or (p_include_unverified and r.integrity = 'unverified'))
      and r.hidden_at is null
    group by r.device_key, r.install_hash
  )
  select
    mode() within group (order by i.device_label),
    max(i.model_code),
    mode() within group (order by i.chip),
    sum(i.n)::bigint,
    percentile_disc(0.5) within group (order by i.single_core),
    percentile_disc(0.5) within group (order by i.multi_core),
    percentile_disc(0.5) within group (order by i.gpu),
    percentile_disc(0.5) within group (order by i.memory),
    percentile_disc(0.5) within group (order by i.storage),
    percentile_disc(0.5) within group (order by i.overall)
  from per_install i
  group by i.device_key
  order by 10 desc
  limit 100
$$;

-- As before, minus hidden runs.
create or replace function public.app_test_board(p_test text, p_version text, p_form_factor text, p_include_unverified boolean)
returns table (device_label text, model_code text, chip text, runs bigint, score_a integer, score_b integer)
language sql stable security definer set search_path = '' as $$
  with per_install as (
    select
      r.device_key,
      mode() within group (order by r.device_label) as device_label,
      max(r.model_code) as model_code,
      mode() within group (order by r.chip) as chip,
      count(*) as n,
      percentile_disc(0.5) within group (order by r.score_a) as score_a,
      percentile_disc(0.5) within group (order by r.score_b) as score_b
    from public.app_test_results r
    where r.test = p_test and r.test_version = p_version and r.form_factor = p_form_factor
      and r.complete and not r.charging
      and (r.integrity = 'verified' or (p_include_unverified and r.integrity = 'unverified'))
      and r.hidden_at is null
    group by r.device_key, r.install_hash
  )
  select
    mode() within group (order by i.device_label),
    max(i.model_code),
    mode() within group (order by i.chip),
    sum(i.n)::bigint,
    percentile_disc(0.5) within group (order by i.score_a),
    percentile_disc(0.5) within group (order by i.score_b)
  from per_install i
  group by i.device_key
  order by 5 desc
  limit 100
$$;

-- Any admin can add or remove writers, editors and publishers. Admin roles still can't be changed here.
create or replace function private.studio_access(p_email text default null,p_role text default null,p_revoke boolean default false) returns jsonb
language plpgsql security definer set search_path='' as $$
declare target uuid; changed integer;
begin
 if auth.uid() is null or not private.has_capability('admin') then
   raise exception 'STUDIO_FORBIDDEN' using errcode='42501';
 end if;
 if p_email is not null then
   if p_role is null or p_role not in ('writer','editor','publisher') or length(p_email)>320 or p_revoke is null then raise exception 'STUDIO_INVALID: Choose Writer, Editor or Publisher.'; end if;
   select id into target from auth.users where lower(email)=lower(trim(p_email));
   if target is null then raise exception 'STUDIO_INVALID: This person needs to create a PhoneFuturist account first.'; end if;
   if exists(select 1 from private.role_grants where user_id=target and role='admin') then raise exception 'STUDIO_INVALID: This account already has Admin access. Admin roles are managed separately.'; end if;
   if p_revoke then
     delete from private.role_grants where user_id=target and role=p_role;
   else
     insert into private.role_grants(user_id,role) values(target,p_role) on conflict do nothing;
   end if;
   get diagnostics changed=row_count;
   if changed>0 then
     insert into private.access_audit(subject_id,actor_id,action,reason) values(target,auth.uid(),case when p_revoke then 'studio_role_revoked' else 'studio_role_granted' end,p_role);
   end if;
 end if;
 return jsonb_build_object('members',coalesce((select jsonb_agg(member order by member.email,member.role) from (
   select r.user_id,u.email,r.role,r.granted_at,u.email_confirmed_at is not null as verified from private.role_grants r join auth.users u on u.id=r.user_id where r.role in ('writer','editor','publisher','admin')
 ) member),'[]'::jsonb),'activity',coalesce((select jsonb_agg(event order by event.recorded_at desc) from (
   select a.subject_id,u.email,a.actor_id,a.action,a.reason as role,a.recorded_at from private.access_audit a left join auth.users u on u.id=a.subject_id where a.action in ('studio_role_granted','studio_role_revoked') order by a.id desc limit 50
 ) event),'[]'::jsonb));
end;
$$;
