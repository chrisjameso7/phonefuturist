-- PF Bench: one latest result per signed-in user, device and benchmark version.
-- Raw rows (and who posted them) stay private; the public sees medians per device.
create table public.benchmark_results (
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  device_key text not null check (device_key ~ '^[a-z0-9]+(-[a-z0-9]+)*$' and char_length(device_key) between 2 and 80),
  device_label text not null check (char_length(device_label) between 2 and 80 and device_label !~ '[<>[:cntrl:]]'),
  platform text not null check (platform in ('android','ios','windows','macos','linux','chromeos','other')),
  benchmark_version text not null check (benchmark_version ~ '^pf-bench-[0-9]{1,3}$'),
  single_core integer not null check (single_core between 1 and 200000),
  multi_core integer not null check (multi_core between 1 and 200000),
  gpu integer check (gpu between 1 and 200000),
  memory integer not null check (memory between 1 and 200000),
  overall integer not null check (overall between 1 and 200000),
  submitted_at timestamptz not null default now(),
  primary key (user_id, device_key, benchmark_version)
);

alter table public.benchmark_results enable row level security;

revoke all on public.benchmark_results from anon, authenticated;
grant select, insert, update, delete on public.benchmark_results to authenticated;

create policy "Owners read their results" on public.benchmark_results
  for select to authenticated using (user_id = (select auth.uid()));
create policy "Owners post their results" on public.benchmark_results
  for insert to authenticated with check (user_id = (select auth.uid()));
create policy "Owners replace their results" on public.benchmark_results
  for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy "Owners remove their results" on public.benchmark_results
  for delete to authenticated using (user_id = (select auth.uid()));

create index benchmark_results_version_device on public.benchmark_results (benchmark_version, device_key);

-- Public leaderboard: medians per device, no user ids.
create function public.benchmark_leaderboard(p_version text)
returns table (device_label text, platform text, runs bigint, single_core integer, multi_core integer, gpu integer, memory integer, overall integer)
language sql stable security definer set search_path = '' as $$
  select
    (array_agg(r.device_label order by r.submitted_at desc))[1],
    (array_agg(r.platform order by r.submitted_at desc))[1],
    count(*),
    percentile_disc(0.5) within group (order by r.single_core),
    percentile_disc(0.5) within group (order by r.multi_core),
    percentile_disc(0.5) within group (order by r.gpu),
    percentile_disc(0.5) within group (order by r.memory),
    percentile_disc(0.5) within group (order by r.overall)
  from public.benchmark_results r
  where r.benchmark_version = p_version
  group by r.device_key
  order by 8 desc
  limit 100
$$;

revoke all on function public.benchmark_leaderboard(text) from public;
grant execute on function public.benchmark_leaderboard(text) to anon, authenticated;
