begin;
create table petal_private.phone_access_events(
 family_id uuid not null, teen_id uuid not null, version bigint not null,
 request_id uuid unique not null, actor uuid not null, locked boolean not null,
 changed_at timestamptz not null default clock_timestamp(),
 primary key(family_id,teen_id,version)
);
alter table petal_private.phone_access_events enable row level security;
revoke all on petal_private.phone_access_events from public,anon,authenticated,service_role;

create function petal_private.phone_access(f uuid,t uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare latest petal_private.phone_access_events%rowtype; stamp timestamptz; start_day date;
 today date:=(now() at time zone 'America/Costa_Rica')::date; d date; a jsonb; streak int:=0;
begin
 select * into latest from petal_private.phone_access_events where family_id=f and teen_id=t order by version desc limit 1;
 select changed_at into stamp from petal_private.phone_access_events where family_id=f and teen_id=t and locked order by version desc limit 1;
 start_day:=(stamp at time zone 'America/Costa_Rica')::date;
 if latest.locked then
  d:=today;
  if not (petal_private.attitude_day(f,t,d)->>'published')::boolean then d:=d-1;end if;
  while d>start_day and streak<7 loop
   a:=petal_private.attitude_day(f,t,d);
   exit when not coalesce((a->>'published')::boolean and (a->>'clean')::boolean,false);
   streak:=streak+1; d:=d-1;
  end loop;
 end if;
 return jsonb_build_object('version',coalesce(latest.version,0),'locked',coalesce(latest.locked,false),
 'locks',coalesce((select jsonb_agg(jsonb_build_object('version',version,'locked_on',(changed_at at time zone 'America/Costa_Rica')::date) order by version) from petal_private.phone_access_events where family_id=f and teen_id=t and locked),'[]'::jsonb),
 'locked_at',stamp,'locked_on',start_day,'unlocked_at',case when not latest.locked then latest.changed_at end,
 'unlocked_on',case when not latest.locked then (latest.changed_at at time zone 'America/Costa_Rica')::date end,
 'days_remaining',case when latest.locked then 7-streak else 0 end);
end $$;

create function public.set_phone_access(p_family_id uuid,p_teen_id uuid,p_expected_version bigint,p_active boolean,p_request_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare s jsonb; prior petal_private.phone_access_events%rowtype;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 if p_active is null or p_expected_version is null or p_request_id is null then raise exception 'missing_phone_action';end if;
 perform pg_advisory_xact_lock(hashtextextended(p_teen_id::text,82));
 select * into prior from petal_private.phone_access_events where request_id=p_request_id;
 if found then
  if prior.family_id<>p_family_id or prior.teen_id<>p_teen_id or prior.actor<>auth.uid() or prior.locked=p_active or prior.version<>p_expected_version+1 then raise exception 'request_conflict';end if;
 else
  s:=petal_private.phone_access(p_family_id,p_teen_id);
  if (s->>'version')::bigint<>p_expected_version or (s->>'locked')::boolean<>p_active then raise exception 'stale_phone_action';end if;
  if p_active and (s->>'days_remaining')::int>0 then raise exception 'attitude_streak_required';end if;
  insert into petal_private.phone_access_events(family_id,teen_id,version,request_id,actor,locked)
  values(p_family_id,p_teen_id,p_expected_version+1,p_request_id,auth.uid(),not p_active);
 end if;
 return jsonb_build_object('request_id',p_request_id,'status','saved');
end $$;

alter function public.get_parent_rewards(uuid,uuid) rename to parent_rewards_before_pq008;
alter function public.get_teen_rewards() rename to teen_rewards_before_pq008;
create function public.get_parent_rewards(p_family_id uuid,p_teen_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare r jsonb:=public.parent_rewards_before_pq008(p_family_id,p_teen_id);
begin return r||jsonb_build_object('phone_access',petal_private.phone_access(p_family_id,p_teen_id));end $$;
create function public.get_teen_rewards() returns jsonb language plpgsql stable security definer set search_path='' as $$
declare r jsonb:=public.teen_rewards_before_pq008();
begin return r||jsonb_build_object('phone_access',petal_private.phone_access((r->>'family_id')::uuid,(r->>'teen_id')::uuid));end $$;

alter table public.period_date_ranges add column phone_version bigint not null default 0;
create function public.upsert_reviewed_period_range(p_installation_id uuid,p_enrollment_generation uuid,p_record_id uuid,p_start_date date,p_end_date date,p_phone_version bigint)
returns jsonb language plpgsql security definer set search_path='' as $$
declare i public.health_installations%rowtype; answer jsonb;
begin
 i:=petal_private.require_health_installation(p_installation_id,p_enrollment_generation);
 if p_phone_version is null or (p_phone_version<>0 and not exists(
  select 1 from petal_private.phone_access_events where family_id=i.family_id and teen_id=i.teen_id and version=p_phone_version and not locked
 )) then raise exception 'invalid_phone_version';end if;
 answer:=petal_private.upsert_period_range(p_installation_id,p_enrollment_generation,p_record_id,p_start_date,p_end_date);
 update public.period_date_ranges set phone_version=greatest(phone_version,p_phone_version)
 where installation_id=i.installation_id and user_id=i.user_id and enrollment_generation=i.enrollment_generation and record_id=p_record_id;
 return answer;
end $$;
revoke execute on function public.upsert_reviewed_period_range(uuid,uuid,uuid,date,date,bigint) from public,anon,service_role;
grant execute on function public.upsert_reviewed_period_range(uuid,uuid,uuid,date,date,bigint) to authenticated;
do $upgrade$
declare def text:=pg_get_functiondef('public.get_parent_health_month(uuid,uuid,date)'::regprocedure);
begin
 if position('coalesce(r.end_date,today)' in def)=0 then raise exception 'Unexpected health month definition';end if;
 def:=replace(def,'declare today date:', 'declare phone jsonb; today date:');
 def:=replace(def,'perform petal_private.require_reward_parent(p_family_id,p_teen_id);','perform petal_private.require_reward_parent(p_family_id,p_teen_id); phone:=petal_private.phone_access(p_family_id,p_teen_id);');
 def:=replace(def,'coalesce(r.end_date,today)', $cap$coalesce(r.end_date,(select min((e->>'locked_on')::date) from jsonb_array_elements(phone->'locks') e where (e->>'version')::bigint>r.phone_version and (e->>'locked_on')::date>=r.start_date),case when (phone->>'locked')::boolean then greatest(r.start_date,(phone->>'locked_on')::date) end,today)$cap$);
 if position('phone:=' in def)=0 then raise exception 'Unexpected health guard';end if;
 execute def;
end $upgrade$;
revoke execute on function petal_private.phone_access(uuid,uuid),public.parent_rewards_before_pq008(uuid,uuid),public.teen_rewards_before_pq008() from public,anon,authenticated,service_role;
revoke execute on function public.set_phone_access(uuid,uuid,bigint,boolean,uuid),public.get_parent_rewards(uuid,uuid),public.get_teen_rewards() from public,anon,service_role;
grant execute on function public.set_phone_access(uuid,uuid,bigint,boolean,uuid),public.get_parent_rewards(uuid,uuid),public.get_teen_rewards() to authenticated;
select to_regprocedure('public.set_phone_access(uuid,uuid,bigint,boolean,uuid)') is not null phone_access_ready,
 not has_function_privilege('anon','public.set_phone_access(uuid,uuid,bigint,boolean,uuid)','execute') anonymous_blocked,
 not has_table_privilege('authenticated','petal_private.phone_access_events','select') private_events;
commit;
