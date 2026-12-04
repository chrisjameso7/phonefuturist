-- PF Bench Lite 2: separate boards per form factor, grouping by model code,
-- and the browser each run came from.
alter table public.benchmark_results
  add column form_factor text not null default 'phone' check (form_factor in ('phone','tablet','desktop')),
  add column model_code text check (model_code is null or (char_length(model_code) between 2 and 40 and model_code ~ '^[A-Za-z0-9][A-Za-z0-9 _.+-]*$')),
  add column browser text check (browser is null or (char_length(browser) between 2 and 40 and browser ~ '^[A-Za-z0-9 .]+$'));

alter table public.benchmark_results
  drop constraint benchmark_results_single_core_check,
  drop constraint benchmark_results_multi_core_check,
  drop constraint benchmark_results_gpu_check,
  drop constraint benchmark_results_memory_check,
  drop constraint benchmark_results_overall_check,
  add constraint benchmark_results_single_core_check check (single_core between 1 and 1000000),
  add constraint benchmark_results_multi_core_check check (multi_core between 1 and 1000000),
  add constraint benchmark_results_gpu_check check (gpu between 1 and 1000000),
  add constraint benchmark_results_memory_check check (memory between 1 and 1000000),
  add constraint benchmark_results_overall_check check (overall between 1 and 1000000);

create index benchmark_results_board on public.benchmark_results (benchmark_version, form_factor, device_key);

-- Medians per model on one board. The shown name is the one most posters used.
create function public.benchmark_board(p_version text, p_form_factor text)
returns table (device_label text, model_code text, runs bigint, single_core integer, multi_core integer, gpu integer, memory integer, overall integer)
language sql stable security definer set search_path = '' as $$
  select
    mode() within group (order by r.device_label),
    max(r.model_code),
    count(*),
    percentile_disc(0.5) within group (order by r.single_core),
    percentile_disc(0.5) within group (order by r.multi_core),
    percentile_disc(0.5) within group (order by r.gpu),
    percentile_disc(0.5) within group (order by r.memory),
    percentile_disc(0.5) within group (order by r.overall)
  from public.benchmark_results r
  where r.benchmark_version = p_version and r.form_factor = p_form_factor
  group by r.device_key
  order by 8 desc
  limit 100
$$;

revoke all on function public.benchmark_board(text, text) from public;
grant execute on function public.benchmark_board(text, text) to anon, authenticated;
