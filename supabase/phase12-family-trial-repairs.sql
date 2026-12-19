-- Forward-only family trial repair. Existing occurrences, days and wallet facts are unchanged.
-- Apply after installed Parent Rewards and Teen Rewards forward upgrades.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$ begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regclass('public.vacation_policy_versions') is null or to_regprocedure('petal_private.begin_request(uuid,text,jsonb)') is null
 or to_regprocedure('public.get_teen_rewards()') is null
 or to_regprocedure('public.get_parent_rewards(uuid,uuid)') is null
 or to_regprocedure('petal_private.parent_reward_catalogue()') is null then raise exception 'Expected vacation schema is missing';end if;
 if to_regclass('public.vacation_policy_cancellations') is not null then raise exception 'Family trial repair already installed';end if;
end $$;
create table public.vacation_policy_cancellations (
 id uuid primary key default gen_random_uuid(),family_id uuid not null references public.families(id),
 change_id uuid not null unique references public.vacation_policy_versions(id),
 cancelled_by uuid not null references auth.users(id),cancelled_at timestamptz not null default clock_timestamp()
);
alter table public.vacation_policy_cancellations enable row level security;
revoke all on public.vacation_policy_cancellations from public,anon,authenticated;
grant select on public.vacation_policy_cancellations to authenticated;
create policy family_read on public.vacation_policy_cancellations for select to authenticated using(petal_private.is_member(family_id));
-- A head records insertion order even when timestamps tie; family mutations hold the family lock.
create table petal_private.vacation_policy_heads(family_id uuid primary key references public.families(id),version_id uuid not null);
revoke all on petal_private.vacation_policy_heads from public,anon,authenticated;
insert into petal_private.vacation_policy_heads select distinct on(family_id) family_id,id from public.vacation_policy_versions order by family_id,created_at desc,id desc;
create function petal_private.advance_vacation_head() returns trigger language plpgsql security definer set search_path='' as $$
begin
 insert into petal_private.vacation_policy_heads values(new.family_id,new.id) on conflict(family_id) do update set version_id=excluded.version_id;
 return new;
end $$;
create trigger vacation_version_head after insert on public.vacation_policy_versions for each row execute function petal_private.advance_vacation_head();
create trigger vacation_cancellation_head after insert on public.vacation_policy_cancellations for each row execute function petal_private.advance_vacation_head();
create function petal_private.reject_vacation_cancel_mutation() returns trigger language plpgsql set search_path='' as $$begin raise exception 'vacation_cancellation_immutable';end $$;
create trigger vacation_cancellation_immutable before update or delete on public.vacation_policy_cancellations for each row execute function petal_private.reject_vacation_cancel_mutation();
revoke execute on function petal_private.advance_vacation_head(),petal_private.reject_vacation_cancel_mutation() from public,anon,authenticated;
create function petal_private.latest_vacation_version(p_family_id uuid) returns uuid language sql stable security definer set search_path='' as $$
 select version_id from petal_private.vacation_policy_heads where family_id=p_family_id;
$$;
create or replace function petal_private.is_vacation(p_family_id uuid,p_date date) returns boolean language sql stable security definer set search_path='' as $$
 select coalesce((select enabled from (
  select effective_from,enabled,created_at,1 priority,id::text tie from public.vacation_policy_versions v where family_id=p_family_id and effective_from<=p_date and not exists(select 1 from public.vacation_policy_cancellations c where c.change_id=v.id)
  union all select date '2026-11-28',true,'1970-01-01'::timestamptz,0,'' where p_date>=date '2026-11-28'
 ) v order by effective_from desc,priority desc,created_at desc,tie desc limit 1),false);
$$;
create or replace function public.set_vacation_schedule(p_family_id uuid,p_start_date date,p_end_date date,p_expected_version uuid,p_request_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);answer jsonb;dt date;today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;
begin
 perform 1 from public.families where id=p_family_id for update;
 if not petal_private.is_member(p_family_id,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 answer:=petal_private.begin_request(p_request_id,'set_vacation_schedule',jsonb_build_object('family',p_family_id,'start',p_start_date,'end',p_end_date,'expected',p_expected_version));if answer is not null then return answer;end if;
 if petal_private.latest_vacation_version(p_family_id) is distinct from p_expected_version then raise exception 'stale_vacation_policy';end if;
 if p_start_date is null or p_start_date<=today or p_end_date<p_start_date then raise exception 'future_vacation_dates_required';end if;
 -- Validate each weekday against the actual effective baseline before accepting the schedule.
 for dt in select p_start_date+i from generate_series(0,6) as s(i) loop perform petal_private.vacation_day_catalogue(p_family_id,dt);end loop;
 insert into public.vacation_policy_versions(family_id,effective_from,enabled,created_by) values(p_family_id,p_start_date,true,u);
 if p_end_date is not null then insert into public.vacation_policy_versions(family_id,effective_from,enabled,created_by) values(p_family_id,p_end_date+1,false,u);end if;
 answer:=jsonb_build_object('request_id',p_request_id,'starts',p_start_date,'ends',p_end_date);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;return answer;
end $$;
create or replace function public.end_vacation_mode(p_family_id uuid,p_effective_from date,p_expected_version uuid,p_request_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);answer jsonb;
begin
 perform 1 from public.families where id=p_family_id for update;
 if not petal_private.is_member(p_family_id,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 answer:=petal_private.begin_request(p_request_id,'end_vacation_mode',jsonb_build_object('family',p_family_id,'from',p_effective_from,'expected',p_expected_version));if answer is not null then return answer;end if;
 if petal_private.latest_vacation_version(p_family_id) is distinct from p_expected_version then raise exception 'stale_vacation_policy';end if;
 if p_effective_from is null or p_effective_from<=(clock_timestamp() at time zone 'America/Costa_Rica')::date then raise exception 'future_vacation_dates_required';end if;
 insert into public.vacation_policy_versions(family_id,effective_from,enabled,created_by) values(p_family_id,p_effective_from,false,u);
 answer:=jsonb_build_object('request_id',p_request_id,'school_mode_from',p_effective_from);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;return answer;
end $$;
create or replace function petal_private.vacation_metadata(p_family_id uuid) returns jsonb language sql stable security definer set search_path='' as $$
 select jsonb_build_object('active',petal_private.is_vacation(p_family_id,(clock_timestamp() at time zone 'America/Costa_Rica')::date),'automatic_start','2026-11-28','last_school_day','2026-11-27',
  'latest_version',petal_private.latest_vacation_version(p_family_id),
  'schedule',(select coalesce(jsonb_agg(to_jsonb(v) order by effective_from,created_at),'[]') from public.vacation_policy_versions v where family_id=p_family_id and not exists(select 1 from public.vacation_policy_cancellations c where c.change_id=v.id)));
$$;

create function public.cancel_vacation_change(p_family_id uuid,p_change_id uuid,p_expected_version uuid,p_request_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);answer jsonb;v public.vacation_policy_versions%rowtype;c uuid;
begin
 perform 1 from public.families where id=p_family_id for update;
 if not petal_private.is_member(p_family_id,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 answer:=petal_private.begin_request(p_request_id,'cancel_vacation_change',jsonb_build_object('family',p_family_id,'change',p_change_id,'expected',p_expected_version));
 if answer is not null then return answer;end if;
 if petal_private.latest_vacation_version(p_family_id) is distinct from p_expected_version then raise exception 'stale_vacation_policy';end if;
 select * into v from public.vacation_policy_versions where id=p_change_id and family_id=p_family_id;
 if not found then raise exception 'vacation_change_not_found';end if;
 if v.effective_from<=(clock_timestamp() at time zone 'America/Costa_Rica')::date then raise exception 'future_vacation_change_required';end if;
 if exists(select 1 from public.vacation_policy_cancellations where change_id=v.id) then raise exception 'vacation_change_already_cancelled';end if;
 insert into public.vacation_policy_cancellations(family_id,change_id,cancelled_by) values(p_family_id,v.id,u) returning id into c;
 answer:=jsonb_build_object('request_id',p_request_id,'cancelled_change_id',v.id,'latest_version',c);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;
 return answer;
end $$;
revoke execute on function petal_private.latest_vacation_version(uuid) from public,anon,authenticated;
revoke execute on function public.cancel_vacation_change(uuid,uuid,uuid,uuid) from public,anon;
grant execute on function public.cancel_vacation_change(uuid,uuid,uuid,uuid) to authenticated;

-- Stable catalogue identities identify attitudes even after Parent title edits.
create function petal_private.attitude_day(p_family_id uuid,p_teen_id uuid,p_date date) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare total integer;failed integer;good integer;archived jsonb;available boolean;published boolean;
begin
 select count(*),count(*) filter(where coalesce(c.outcome,s.status,'open')='rejected'),
 count(*) filter(where coalesce(c.outcome,s.status,'open') in ('approved','excused'))
 into total,failed,good
 from public.task_occurrences o join public.task_definitions d on d.id=o.definition_id
 left join public.submissions s on s.occurrence_id=o.id left join public.decisions dc on dc.submission_id=s.id
 left join lateral(select outcome from public.occurrence_corrections where occurrence_id=o.id order by created_at desc,id desc limit 1) c on true
 where o.family_id=p_family_id and o.teen_id=p_teen_id and o.local_date=p_date
 and d.family_id=o.family_id and d.catalogue_key=any(case when extract(dow from p_date)::integer in (0,6) then array['duty-we-001','duty-we-005','duty-we-014'] else array['duty-wd-001','duty-wd-004','duty-wd-014'] end);
 published:=exists(select 1 from public.day_results where family_id=p_family_id and teen_id=p_teen_id and local_date=p_date and first_published_at is not null);
 -- Archive false booleans cannot distinguish unsubmitted work from explicit failure.
 if total=0 and to_regclass('public.tracker_import_days') is not null then
 execute 'select tasks,task_details_available from public.tracker_import_days where family_id=$1 and teen_id=$2 and local_date=$3' into archived,available using p_family_id,p_teen_id,p_date;
 if available then
 select count(*),0,count(*) filter(where (value->>'completed')::boolean=true)
 into total,failed,good from jsonb_array_elements(archived)
 where regexp_replace(lower(value->>'title'),'[^a-z0-9]','','g') in ('1stattitudecheck','2ndattitudecheckmouthpiececheck','2ndattitudecheckmouthpiececheck5pm','finalattitudecheck');
 published:=true;
 end if;
 end if;
 return jsonb_build_object('failed_attitude_count',failed,'attitude_count',total,'clean',total=3 and good=total,'published',published);
end $$;
create function petal_private.coin_freeze(p_family_id uuid,p_teen_id uuid) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;last_fail date;dt date;state jsonb;clean integer:=0;released boolean:=false;archive_dates date[]:='{}';
begin
 if to_regclass('public.tracker_import_days') is not null then execute 'select coalesce(array_agg(local_date),''{}'') from public.tracker_import_days where family_id=$1 and teen_id=$2 and task_details_available' into archive_dates using p_family_id,p_teen_id;end if;
 select max(local_date) into last_fail from (
 select distinct local_date from public.task_occurrences where family_id=p_family_id and teen_id=p_teen_id
 union select unnest(archive_dates)
 ) dates where local_date<=today and (petal_private.attitude_day(p_family_id,p_teen_id,local_date)->>'failed_attitude_count')::integer>0;
 if last_fail is not null then
 for dt in select generate_series(last_fail+1,today,interval '1 day')::date loop
 state:=petal_private.attitude_day(p_family_id,p_teen_id,dt);
 if dt=today and not (state->>'published')::boolean then continue;end if;
 if (state->>'published')::boolean and (state->>'clean')::boolean then clean:=clean+1;else clean:=0;end if;
 if clean>=7 then released:=true;clean:=7;exit;end if;
 end loop;
 end if;
 return jsonb_build_object('frozen',last_fail is not null and not released,'days_remaining',case when last_fail is null or released then 0 else 7-clean end,'clean_days',clean,'last_failed_date',last_fail,'as_of_local_date',today);
end $$;
create function petal_private.with_family_trial_state(p_answer jsonb) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare f uuid:=(p_answer->>'family_id')::uuid;t uuid:=(p_answer->>'teen_id')::uuid;k text;rows jsonb;
begin
 if f is null or t is null then return p_answer;end if;
 p_answer:=p_answer||jsonb_build_object('coin_freeze',petal_private.coin_freeze(f,t),'skincare_title','SkinCare');
 foreach k in array array['day_summaries','tracker_history'] loop
 if jsonb_typeof(p_answer->k)='array' then
 select coalesce(jsonb_agg(value||jsonb_build_object('failed_attitude_count',case when k='tracker_history' and not coalesce((value->>'task_details_available')::boolean,false) then null else (petal_private.attitude_day(f,t,(value->>'local_date')::date)->>'failed_attitude_count')::integer end)||case when jsonb_typeof(value->'preview')='object' then jsonb_build_object('preview',(value->'preview')||jsonb_build_object('failed_attitude_count',(petal_private.attitude_day(f,t,(value->>'local_date')::date)->>'failed_attitude_count')::integer)) else '{}'::jsonb end order by ordinality),'[]') into rows from jsonb_array_elements(p_answer->k) with ordinality;
 p_answer:=jsonb_set(p_answer,array[k],rows);
 end if;
 end loop;
 return p_answer;
end $$;
-- Extend narrow reads after their existing authorization, without a broad dashboard dependency.
alter function public.get_teen_rewards() rename to get_teen_rewards_before_family_trial;
create function public.get_teen_rewards() returns jsonb language plpgsql stable security definer set search_path='' as $$
begin return petal_private.with_family_trial_state(public.get_teen_rewards_before_family_trial());end $$;
alter function public.get_parent_rewards(uuid,uuid) rename to get_parent_rewards_before_family_trial;
create function public.get_parent_rewards(p_family_id uuid,p_teen_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
begin return petal_private.with_family_trial_state(public.get_parent_rewards_before_family_trial(p_family_id,p_teen_id));end $$;
alter function petal_private.get_parent_dashboard(uuid,uuid,date,date) rename to get_parent_dashboard_before_family_trial;
create function petal_private.get_parent_dashboard(p_family_id uuid,p_teen_id uuid,p_from date,p_to date) returns jsonb language plpgsql security definer set search_path='' as $$
begin return petal_private.with_family_trial_state(petal_private.get_parent_dashboard_before_family_trial(p_family_id,p_teen_id,p_from,p_to));end $$;
alter function petal_private.get_teen_dashboard(date,date) rename to get_teen_dashboard_before_family_trial;
create function petal_private.get_teen_dashboard(p_from date,p_to date) returns jsonb language plpgsql security definer set search_path='' as $$
begin return petal_private.with_family_trial_state(petal_private.get_teen_dashboard_before_family_trial(p_from,p_to));end $$;
-- Patch precisely the authorized inner branch: replay and approved fulfillment stay intact.
do $guard$ declare source text;begin
 source:=pg_get_functiondef('petal_private.approve_reward_request(uuid,uuid)'::regprocedure);
 if strpos(source,'if r.status=''requested'' then')=0 then raise exception 'Unexpected reward approval function';end if;
 source:=replace(source,'if r.status=''requested'' then','if r.status=''requested'' then
 if (petal_private.coin_freeze(r.family_id,r.teen_id)->>''frozen'')::boolean then raise exception ''attitude_coin_freeze'';end if;');
 execute source;
 source:=pg_get_functiondef('petal_private.request_reward(text,uuid)'::regprocedure);
 if strpos(source,'if answer is not null then return answer;end if;')=0 then raise exception 'Unexpected reward request function';end if;
 source:=replace(source,'if answer is not null then return answer;end if;','if answer is not null then return answer;end if;
 if (petal_private.coin_freeze(m.family_id,m.actor_id)->>''frozen'')::boolean then raise exception ''attitude_coin_freeze'';end if;');
 execute source;
end $guard$;
-- Keep existing history immutable; record the current-state identity merge once.
create or replace function petal_private.parent_reward_catalogue() returns table(key text,title text,sort_order integer)
language sql immutable set search_path='' as $$values
 ('whatsapp','Whatsapp +15m',1),('camera_gallery','Camera + Gallery',2),('walkman','Walkman',3),('anbernic','Anbernic',4),
 ('pokemon_go','Pokemon Go',5),('chess_com','Chess.com',6),('pokemon_tcg','Pokemon TCG',7),('stumble_guys','Stumble Guys',8),
 ('meowdoku','Meowdoku',9),('youtube_music','Youtube Music',10),('youtube','Youtube',11),('tv_30mins','TV 30mins',12),
 ('google_chrome','Google Chrome',13),('google_photos','Google Photos',14)$$;
create table petal_private.parent_reward_catalogue_merges(
 family_id uuid not null,teen_id uuid not null,sql_owner text not null,merged_at timestamptz not null default clock_timestamp(),
 before_state jsonb not null,after_state jsonb not null,primary key(family_id,teen_id)
);
alter table petal_private.parent_reward_catalogue_merges enable row level security;
revoke all on petal_private.parent_reward_catalogue_merges from public,anon,authenticated;
create trigger immutable_catalogue_merge before update or delete on petal_private.parent_reward_catalogue_merges for each row execute function petal_private.reject_vacation_cancel_mutation();
do $merge$ declare s public.parent_reward_states%rowtype;after_row public.parent_reward_states%rowtype;begin
 for s in select * from public.parent_reward_states where 'make_up_stylist'=any(active_keys) loop
 perform 1 from public.families where id=s.family_id for update;
 update public.parent_reward_states set active_keys=array_remove(active_keys,'make_up_stylist'),skincare_active=true,version=version+1 where family_id=s.family_id and teen_id=s.teen_id returning * into after_row;
 insert into petal_private.parent_reward_catalogue_merges(family_id,teen_id,sql_owner,before_state,after_state)
 values(s.family_id,s.teen_id,current_user,to_jsonb(s),to_jsonb(after_row));
 end loop;
end $merge$;
-- Retain complete installed implementations; replace only the catalogue capacity constant.
do $capacity$ declare sig text;source text;begin
 foreach sig in array array['public.get_parent_rewards_before_family_trial(uuid,uuid)','public.apply_parent_daily_rewards(uuid,uuid,date,integer,integer,text,text[],uuid,text)'] loop
 source:=pg_get_functiondef(sig::regprocedure);
 if strpos(source,'<13')=0 then raise exception 'Expected reward capacity guard missing: %',sig;end if;
 source:=replace(source,'<13','<(select count(*) from petal_private.parent_reward_catalogue())');
 execute source;
 end loop;
end $capacity$;
revoke execute on function public.get_teen_rewards_before_family_trial(),public.get_parent_rewards_before_family_trial(uuid,uuid),petal_private.get_parent_dashboard_before_family_trial(uuid,uuid,date,date),petal_private.get_teen_dashboard_before_family_trial(date,date),petal_private.attitude_day(uuid,uuid,date),petal_private.coin_freeze(uuid,uuid),petal_private.with_family_trial_state(jsonb) from public,anon,authenticated;
revoke execute on function public.get_teen_rewards(),public.get_parent_rewards(uuid,uuid),petal_private.get_parent_dashboard(uuid,uuid,date,date),petal_private.get_teen_dashboard(date,date) from public,anon;
grant execute on function public.get_teen_rewards(),public.get_parent_rewards(uuid,uuid),petal_private.get_parent_dashboard(uuid,uuid,date,date),petal_private.get_teen_dashboard(date,date) to authenticated;
notify pgrst,'reload schema';
select to_regclass('public.vacation_policy_cancellations') is not null as vacation_cancellation_ready,
 (select count(*)=14 from petal_private.parent_reward_catalogue()) as privilege_catalogue_ready,
 to_regprocedure('petal_private.coin_freeze(uuid,uuid)') is not null as coin_freeze_ready,
 not has_function_privilege('anon','public.cancel_vacation_change(uuid,uuid,uuid,uuid)','EXECUTE') as anonymous_rpc_blocked;
commit;
