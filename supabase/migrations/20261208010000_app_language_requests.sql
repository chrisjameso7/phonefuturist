-- "Request a language" from the PF Labs app. No account; private rows, written only by the
-- Worker (service role) through request_app_language, at most 5 requests an hour per network.
create table public.app_language_requests (
  id bigint generated always as identity primary key,
  language text not null check (char_length(btrim(language)) between 2 and 60 and language !~ '[<>[:cntrl:]]'),
  app_language text check (app_language is null or app_language ~ '^[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8}){0,2}$'),
  system_locale text check (system_locale is null or system_locale ~ '^[A-Za-z]{2,3}([-_][A-Za-z0-9]{2,8}){0,2}$'),
  ip_hash text not null check (ip_hash ~ '^[0-9a-f]{64}$'),
  created_at timestamptz not null default now()
);

alter table public.app_language_requests enable row level security;
revoke all on public.app_language_requests from anon, authenticated;
create index app_language_requests_ip on public.app_language_requests (ip_hash, created_at);

create function public.request_app_language(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_language_requests
    where ip_hash = p->>'ip_hash' and created_at > now() - interval '1 hour';
  if recent >= 5 then return 'rate_limited'; end if;
  insert into public.app_language_requests (language, app_language, system_locale, ip_hash)
    values (btrim(p->>'language'), nullif(p->>'app_language', ''), nullif(p->>'system_locale', ''), p->>'ip_hash');
  return 'ok';
end $$;

revoke all on function public.request_app_language(jsonb) from public, anon, authenticated;
grant execute on function public.request_app_language(jsonb) to service_role;

-- For the team: which languages people ask for most.
create view public.app_language_request_counts with (security_invoker = true) as
  select lower(btrim(language)) as language, count(*) as requests, max(created_at) as latest
  from public.app_language_requests group by 1 order by 2 desc;
revoke all on public.app_language_request_counts from anon, authenticated;
