-- Posting from a shared network (a campus or office Wi-Fi) hit the 10-an-hour limit quickly.
-- Raise the per-network limit to 60 posts an hour for PF Bench, PF Bench Full and PF Volume.
create or replace function public.post_app_benchmark(p jsonb)
returns text language plpgsql security definer set search_path = '' as $$
declare recent integer;
begin
  select count(*) into recent from public.app_benchmark_results
    where ip_hash = p->>'ip_hash' and submitted_at > now() - interval '1 hour';
  if recent >= 60 then return 'rate_limited'; end if;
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
  if recent >= 60 then return 'rate_limited'; end if;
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
