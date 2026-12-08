-- Keep every posted PF Labs run instead of replacing a phone's previous one.
-- The boards take each install's median first, then the median across installs, so a phone
-- that posts fifty runs still counts once towards its model. "runs" is the total number of runs.

-- 1. Every run gets its own row.
alter table public.app_benchmark_results drop constraint app_benchmark_results_pkey;
alter table public.app_benchmark_results add column id bigint generated always as identity primary key;
create index app_benchmark_results_install on public.app_benchmark_results (install_hash, benchmark_version, submitted_at);

alter table public.app_test_results drop constraint app_test_results_pkey;
alter table public.app_test_results add column id bigint generated always as identity primary key;
create index app_test_results_install on public.app_test_results (install_hash, test, test_version, submitted_at);

-- 2. Posts insert. A repeat of the same run within a minute (a double tap) is ignored.
create or replace function public.post_app_benchmark(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_benchmark_results
    where ip_hash = p->>'ip_hash' and submitted_at > now() - interval '1 hour';
  if recent >= 10 then return 'rate_limited'; end if;
  if exists (
    select 1 from public.app_benchmark_results
    where install_hash = p->>'install_hash' and benchmark_version = p->>'benchmark_version'
      and submitted_at > now() - interval '1 minute'
  ) then return 'ok'; end if;
  insert into public.app_benchmark_results (
    install_hash, benchmark_version, device_key, device_label, model_code, chip, form_factor,
    single_core, multi_core, gpu, memory, storage, overall, coverage, charging, start_temp_c, integrity, ip_hash
  ) values (
    p->>'install_hash', p->>'benchmark_version', p->>'device_key', p->>'device_label', p->>'model_code', p->>'chip', p->>'form_factor',
    (p->>'single_core')::integer, (p->>'multi_core')::integer, (p->>'gpu')::integer, (p->>'memory')::integer,
    (p->>'storage')::integer, (p->>'overall')::integer, (p->>'coverage')::real, (p->>'charging')::boolean,
    (p->>'start_temp_c')::real, p->>'integrity', p->>'ip_hash'
  );
  return 'ok';
end
$$;

create or replace function public.post_app_test(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_test_results
    where ip_hash = p->>'ip_hash' and submitted_at > now() - interval '1 hour';
  if recent >= 10 then return 'rate_limited'; end if;
  if exists (
    select 1 from public.app_test_results
    where install_hash = p->>'install_hash' and test = p->>'test' and test_version = p->>'test_version'
      and submitted_at > now() - interval '1 minute'
  ) then return 'ok'; end if;
  insert into public.app_test_results (
    install_hash, test, test_version, device_key, device_label, model_code, chip, form_factor,
    score_a, score_b, scores, complete, charging, integrity, user_id, ip_hash
  ) values (
    p->>'install_hash', p->>'test', p->>'test_version', p->>'device_key', p->>'device_label', p->>'model_code', p->>'chip', p->>'form_factor',
    (p->>'score_a')::integer, (p->>'score_b')::integer, p->'scores', (p->>'complete')::boolean, (p->>'charging')::boolean,
    p->>'integrity', nullif(p->>'user_id', '')::uuid, p->>'ip_hash'
  );
  return 'ok';
end
$$;

-- 3. Boards: median per install, then median across installs.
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
