-- PF Labs app: PF Bench Full and PF Volume results, posted like PF Bench (app_benchmark_results).
-- One row per install per test version. Private rows; the Worker writes through post_app_test;
-- the public sees medians per model through app_test_board.
create table public.app_test_results (
  install_hash text not null check (install_hash ~ '^[0-9a-f]{64}$'),
  test text not null check (test in ('full', 'volume')),
  test_version text not null check (test_version ~ '^pf-(bench-full|volume)-[0-9]{1,3}$'),
  device_key text not null check (device_key ~ '^[a-z0-9]+(-[a-z0-9]+)*$' and char_length(device_key) between 2 and 80),
  device_label text not null check (char_length(device_label) between 2 and 80 and device_label !~ '[<>[:cntrl:]]'),
  model_code text check (model_code is null or (char_length(model_code) between 2 and 40 and model_code ~ '^[A-Za-z0-9][A-Za-z0-9 _.+-]*$')),
  chip text check (chip is null or (char_length(chip) between 2 and 60 and chip !~ '[<>[:cntrl:]]')),
  form_factor text not null check (form_factor in ('phone','foldable','tablet')),
  -- Full: a = multi-core, b = single-core. Volume: a = score, b = stability %.
  score_a integer not null check (score_a between 1 and 1000000),
  score_b integer not null check (score_b between 0 and 1000000),
  scores jsonb not null check (jsonb_typeof(scores) = 'object' and pg_column_size(scores) < 1024),
  complete boolean not null,
  charging boolean not null,
  integrity text not null check (integrity in ('verified','unverified','failed')),
  user_id uuid references auth.users (id) on delete cascade,
  ip_hash text not null check (ip_hash ~ '^[0-9a-f]{64}$'),
  submitted_at timestamptz not null default now(),
  primary key (install_hash, test, test_version)
);

alter table public.app_test_results enable row level security;
revoke all on public.app_test_results from anon, authenticated;
create index app_test_results_board on public.app_test_results (test, test_version, form_factor, device_key);
create index app_test_results_ip on public.app_test_results (ip_hash, submitted_at);

-- At most 10 posts an hour per network across both tests.
create function public.post_app_test(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_test_results
    where ip_hash = p->>'ip_hash' and submitted_at > now() - interval '1 hour';
  if recent >= 10 then return 'rate_limited'; end if;
  insert into public.app_test_results as r (
    install_hash, test, test_version, device_key, device_label, model_code, chip, form_factor,
    score_a, score_b, scores, complete, charging, integrity, user_id, ip_hash
  ) values (
    p->>'install_hash', p->>'test', p->>'test_version', p->>'device_key', p->>'device_label', p->>'model_code', p->>'chip', p->>'form_factor',
    (p->>'score_a')::integer, (p->>'score_b')::integer, p->'scores', (p->>'complete')::boolean, (p->>'charging')::boolean,
    p->>'integrity', nullif(p->>'user_id', '')::uuid, p->>'ip_hash'
  )
  on conflict (install_hash, test, test_version) do update set
    device_key = excluded.device_key, device_label = excluded.device_label, model_code = excluded.model_code, chip = excluded.chip,
    form_factor = excluded.form_factor, score_a = excluded.score_a, score_b = excluded.score_b, scores = excluded.scores,
    complete = excluded.complete, charging = excluded.charging, integrity = excluded.integrity,
    user_id = coalesce(excluded.user_id, r.user_id), ip_hash = excluded.ip_hash, submitted_at = now()
  where r.submitted_at < now() - interval '1 minute';
  return 'ok';
end
$$;

revoke all on function public.post_app_test(jsonb) from public, anon, authenticated;
grant execute on function public.post_app_test(jsonb) to service_role;

-- Medians per model. Incomplete runs, runs on a charger and failed integrity never count.
create function public.app_test_board(p_test text, p_version text, p_form_factor text, p_include_unverified boolean)
returns table (device_label text, model_code text, chip text, runs bigint, score_a integer, score_b integer)
language sql stable security definer set search_path = '' as $$
  select
    mode() within group (order by r.device_label),
    max(r.model_code),
    mode() within group (order by r.chip),
    count(*),
    percentile_disc(0.5) within group (order by r.score_a),
    percentile_disc(0.5) within group (order by r.score_b)
  from public.app_test_results r
  where r.test = p_test and r.test_version = p_version and r.form_factor = p_form_factor
    and r.complete and not r.charging
    and (r.integrity = 'verified' or (p_include_unverified and r.integrity = 'unverified'))
  group by r.device_key
  order by 5 desc
  limit 100
$$;

revoke all on function public.app_test_board(text, text, text, boolean) from public;
grant execute on function public.app_test_board(text, text, text, boolean) to anon, authenticated;
