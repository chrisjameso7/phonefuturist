-- PF Labs app results: posted without an account. Each install keeps one latest result per
-- benchmark version. Rows are private; only the Worker (service role) can write them, after
-- checking Play Integrity. The public sees medians per model.
create table public.app_benchmark_results (
  install_hash text not null check (install_hash ~ '^[0-9a-f]{64}$'),
  benchmark_version text not null check (benchmark_version ~ '^pf-bench-native-[0-9]{1,3}$'),
  device_key text not null check (device_key ~ '^[a-z0-9]+(-[a-z0-9]+)*$' and char_length(device_key) between 2 and 80),
  device_label text not null check (char_length(device_label) between 2 and 80 and device_label !~ '[<>[:cntrl:]]'),
  model_code text check (model_code is null or (char_length(model_code) between 2 and 40 and model_code ~ '^[A-Za-z0-9][A-Za-z0-9 _.+-]*$')),
  chip text check (chip is null or (char_length(chip) between 2 and 60 and chip !~ '[<>[:cntrl:]]')),
  form_factor text not null check (form_factor in ('phone','foldable','tablet')),
  single_core integer not null check (single_core between 1 and 1000000),
  multi_core integer not null check (multi_core between 1 and 1000000),
  gpu integer check (gpu between 1 and 1000000),
  memory integer not null check (memory between 1 and 1000000),
  storage integer check (storage between 1 and 1000000),
  overall integer not null check (overall between 1 and 1000000),
  coverage real not null check (coverage between 0 and 1),
  charging boolean not null,
  start_temp_c real check (start_temp_c between -20 and 80),
  integrity text not null check (integrity in ('verified','unverified','failed')),
  ip_hash text not null check (ip_hash ~ '^[0-9a-f]{64}$'),
  submitted_at timestamptz not null default now(),
  primary key (install_hash, benchmark_version)
);

alter table public.app_benchmark_results enable row level security;
revoke all on public.app_benchmark_results from anon, authenticated;

create index app_benchmark_results_board on public.app_benchmark_results (benchmark_version, form_factor, device_key);
create index app_benchmark_results_ip on public.app_benchmark_results (ip_hash, submitted_at);

-- Writes go through here, called only by the Worker. At most 10 posts an hour per network.
create function public.post_app_benchmark(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_benchmark_results
    where ip_hash = p->>'ip_hash' and submitted_at > now() - interval '1 hour';
  if recent >= 10 then return 'rate_limited'; end if;
  insert into public.app_benchmark_results as r (
    install_hash, benchmark_version, device_key, device_label, model_code, chip, form_factor,
    single_core, multi_core, gpu, memory, storage, overall, coverage, charging, start_temp_c, integrity, ip_hash
  ) values (
    p->>'install_hash', p->>'benchmark_version', p->>'device_key', p->>'device_label', p->>'model_code', p->>'chip', p->>'form_factor',
    (p->>'single_core')::integer, (p->>'multi_core')::integer, (p->>'gpu')::integer, (p->>'memory')::integer,
    (p->>'storage')::integer, (p->>'overall')::integer, (p->>'coverage')::real, (p->>'charging')::boolean,
    (p->>'start_temp_c')::real, p->>'integrity', p->>'ip_hash'
  )
  on conflict (install_hash, benchmark_version) do update set
    device_key = excluded.device_key, device_label = excluded.device_label, model_code = excluded.model_code, chip = excluded.chip,
    form_factor = excluded.form_factor, single_core = excluded.single_core, multi_core = excluded.multi_core, gpu = excluded.gpu,
    memory = excluded.memory, storage = excluded.storage, overall = excluded.overall, coverage = excluded.coverage,
    charging = excluded.charging, start_temp_c = excluded.start_temp_c, integrity = excluded.integrity,
    ip_hash = excluded.ip_hash, submitted_at = now()
  where r.submitted_at < now() - interval '1 minute';
  return 'ok';
end
$$;

revoke all on function public.post_app_benchmark(jsonb) from public, anon, authenticated;
grant execute on function public.post_app_benchmark(jsonb) to service_role;

-- Medians per model. Runs on a charger, with failed integrity or under 80% coverage never count.
create function public.app_benchmark_board(p_version text, p_form_factor text, p_include_unverified boolean)
returns table (device_label text, model_code text, chip text, runs bigint, single_core integer, multi_core integer, gpu integer, memory integer, storage integer, overall integer)
language sql stable security definer set search_path = '' as $$
  select
    mode() within group (order by r.device_label),
    max(r.model_code),
    mode() within group (order by r.chip),
    count(*),
    percentile_disc(0.5) within group (order by r.single_core),
    percentile_disc(0.5) within group (order by r.multi_core),
    percentile_disc(0.5) within group (order by r.gpu),
    percentile_disc(0.5) within group (order by r.memory),
    percentile_disc(0.5) within group (order by r.storage),
    percentile_disc(0.5) within group (order by r.overall)
  from public.app_benchmark_results r
  where r.benchmark_version = p_version and r.form_factor = p_form_factor
    and not r.charging and r.coverage >= 0.8
    and (r.integrity = 'verified' or (p_include_unverified and r.integrity = 'unverified'))
  group by r.device_key
  order by 10 desc
  limit 100
$$;

revoke all on function public.app_benchmark_board(text, text, boolean) from public;
grant execute on function public.app_benchmark_board(text, text, boolean) to anon, authenticated;
