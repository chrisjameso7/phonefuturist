-- Crash reports from the PF Labs app, sent only when the person taps Send report after a crash.
-- Private rows, written only by the Worker (service role), at most 10 an hour per network.
create table public.app_crash_reports (
  id bigint generated always as identity primary key,
  kind text not null check (kind in ('java', 'native', 'anr', 'other')),
  app_version text not null check (char_length(app_version) between 1 and 40),
  sdk integer check (sdk between 21 and 99),
  manufacturer text check (char_length(manufacturer) <= 60),
  model text check (char_length(model) <= 60),
  soc text check (char_length(soc) <= 60),
  screen text check (char_length(screen) <= 60),
  description text check (char_length(description) <= 500),
  trace text not null check (char_length(trace) between 1 and 40000),
  ip_hash text not null check (ip_hash ~ '^[0-9a-f]{64}$'),
  created_at timestamptz not null default now()
);

alter table public.app_crash_reports enable row level security;
revoke all on public.app_crash_reports from anon, authenticated;
create index app_crash_reports_ip on public.app_crash_reports (ip_hash, created_at);

create function public.report_app_crash(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_crash_reports
    where ip_hash = p->>'ip_hash' and created_at > now() - interval '1 hour';
  if recent >= 10 then return 'rate_limited'; end if;
  insert into public.app_crash_reports (kind, app_version, sdk, manufacturer, model, soc, screen, description, trace, ip_hash)
    values (p->>'kind', p->>'app_version', nullif(p->>'sdk', '')::integer, nullif(p->>'manufacturer', ''), nullif(p->>'model', ''),
            nullif(p->>'soc', ''), nullif(p->>'screen', ''), nullif(p->>'description', ''), p->>'trace', p->>'ip_hash');
  return 'ok';
end $$;

revoke all on function public.report_app_crash(jsonb) from public, anon, authenticated;
grant execute on function public.report_app_crash(jsonb) to service_role;
