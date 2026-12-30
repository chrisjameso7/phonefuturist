-- Polls on phonefuturist.com, open to every reader. One vote per browser; the Worker checks each vote
-- before it gets here, so these functions answer only to the server key.
alter table public.concept_polls add column if not exists hidden_at timestamptz;

create table if not exists private.poll_votes (
  poll_id uuid not null references public.concept_polls(id) on delete cascade,
  voter text not null check (voter ~ '^[a-f0-9]{64}$'),
  choice text not null,
  voted_at timestamptz not null default now(),
  primary key (poll_id, voter)
);
alter table private.poll_votes enable row level security;
revoke all on private.poll_votes from public, anon, authenticated;

create or replace function public.polls_list(p_voter text default null, p_staff boolean default false)
returns jsonb language sql stable security definer set search_path = '' as $$
  select coalesce(jsonb_agg(jsonb_build_object(
    'id', p.id, 'question', p.prediction_topic, 'closesAt', p.closes_at, 'open', p.closes_at > now() and not p.resolved,
    'winner', case when p.resolved then p.winning_fork end, 'source', case when p.resolved then p.resolution_source end,
    'hidden', p.hidden_at is not null, 'total', v.total, 'mine', v.mine,
    'options', (select jsonb_agg(jsonb_build_object('text', f.choice, 'votes',
        (select count(*) from private.poll_votes c where c.poll_id = p.id and c.choice = f.choice)) order by f.n)
      from unnest(p.forks) with ordinality f(choice, n))
  ) order by (p.closes_at > now() and not p.resolved) desc, p.created_at desc), '[]'::jsonb)
  from (select * from public.concept_polls order by created_at desc limit 50) p
  cross join lateral (select count(*) as total, max(b.choice) filter (where b.voter = p_voter) as mine
    from private.poll_votes b where b.poll_id = p.id) v
  where p_staff or (p.hidden_at is null and (v.total > 0 or (p.closes_at > now() and not p.resolved)));
$$;
revoke all on function public.polls_list(text, boolean) from public, anon, authenticated;
grant execute on function public.polls_list(text, boolean) to service_role;

create or replace function public.poll_vote(p_poll uuid, p_choice text, p_voter text)
returns text language plpgsql security definer set search_path = '' as $$
declare poll public.concept_polls;
begin
  select * into poll from public.concept_polls where id = p_poll;
  if not found or poll.hidden_at is not null or poll.resolved or poll.closes_at <= now() then return 'closed'; end if;
  if p_choice is null or not (p_choice = any(poll.forks)) then return 'invalid'; end if;
  insert into private.poll_votes(poll_id, voter, choice) values (p_poll, p_voter, p_choice) on conflict do nothing;
  return case when found then 'ok' else 'already' end;
end;
$$;
revoke all on function public.poll_vote(uuid, text, text) from public, anon, authenticated;
grant execute on function public.poll_vote(uuid, text, text) to service_role;
