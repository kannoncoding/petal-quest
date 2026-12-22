-- Parent may record an explicit end without restarting automatic tracking
begin;
set local lock_timeout='5s';
create or replace function public.edit_shared_cycle(p_family_id uuid,p_teen_id uuid,p_record_id uuid,p_version uuid,p_start date,p_end date)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r public.period_date_ranges%rowtype; today date:=(current_timestamp at time zone 'America/Costa_Rica')::date;
 phone jsonb;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 select x.* into r from public.period_date_ranges x join public.health_installations i using(installation_id,user_id,enrollment_generation,family_id,teen_id)
 where x.family_id=p_family_id and x.teen_id=p_teen_id and x.record_id=p_record_id and x.edit_version=p_version
 and petal_private.health_visible(i.family_id,i.teen_id,i.user_id) and petal_private.cycle_device_ready(i) for update of x;
 if not found then return jsonb_build_object('status','conflict');end if;
 if p_start is null or p_start>today or p_end<p_start or p_end>today then raise exception 'invalid_period_range';end if;
 perform pg_advisory_xact_lock(hashtextextended(p_teen_id::text,82));
 phone:=petal_private.phone_access(p_family_id,p_teen_id);
 if p_end is null and ((phone->>'locked')::boolean or exists(
 select 1 from jsonb_array_elements(phone->'locks') e where (e->>'version')::bigint>r.phone_version and (e->>'locked_on')::date>=r.start_date and r.end_date is null
 )) then return jsonb_build_object('status','paused');end if;
 if exists(select 1 from public.period_date_ranges x where x.user_id=r.user_id and x.edit_version<>r.edit_version and
 daterange(x.start_date,coalesce(x.end_date,today),'[]') && daterange(p_start,coalesce(p_end,today),'[]')) then raise exception 'overlapping_period_range';end if;
 if (r.start_date,r.end_date) is distinct from (p_start,p_end) then
 update public.period_date_ranges set prior_start=coalesce(prior_start,start_date),prior_end=case when prior_start is null then end_date else prior_end end,
 start_date=p_start,end_date=p_end,phone_version=(phone->>'version')::bigint
 where edit_version=p_version and user_id=r.user_id and record_id=p_record_id;
 end if;
 return jsonb_build_object('status','saved');
end $$;

revoke all on function public.edit_shared_cycle(uuid,uuid,uuid,uuid,date,date) from public,anon,service_role;
grant execute on function public.edit_shared_cycle(uuid,uuid,uuid,uuid,date,date) to authenticated;
notify pgrst,'reload schema';
select strpos(pg_get_functiondef('public.edit_shared_cycle(uuid,uuid,uuid,uuid,date,date)'::regprocedure),'if p_end is null and')>0 as cycle_closure_ready,
 has_function_privilege('authenticated','public.edit_shared_cycle(uuid,uuid,uuid,uuid,date,date)','execute') as authenticated_ready,
 not has_function_privilege('anon','public.edit_shared_cycle(uuid,uuid,uuid,uuid,date,date)','execute') as anonymous_blocked;
commit;
