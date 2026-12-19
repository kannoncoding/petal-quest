-- Owner apply: exact Teen-computed results, never a server forecast.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$ begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required'; end if;
 if to_regprocedure('petal_private.require_health_installation(uuid,uuid)') is null or
 to_regprocedure('petal_private.require_reward_parent(uuid,uuid)') is null then raise exception 'Shared health and Parent Rewards required'; end if;
end $$;
create table if not exists petal_private.teen_cycle_estimate_publications (
 installation_id uuid not null,user_id uuid not null,enrollment_generation uuid not null,
 family_id uuid not null,teen_id uuid not null,source_digest text not null,
 status text not null,expected_start date,expected_end date,calculated_on date not null,valid_through date,
 algorithm_version text not null,published_at timestamptz not null default clock_timestamp(),
 primary key(installation_id,user_id,enrollment_generation)
);
alter table petal_private.teen_cycle_estimate_publications enable row level security;
revoke all on petal_private.teen_cycle_estimate_publications from public,anon,authenticated;

create or replace function petal_private.cycle_estimate_sources(i uuid,u uuid,g uuid,f uuid,t uuid) returns jsonb
language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(jsonb_build_object('record_id',record_id,'start_date',start_date,'end_date',end_date) order by record_id),'[]'::jsonb)
 from public.period_date_ranges where installation_id=i and user_id=u and enrollment_generation=g and family_id=f and teen_id=t
$$;
revoke all on function petal_private.cycle_estimate_sources(uuid,uuid,uuid,uuid,uuid) from public,anon,authenticated;

create or replace function public.publish_teen_cycle_estimate(p_installation_id uuid,p_enrollment_generation uuid,p_source_periods jsonb,p_status text,p_expected_start date,p_expected_end date,p_calculated_on date,p_valid_through date,p_algorithm_version text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare i public.health_installations%rowtype; sources jsonb; actual jsonb; latest date; starts integer;
 today date:=(current_timestamp at time zone 'America/Costa_Rica')::date;
begin
 i:=petal_private.require_health_installation(p_installation_id,p_enrollment_generation);
 if jsonb_typeof(p_source_periods) is distinct from 'array' then raise exception 'invalid_sources'; end if;
 if exists(select 1 from jsonb_array_elements(p_source_periods) e where jsonb_typeof(e) is distinct from 'object'
  or not(e ?& array['record_id','start_date','end_date']) or (e-array['record_id','start_date','end_date'])<>'{}'::jsonb
  or jsonb_typeof(e->'record_id') is distinct from 'string' or jsonb_typeof(e->'start_date') is distinct from 'string'
  or jsonb_typeof(e->'end_date') not in ('string','null')) then raise exception 'invalid_sources'; end if;
 select coalesce(jsonb_agg(jsonb_build_object('record_id',(e->>'record_id')::uuid,'start_date',(e->>'start_date')::date,'end_date',(e->>'end_date')::date) order by (e->>'record_id')::uuid),'[]'::jsonb),
 max((e->>'start_date')::date),count(distinct (e->>'start_date')::date) into sources,latest,starts from jsonb_array_elements(p_source_periods) e;
 actual:=petal_private.cycle_estimate_sources(i.installation_id,i.user_id,i.enrollment_generation,i.family_id,i.teen_id);
 if sources<>actual then raise exception 'source_snapshot_mismatch'; end if;
 if p_status is null or p_status not in ('ESTIMATED','WINDOW_PASSED','INSUFFICIENT_HISTORY','INVALID_HISTORY','UNRELIABLE')
 or p_algorithm_version is distinct from 'date-history-v1' or p_calculated_on is distinct from today then raise exception 'invalid_estimate'; end if;
 if p_status='ESTIMATED' then
  if starts<2 or p_expected_start is null or p_expected_start<=latest or p_expected_start>latest+90
   or (p_expected_end is not null and (p_expected_end<p_expected_start or p_expected_end>p_expected_start+9))
   or p_valid_through is null or p_valid_through<today or p_valid_through>latest+110 then raise exception 'invalid_estimate'; end if;
 elsif p_expected_start is not null or p_expected_end is not null or p_valid_through is not null then raise exception 'invalid_estimate'; end if;
 insert into petal_private.teen_cycle_estimate_publications as old
 (installation_id,user_id,enrollment_generation,family_id,teen_id,source_digest,status,expected_start,expected_end,calculated_on,valid_through,algorithm_version)
 values(i.installation_id,i.user_id,i.enrollment_generation,i.family_id,i.teen_id,md5(sources::text),p_status,p_expected_start,p_expected_end,p_calculated_on,p_valid_through,p_algorithm_version)
 on conflict(installation_id,user_id,enrollment_generation) do update set
 family_id=excluded.family_id,teen_id=excluded.teen_id,source_digest=excluded.source_digest,status=excluded.status,
 expected_start=excluded.expected_start,expected_end=excluded.expected_end,calculated_on=excluded.calculated_on,
 valid_through=excluded.valid_through,algorithm_version=excluded.algorithm_version,published_at=clock_timestamp()
 where (old.family_id,old.teen_id,old.source_digest,old.status,old.expected_start,old.expected_end,old.calculated_on,old.valid_through,old.algorithm_version)
 is distinct from (excluded.family_id,excluded.teen_id,excluded.source_digest,excluded.status,excluded.expected_start,excluded.expected_end,excluded.calculated_on,excluded.valid_through,excluded.algorithm_version);
 return jsonb_build_object('status','saved');
end $$;
revoke all on function public.publish_teen_cycle_estimate(uuid,uuid,jsonb,text,date,date,date,date,text) from public,anon;
grant execute on function public.publish_teen_cycle_estimate(uuid,uuid,jsonb,text,date,date,date,date,text) to authenticated;

create or replace function petal_private.invalidate_cycle_estimate() returns trigger language plpgsql security definer set search_path='' as $$
begin
 if TG_OP='UPDATE' and to_jsonb(old)=to_jsonb(new) then return new; end if;
 if TG_OP<>'INSERT' then delete from petal_private.teen_cycle_estimate_publications where installation_id=old.installation_id and user_id=old.user_id; end if;
 if TG_OP<>'DELETE' then delete from petal_private.teen_cycle_estimate_publications where installation_id=new.installation_id and user_id=new.user_id; return new; end if;
 return old;
end $$;
revoke all on function petal_private.invalidate_cycle_estimate() from public,anon,authenticated;
drop trigger if exists invalidate_cycle_estimate on public.period_date_ranges;
create trigger invalidate_cycle_estimate after insert or update or delete on public.period_date_ranges for each row execute function petal_private.invalidate_cycle_estimate();
drop trigger if exists invalidate_cycle_estimate on public.health_installations;
create trigger invalidate_cycle_estimate after delete or update of installation_id,user_id,enrollment_generation,family_id,teen_id on public.health_installations for each row execute function petal_private.invalidate_cycle_estimate();

create or replace function public.get_parent_cycle_estimate(p_family_id uuid,p_teen_id uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare today date:=(current_timestamp at time zone 'America/Costa_Rica')::date; result_status text; estimate jsonb; n integer; visible integer;
begin
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 with installations as (
 select i.* from public.health_installations i where i.family_id=p_family_id and i.teen_id=p_teen_id
 and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)
 and not exists(select 1 from petal_private.health_wipe_commands w where w.installation_id=i.installation_id and w.target_user_id=i.user_id
 and w.enrollment_generation=i.enrollment_generation and w.family_id=i.family_id and w.teen_id=i.teen_id and w.acknowledged_at is null
 and (w.claimed_at is not null or (w.expires_at>current_timestamp and exists(select 1 from public.memberships m where m.family_id=w.family_id and m.user_id=w.issuer_user_id and m.role='parent' and m.active))))
 ), eligible as (
 select p.*,jsonb_build_object('status',p.status,'expected_start',p.expected_start,'expected_end',p.expected_end,'calculated_on',p.calculated_on,'valid_through',p.valid_through,'algorithm_version',p.algorithm_version) payload
 from petal_private.teen_cycle_estimate_publications p join installations i using(installation_id,user_id,enrollment_generation,family_id,teen_id)
 where p.source_digest=md5(petal_private.cycle_estimate_sources(i.installation_id,i.user_id,i.enrollment_generation,i.family_id,i.teen_id)::text)
 ), current_candidates as (
 select * from eligible where status<>'ESTIMATED' or valid_through>=today
 ), candidates as (
 select * from current_candidates union all select * from eligible where not exists(select 1 from current_candidates)
 ) select (select count(*) from installations),count(distinct (payload-array['calculated_on','valid_through'])),
 (array_agg(payload order by calculated_on desc,published_at desc))[1] into visible,n,estimate from candidates;
 result_status:=case when visible=0 then 'unavailable' when n=0 then 'waiting_for_teen' when n>1 then 'conflict'
 when estimate->>'status'='ESTIMATED' and (estimate->>'valid_through')::date<today then 'expired' else 'available' end;
 return jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'as_of_date',today,'status',result_status,'estimate',case when result_status='available' then estimate else null end);
end $$;
revoke all on function public.get_parent_cycle_estimate(uuid,uuid) from public,anon;
grant execute on function public.get_parent_cycle_estimate(uuid,uuid) to authenticated;
notify pgrst,'reload schema';
select to_regprocedure('public.publish_teen_cycle_estimate(uuid,uuid,jsonb,text,date,date,date,date,text)') is not null as teen_estimate_publish_ready,
 to_regprocedure('public.get_parent_cycle_estimate(uuid,uuid)') is not null as parent_estimate_read_ready,
 not has_table_privilege('authenticated','petal_private.teen_cycle_estimate_publications','SELECT') and not has_table_privilege('anon','petal_private.teen_cycle_estimate_publications','SELECT') as publication_private,
 not has_function_privilege('anon','public.publish_teen_cycle_estimate(uuid,uuid,jsonb,text,date,date,date,date,text)','EXECUTE') and not has_function_privilege('anon','public.get_parent_cycle_estimate(uuid,uuid)','EXECUTE') as anonymous_rpc_blocked;
commit;
