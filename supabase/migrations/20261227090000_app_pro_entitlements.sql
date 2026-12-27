-- PF Labs Pro: which accounts have it, and the purchase that proves it. One row per purchase.
-- Server only: the website checks each purchase with the seller before writing here.
create table if not exists public.app_pro_entitlements (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users (id) on delete cascade,
  source text not null check (source in ('play', 'bachs')),
  product text not null check (product in ('monthly', 'lifetime')),
  -- SHA-256 of the purchase reference, so one purchase can't unlock two accounts.
  purchase_hash text not null unique check (purchase_hash ~ '^[0-9a-f]{64}$'),
  -- Needed to ask the seller again later (renewals and refunds).
  purchase_ref text not null check (char_length(purchase_ref) between 8 and 2048),
  active boolean not null default true,
  expires_at timestamptz,
  checked_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  check (product = 'lifetime' or expires_at is not null)
);
create index if not exists app_pro_entitlements_user on public.app_pro_entitlements (user_id);
alter table public.app_pro_entitlements enable row level security;
revoke all on public.app_pro_entitlements from anon, authenticated;
grant select, insert, update, delete on public.app_pro_entitlements to service_role;
comment on table public.app_pro_entitlements is 'PF Labs Pro purchases by account. Written only by the server after checking with Google Play or Bachs.';
