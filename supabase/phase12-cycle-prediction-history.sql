-- Development owner apply after Parent Rewards and shared-health upgrades.
-- Read-only dates already shared by the selected Teen; projections remain on device.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$ begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regprocedure('petal_private.require_reward_parent(uuid,uuid)') is null
  or to_regprocedure('petal_private.health_visible(uuid,uuid,uuid)') is null
  or to_regclass('public.health_installations') is null
  or to_regclass('public.period_date_ranges') is null
  or to_regclass('petal_private.health_wipe_commands') is null then
  raise exception 'Expected Parent authorization and shared-health schema required';end if;
end $$;

create or replace function public.get_parent_cycle_prediction_history(p_family_id uuid,p_teen_id uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare today date:=(current_timestamp at time zone 'America/Costa_Rica')::date;answer jsonb;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 with visible_installations as (
  select i.* from public.health_installations i
  where i.family_id=p_family_id and i.teen_id=p_teen_id
   and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)
   -- A pending/claimed wipe must not feed a forecast while its removal is pending.
   and not exists(select 1 from petal_private.health_wipe_commands w
    where w.installation_id=i.installation_id and w.target_user_id=i.user_id
     and w.enrollment_generation=i.enrollment_generation and w.family_id=i.family_id and w.teen_id=i.teen_id
     and w.acknowledged_at is null and (w.claimed_at is not null or
      (w.expires_at>current_timestamp and exists(select 1 from public.memberships m
       where m.family_id=w.family_id and m.user_id=w.issuer_user_id and m.role='parent' and m.active))))
 ), shared_ranges as (
  select distinct r.start_date,r.end_date from public.period_date_ranges r
  join visible_installations i on i.installation_id=r.installation_id and i.user_id=r.user_id
   and i.enrollment_generation=r.enrollment_generation and i.family_id=r.family_id and i.teen_id=r.teen_id
  where r.family_id=p_family_id and r.teen_id=p_teen_id and r.start_date<=today
 ), selected_starts as (
  select distinct start_date from shared_ranges order by start_date desc limit 13
 )
 select jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'as_of_date',today,
  'shared_status_available',exists(select 1 from visible_installations),
  'period_history',(select coalesce(jsonb_agg(jsonb_build_object('start_date',r.start_date,'end_date',r.end_date)
   order by r.start_date,r.end_date nulls last),'[]'::jsonb)
   from shared_ranges r join selected_starts s using(start_date))) into answer;
 return answer;
end $$;
revoke execute on function public.get_parent_cycle_prediction_history(uuid,uuid) from public,anon;
grant execute on function public.get_parent_cycle_prediction_history(uuid,uuid) to authenticated;
notify pgrst,'reload schema';
select
 exists(select 1 from pg_proc where oid='public.get_parent_cycle_prediction_history(uuid,uuid)'::regprocedure
  and provolatile='s' and prosecdef and proconfig @> array['search_path=""']) as cycle_history_ready,
 not has_function_privilege('anon','public.get_parent_cycle_prediction_history(uuid,uuid)','EXECUTE') as anonymous_history_blocked,
 not exists(select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace
  where n.nspname='petal_private' and c.relname in ('health_wipe_commands','health_alert_recipients','health_installation_generations')
   and (has_table_privilege('anon',c.oid,'SELECT') or has_table_privilege('authenticated',c.oid,'SELECT'))) as private_tables_still_blocked;
commit;
