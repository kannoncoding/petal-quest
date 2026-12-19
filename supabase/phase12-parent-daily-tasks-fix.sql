-- DEVELOPMENT ONLY. Prepared forward repair; not executed by Codex.
-- Owner SQL Editor: apply once to the existing Phase10-or-later Dev schema.
-- No reset, historical backfill, submission, decision, accounting or wallet write.
-- Either dashboard request containing today now creates schedule snapshots
-- independently of Teen opening the UI or submitting work.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';

do $preflight$
begin
 if current_user in ('anon','authenticated') then
  raise exception 'Owner SQL Editor required';
 end if;
 if to_regprocedure('petal_private.wake_family_events_worker()') is null
  or to_regprocedure('petal_private.get_parent_dashboard(uuid,uuid,date,date)') is null
  or to_regprocedure('petal_private.get_teen_dashboard(date,date)') is null
  or to_regprocedure('petal_private.materialize_teen_tasks_core()') is null
  or to_regprocedure('petal_private.day_task_manifest(uuid,uuid,date)') is null
  or to_regclass('public.day_tasksets') is null
  or to_regclass('public.vacation_policy_versions') is null
  or to_regclass('cron.job') is null then
  raise exception 'Expected Phase10-or-later Dev schema is missing; stop';
 end if;
 if strpos(pg_get_functiondef('petal_private.wake_family_events_worker()'::regprocedure),
   'https://hijtwgugzzpjjkuutyfy.supabase.co/functions/v1/swift-worker')=0
  or (select count(*) from cron.job where jobname='petal-family-events-development'
    and strpos(command,'https://hijtwgugzzpjjkuutyfy.supabase.co/functions/v1/swift-worker')>0)<>1 then
  raise exception 'Fixed Petal Quest Dev route guard failed; stop';
 end if;
 if to_regprocedure('petal_private.get_parent_dashboard_before_daily_tasks(uuid,uuid,date,date)') is not null
  or to_regprocedure('petal_private.get_teen_dashboard_before_daily_tasks(date,date)') is not null
  or to_regprocedure('petal_private.ensure_today_tasks(uuid,uuid)') is not null then
  raise exception 'Parent daily-task repair already installed; do not rerun';
 end if;

end
$preflight$;

-- Shared internal current-day materializer: callable only by owner functions.
-- It never impersonates a Teen and never manufactures submissions or decisions.
create function petal_private.ensure_today_tasks(p_family_id uuid,p_teen_id uuid)
returns void language plpgsql security definer set search_path='' as $$
declare
 u uuid:=petal_private.require_identity();
 today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;
 archived boolean:=false;
begin
 perform 1 from public.families where id=p_family_id for update;
 if not exists(select 1 from public.memberships where user_id=u and active
   and family_id=p_family_id and (role='parent' or (role='teen' and actor_id=p_teen_id)))
  or not exists(select 1 from public.family_actors where family_id=p_family_id and id=p_teen_id and role='teen') then
  raise exception 'family_access_required' using errcode='42501';
 end if;
 if to_regclass('public.tracker_import_days') is not null then
  execute 'select exists(select 1 from public.tracker_import_days where family_id=$1 and teen_id=$2 and local_date=$3)'
   into archived using p_family_id,p_teen_id,today;
 end if;
 if archived
  or exists(select 1 from public.day_tasksets where family_id=p_family_id and teen_id=p_teen_id and local_date=today)
  or exists(select 1 from public.day_results where family_id=p_family_id and teen_id=p_teen_id and local_date=today and first_published_at is not null) then
  return;
 end if;
   -- Identical candidate selection to materialize_teen_tasks_core. Existing
   -- occurrence_title_before_insert and zz_phase10_vacation_snapshot triggers
   -- choose effective versions/weekdays/enabled state and vacation allocation.
   insert into public.task_occurrences(family_id,definition_id,teen_id,rule_version_id,local_date,points_snapshot,due_at,title_snapshot)
   select d.family_id,d.id,p_teen_id,r.id,today,r.points,
    case when r.local_due_time is not null then (today+r.local_due_time) at time zone 'America/Costa_Rica' end,d.title
   from public.task_definitions d join public.rule_versions r on r.definition_id=d.id and r.current_version
   where d.family_id=p_family_id and ((d.enabled and extract(dow from today)::integer=any(r.weekdays))
    or exists(select 1 from public.catalogue_versions v where v.family_id=d.family_id
     and v.catalogue_key=d.catalogue_key and v.kind in ('task','rule') and v.effective_from<=today))
   on conflict(definition_id,teen_id,local_date,slot_key) do nothing;
   if (select coalesce(sum(points_snapshot),0) from public.task_occurrences
    where family_id=p_family_id and teen_id=p_teen_id and local_date=today)<>100 then
    raise exception 'day_taskset_must_total_100';
   end if;
   insert into public.day_tasksets(family_id,teen_id,local_date,expected_tasks)
   values(p_family_id,p_teen_id,today,petal_private.day_task_manifest(p_family_id,p_teen_id,today)) on conflict do nothing;
end $$;
revoke execute on function petal_private.ensure_today_tasks(uuid,uuid) from public,anon,authenticated;

-- Preserve whatever outer wrappers are installed, including optional archive fields.
alter function petal_private.get_parent_dashboard(uuid,uuid,date,date)
 rename to get_parent_dashboard_before_daily_tasks;
create function petal_private.get_parent_dashboard(p_family_id uuid,p_teen_id uuid,p_from date,p_to date)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
 u uuid:=petal_private.require_identity(true);
 f uuid;t uuid;
 today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;
begin
 select family_id into f from public.memberships
 where user_id=u and active and role='parent' and (p_family_id is null or family_id=p_family_id);
 if f is null then raise exception 'parent_required' using errcode='42501';end if;
 if p_from is null or p_to is null or p_from>p_to or p_to-p_from>366 then raise exception 'invalid_history_range';end if;
 select id into t from public.family_actors where family_id=f and role='teen' and (p_teen_id is null or id=p_teen_id)
 order by enrolled_at,id limit 1;
 if p_teen_id is not null and t is null then raise exception 'teen_required';end if;
 if t is not null and today between p_from and p_to then perform petal_private.ensure_today_tasks(f,t);end if;
 return petal_private.get_parent_dashboard_before_daily_tasks(f,coalesce(t,p_teen_id),p_from,p_to);
end $$;

alter function petal_private.get_teen_dashboard(date,date) rename to get_teen_dashboard_before_daily_tasks;
create function petal_private.get_teen_dashboard(p_from date,p_to date)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
 u uuid:=petal_private.require_identity();
 m public.memberships%rowtype;
 today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;
begin
 select * into m from public.memberships where user_id=u and active and role='teen';
 if not found then raise exception 'teen_required' using errcode='42501';end if;
 if p_from is null or p_to is null or p_from>p_to or p_to-p_from>366 then raise exception 'invalid_history_range';end if;
 if today between p_from and p_to then perform petal_private.ensure_today_tasks(m.family_id,m.actor_id);end if;
 return petal_private.get_teen_dashboard_before_daily_tasks(p_from,p_to);
end $$;
-- Rebind the existing public entrypoints to the new outer function names.
create or replace function public.get_parent_dashboard(p_family_id uuid,p_teen_id uuid,p_from date,p_to date)
returns jsonb language sql security invoker set search_path='' as $$
 select petal_private.get_parent_dashboard(p_family_id,p_teen_id,p_from,p_to);
$$;
create or replace function public.get_teen_dashboard(p_from date,p_to date)
returns jsonb language sql security invoker set search_path='' as $$
 select petal_private.get_teen_dashboard(p_from,p_to);
$$;
revoke execute on function petal_private.get_parent_dashboard_before_daily_tasks(uuid,uuid,date,date),
 petal_private.get_teen_dashboard_before_daily_tasks(date,date) from public,anon,authenticated;
revoke execute on function petal_private.get_parent_dashboard(uuid,uuid,date,date),
 petal_private.get_teen_dashboard(date,date) from public,anon;
revoke execute on function public.get_parent_dashboard(uuid,uuid,date,date),
 public.get_teen_dashboard(date,date) from public,anon;
grant execute on function public.get_parent_dashboard(uuid,uuid,date,date),
 public.get_teen_dashboard(date,date) to authenticated;
grant execute on function petal_private.get_parent_dashboard(uuid,uuid,date,date),
 petal_private.get_teen_dashboard(date,date) to authenticated;
commit;

-- Installation receipt only: no family identifiers, content or live mutations.
select
 (strpos(pg_get_functiondef('petal_private.get_parent_dashboard(uuid,uuid,date,date)'::regprocedure),'ensure_today_tasks')>0) as parent_today_materialization_ready,
 (strpos(pg_get_functiondef('petal_private.get_teen_dashboard(date,date)'::regprocedure),'ensure_today_tasks')>0) as teen_today_materialization_ready,
 (to_regprocedure('petal_private.get_parent_dashboard_before_daily_tasks(uuid,uuid,date,date)') is not null
  and to_regprocedure('petal_private.get_teen_dashboard_before_daily_tasks(date,date)') is not null) as previous_wrappers_preserved,
 (select bool_and(relrowsecurity) from pg_class where oid in
  ('public.task_occurrences'::regclass,'public.day_tasksets'::regclass)) as task_rls_enabled,
 not has_function_privilege('anon','petal_private.get_parent_dashboard(uuid,uuid,date,date)','EXECUTE') as anonymous_dashboard_blocked,
 not has_function_privilege('authenticated','petal_private.ensure_today_tasks(uuid,uuid)','EXECUTE') as internal_materializer_blocked;
