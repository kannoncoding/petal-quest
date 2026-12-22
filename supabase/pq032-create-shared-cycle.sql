begin;
set local lock_timeout='5s';
-- Only a Teen enrollment syncing shared dates can receive a new cycle
alter table public.health_installations add column cycle_inbox_generation uuid;
alter table public.period_date_ranges add column parent_created boolean not null default false;
create function public.sync_shared_cycles(p_installation_id uuid,p_enrollment_generation uuid,p_ack uuid default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare i public.health_installations%rowtype;
begin
 i:=petal_private.require_health_installation(p_installation_id,p_enrollment_generation);
 if not petal_private.cycle_device_ready(i) then raise exception 'wipe_pending';end if;
 update public.health_installations set cycle_inbox_generation=i.enrollment_generation
 where installation_id=i.installation_id and user_id=i.user_id and cycle_inbox_generation is distinct from i.enrollment_generation;
 if p_ack is not null then
 update public.period_date_ranges set prior_start=null,prior_end=null,parent_created=false where installation_id=i.installation_id and user_id=i.user_id
 and enrollment_generation=i.enrollment_generation and edit_version=p_ack;
 if not found then raise exception 'refresh_cycle';end if;
 end if;
 return jsonb_build_object('records',coalesce((select jsonb_agg(jsonb_build_object(
 'parent_created',parent_created,'record_id',record_id,'version',edit_version,'start_date',start_date,'end_date',end_date,'prior_start',prior_start,'prior_end',prior_end,'phone_version',phone_version))
 from public.period_date_ranges where installation_id=i.installation_id and user_id=i.user_id and enrollment_generation=i.enrollment_generation and prior_start is not null),'[]'::jsonb));
end $$;


create function public.create_shared_cycle(p_family_id uuid,p_teen_id uuid,p_record_id uuid,p_start date,p_end date)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
 device public.health_installations%rowtype;
 candidate public.health_installations%rowtype;
 existing public.period_date_ranges%rowtype;
 today date:=(current_timestamp at time zone 'America/Costa_Rica')::date;
 phone jsonb;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 perform 1 from public.families where id=p_family_id for update;
 perform pg_advisory_xact_lock(hashtextextended(p_teen_id::text,82));
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 if p_record_id is null or p_start is null or not isfinite(p_start) or p_start>today or p_end<p_start or p_end>today then
  return jsonb_build_object('status','invalid_dates');
 end if;
 for candidate in select i.* from public.health_installations i
 join public.memberships m on m.family_id=i.family_id and m.actor_id=i.teen_id and m.user_id=i.user_id
 where i.family_id=p_family_id and i.teen_id=p_teen_id and m.active and m.role='teen'
 and i.cycle_inbox_generation=i.enrollment_generation and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)
 and petal_private.cycle_device_ready(i) for update of i,m loop
  if device.installation_id is not null then return jsonb_build_object('status','multiple_devices');end if;
  device:=candidate;
 end loop;
 if device.installation_id is null then return jsonb_build_object('status','not_ready');end if;
 select * into existing from public.period_date_ranges
 where user_id=device.user_id and installation_id=device.installation_id and enrollment_generation=device.enrollment_generation and record_id=p_record_id;
 if found then
  if (existing.start_date,existing.end_date) is distinct from (p_start,p_end) then return jsonb_build_object('status','conflict');end if;
  return jsonb_build_object('status','saved');
 end if;
 phone:=petal_private.phone_access(p_family_id,p_teen_id);
 if p_end is null and (phone->>'locked')::boolean is not false then return jsonb_build_object('status','paused');end if;
 if exists(select 1 from public.period_date_ranges r where r.family_id=p_family_id and r.teen_id=p_teen_id and
 daterange(r.start_date,coalesce(r.end_date,today),'[]') && daterange(p_start,coalesce(p_end,today),'[]')) then
  return jsonb_build_object('status','overlap');
 end if;
 insert into public.period_date_ranges(installation_id,user_id,enrollment_generation,record_id,family_id,teen_id,start_date,end_date,phone_version,prior_start,prior_end,parent_created)
 values(device.installation_id,device.user_id,device.enrollment_generation,p_record_id,p_family_id,p_teen_id,p_start,p_end,(phone->>'version')::bigint,p_start,p_end,true);
 return jsonb_build_object('status','saved');
end $$;
revoke all on function public.create_shared_cycle(uuid,uuid,uuid,date,date),public.sync_shared_cycles(uuid,uuid,uuid) from public,anon,service_role;
grant execute on function public.create_shared_cycle(uuid,uuid,uuid,date,date),public.sync_shared_cycles(uuid,uuid,uuid) to authenticated;
notify pgrst,'reload schema';
select has_function_privilege('authenticated','public.create_shared_cycle(uuid,uuid,uuid,date,date)','execute') as creation_ready,
 has_function_privilege('authenticated','public.sync_shared_cycles(uuid,uuid,uuid)','execute') as teen_sync_ready,
 not has_function_privilege('anon','public.create_shared_cycle(uuid,uuid,uuid,date,date)','execute')
 and not has_function_privilege('anon','public.sync_shared_cycles(uuid,uuid,uuid)','execute') as anonymous_blocked;
commit;
