-- PF Labs growth numbers for the Studio. Activity = any post from the app (PF Bench, PF Bench
-- Full, PF Volume, Device Passport). The app sends no other usage data, so installs that only
-- browse are not counted. Server key only.
create or replace function public.app_growth_metrics()
returns jsonb language sql stable security definer set search_path = '' as $$
  with activity as (
    select install_hash, submitted_at as at, integrity from public.app_benchmark_results
    union all select install_hash, submitted_at, integrity from public.app_test_results
    union all select install_hash, created_at, integrity from public.app_passports
  ),
  weeks as (
    select generate_series(date_trunc('week', now()) - interval '11 weeks', date_trunc('week', now()), interval '1 week') as week
  ),
  first_seen as (select install_hash, min(at) as first_at from activity group by install_hash),
  verified_models as (
    select device_key, count(distinct install_hash) as installs
    from public.app_benchmark_results where integrity = 'verified' and not charging group by device_key
  )
  select jsonb_build_object(
    'active7', (select count(distinct install_hash) from activity where at > now() - interval '7 days'),
    'active30', (select count(distinct install_hash) from activity where at > now() - interval '30 days'),
    'returning30', (select count(*) from (
        select install_hash from activity where at > now() - interval '30 days'
        group by install_hash having count(distinct (at at time zone 'UTC')::date) >= 2) r),
    'installs', (select count(*) from first_seen),
    'verifiedShare30', (select round(100.0 * count(*) filter (where integrity = 'verified') / nullif(count(*), 0), 1) from activity where at > now() - interval '30 days'),
    'models', (select count(distinct device_key) from public.app_benchmark_results),
    'models5', (select count(*) from verified_models where installs >= 5),
    'passports30', (select count(*) from public.app_passports where created_at > now() - interval '30 days'),
    'weekly', (select coalesce(jsonb_agg(jsonb_build_object(
        'week', to_char(w.week, 'YYYY-MM-DD'),
        'active', (select count(distinct a.install_hash) from activity a where a.at >= w.week and a.at < w.week + interval '1 week'),
        'new', (select count(*) from first_seen f where f.first_at >= w.week and f.first_at < w.week + interval '1 week'),
        'runs', (select count(*) from activity a where a.at >= w.week and a.at < w.week + interval '1 week')
      ) order by w.week), '[]'::jsonb) from weeks w),
    'topModels', (select coalesce(jsonb_agg(t), '[]'::jsonb) from (
        select r.device_key as key, mode() within group (order by r.device_label) as label, count(distinct r.install_hash) as installs,
          count(distinct r.install_hash) filter (where r.integrity = 'verified') as verified
        from public.app_benchmark_results r group by r.device_key order by installs desc, key limit 15) t)
  );
$$;
revoke all on function public.app_growth_metrics() from public, anon, authenticated;
grant execute on function public.app_growth_metrics() to service_role;
