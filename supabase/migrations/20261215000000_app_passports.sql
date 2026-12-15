-- Device Passport: signed reports shared from the PF Labs app. Public by link only; the
-- app keeps a delete key so the owner can take a report down.
create table if not exists public.app_passports (
  id text primary key check (id ~ '^[A-Za-z0-9]{10}$'),
  install_hash text not null,
  integrity text not null check (integrity in ('verified', 'unverified', 'failed')),
  device_label text not null check (char_length(device_label) between 2 and 120),
  report jsonb not null check (pg_column_size(report) < 24000),
  delete_hash text not null,
  ip_hash text not null,
  created_at timestamptz not null default now()
);
create index if not exists app_passports_ip_recent on public.app_passports (ip_hash, created_at desc);
create index if not exists app_passports_created on public.app_passports (created_at desc);
alter table public.app_passports enable row level security;
-- No table policies: reads go through app_passport(), writes through the server key.

create or replace function public.post_app_passport(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_passports
    where ip_hash = p->>'ip_hash' and created_at > now() - interval '1 hour';
  if recent >= 10 then return 'rate_limited'; end if;
  insert into public.app_passports (id, install_hash, integrity, device_label, report, delete_hash, ip_hash)
  values (p->>'id', p->>'install_hash', p->>'integrity', p->>'device_label', p->'report', p->>'delete_hash', p->>'ip_hash');
  return 'ok';
end $$;
revoke all on function public.post_app_passport(jsonb) from public, anon, authenticated;
grant execute on function public.post_app_passport(jsonb) to service_role;

create or replace function public.delete_app_passport(p_id text, p_delete_hash text)
returns boolean language sql security definer set search_path = '' as $$
  with gone as (delete from public.app_passports where id = p_id and delete_hash = p_delete_hash returning 1)
  select exists (select 1 from gone);
$$;
revoke all on function public.delete_app_passport(text, text) from public, anon, authenticated;
grant execute on function public.delete_app_passport(text, text) to service_role;

-- One report by its link id. Never returns the install, delete or network hashes.
create or replace function public.app_passport(p_id text)
returns table (id text, integrity text, device_label text, report jsonb, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select a.id, a.integrity, a.device_label, a.report, a.created_at from public.app_passports a where a.id = p_id;
$$;
revoke all on function public.app_passport(text) from public;
grant execute on function public.app_passport(text) to anon, authenticated, service_role;
