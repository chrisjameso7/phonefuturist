-- PF Camera: the Camera Lab score, posted and ranked like PF Volume.
-- score_a = overall score, score_b = speed; every measurement is in scores.
alter table public.app_test_results drop constraint if exists app_test_results_test_check;
alter table public.app_test_results add constraint app_test_results_test_check check (test in ('full', 'volume', 'camera'));
alter table public.app_test_results drop constraint if exists app_test_results_test_version_check;
alter table public.app_test_results add constraint app_test_results_test_version_check check (test_version ~ '^pf-(bench-full|volume|camera)-[0-9]{1,3}$');
