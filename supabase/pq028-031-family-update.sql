begin;
set local lock_timeout='5s';
alter table petal_private.manual_redemptions add column reward_key text, add column title text not null default 'Manual reward', add column confirmed_frozen boolean not null default false;
create function public.redeem_parent_reward(p_confirm_frozen boolean,p_reward_key text,p_family_id uuid,p_teen_id uuid,p_amount integer,p_expected_balance bigint,p_note text,p_request_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare old_row petal_private.manual_redemptions%rowtype; balance bigint; item jsonb; frozen boolean;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 if p_request_id is null or p_amount is null or p_amount<=0 or p_expected_balance is null then raise exception 'invalid_redemption';end if;
 select * into old_row from petal_private.manual_redemptions where request_id=p_request_id;
 if found then
  if (old_row.family_id,old_row.teen_id,old_row.actor,old_row.amount,old_row.balance_before,old_row.decision_note,old_row.reward_key,old_row.confirmed_frozen)
    is distinct from (p_family_id,p_teen_id,auth.uid(),p_amount,p_expected_balance,trim(coalesce(p_note,'')),p_reward_key,p_confirm_frozen) then raise exception 'request_conflict';end if;
 else
  frozen:=(petal_private.coin_freeze(p_family_id,p_teen_id)->>'frozen')::boolean;
  if frozen is null or frozen is distinct from p_confirm_frozen then raise exception 'refresh_freeze_status';end if;
  if p_reward_key is not null then
   select value into item from jsonb_array_elements(petal_private.effective_rewards(p_family_id)) where value->>'id'=p_reward_key;
   if item is null or item->>'sourceStatus' is distinct from 'Available' or not coalesce((item->>'enabled')::boolean,true)
    or (item->>'coinCost')::int is distinct from p_amount then raise exception 'invalid_reward_price';end if;
  end if;
  select coalesce(sum(coin_delta),0) into balance from public.wallet_events where family_id=p_family_id and teen_id=p_teen_id;
  if balance<>p_expected_balance then raise exception 'stale_balance';end if;
  if balance<p_amount then raise exception 'insufficient_coins';end if;
  insert into petal_private.manual_redemptions(request_id,family_id,teen_id,actor,amount,balance_before,decision_note,reward_key,title,confirmed_frozen)
   values(p_request_id,p_family_id,p_teen_id,auth.uid(),p_amount,balance,trim(coalesce(p_note,'')),p_reward_key,coalesce(item->>'title','Manual reward'),frozen);
  insert into public.wallet_events(family_id,teen_id,source_key,earned_xp_delta,coin_delta)
   values(p_family_id,p_teen_id,'manual-reward:'||p_request_id,0,-p_amount);
 end if;
 return jsonb_build_object('request_id',p_request_id,'status','redeemed','balance_after',p_expected_balance-p_amount);
end $$;

create or replace function public.get_parent_rewards(p_family_id uuid,p_teen_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare r jsonb:=public.parent_rewards_before_pq022(p_family_id,p_teen_id);
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 return r||jsonb_build_object('manual_rewards',coalesce((select jsonb_agg(jsonb_build_object(
 'date',(created_at at time zone 'America/Costa_Rica')::date,'title',title,'frozen',confirmed_frozen,'amount',amount,'note',decision_note) order by created_at desc)
 from petal_private.manual_redemptions where family_id=p_family_id and teen_id=p_teen_id),'[]'::jsonb));
end $$;

create table petal_private.frozen_approvals(request_id uuid primary key, reward_id uuid not null unique references public.reward_requests(id),actor uuid not null,decision_tx xid8 not null default pg_current_xact_id(),approved_at timestamptz not null default clock_timestamp());
alter table petal_private.frozen_approvals enable row level security;
revoke all on petal_private.frozen_approvals from public,anon,authenticated,service_role;

-- Only the dedicated parent confirmation can stage this approval
do $patch$
declare src text:=pg_get_functiondef('petal_private.approve_reward_request(uuid,uuid)'::regprocedure);
 needle text:='if (petal_private.coin_freeze(r.family_id,r.teen_id)->>''frozen'')::boolean then';
begin
 if strpos(src,needle)=0 then raise exception 'Expected freeze guard';end if;
 execute replace(src,needle,'if (petal_private.coin_freeze(r.family_id,r.teen_id)->>''frozen'')::boolean and not exists(select 1 from petal_private.frozen_approvals a where a.reward_id=r.id and a.actor=auth.uid() and a.decision_tx=pg_current_xact_id()) then');
end $patch$;
create function public.approve_frozen_reward(p_reward_request_id uuid,p_outcome text,p_note text,p_request_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r public.reward_requests%rowtype;
begin
 select * into strict r from public.reward_requests where id=p_reward_request_id;
 perform petal_private.require_reward_parent(r.family_id,r.teen_id);
 perform 1 from public.families where id=r.family_id for update;
 perform petal_private.require_reward_parent(r.family_id,r.teen_id);
 if p_outcome is distinct from 'approved' then raise exception 'invalid_approval';end if;
 if not exists(select 1 from petal_private.frozen_approvals where request_id=p_request_id and reward_id=r.id and actor=auth.uid()) then
  if (petal_private.coin_freeze(r.family_id,r.teen_id)->>'frozen')::boolean is not true then raise exception 'refresh_freeze_status';end if;
  if not exists(select 1 from public.reward_requests where id=r.id and status='requested') then raise exception 'stale_request';end if;
  insert into petal_private.frozen_approvals(request_id,reward_id,actor) values(p_request_id,r.id,auth.uid());
 end if;
 return petal_private.review_reward_request(r.id,p_outcome,p_note,p_request_id);
end $$;

alter table public.period_date_ranges add column edit_version uuid not null default gen_random_uuid(),
 add column prior_start date, add column prior_end date;

create function petal_private.guard_cycle_change() returns trigger language plpgsql security definer set search_path='' as $$
begin
 if (old.start_date,old.end_date) is distinct from (new.start_date,new.end_date) then
  if old.prior_start is not null and auth.uid()=old.user_id then raise exception 'refresh_cycle';end if;
  new.edit_version:=gen_random_uuid();
 end if;
 return new;
end $$;
create trigger guard_cycle_change before update on public.period_date_ranges for each row execute function petal_private.guard_cycle_change();
revoke all on function petal_private.guard_cycle_change() from public,anon,authenticated;

do $patch$
declare src text:=pg_get_functiondef('petal_private.delete_period_range(uuid,uuid,uuid)'::regprocedure);
begin
 if strpos(src,'delete from public.period_date_ranges')=0 then raise exception 'Expected period removal';end if;
 execute replace(src,'delete from public.period_date_ranges',
 'if exists(select 1 from public.period_date_ranges where installation_id=i.installation_id and user_id=i.user_id and record_id=p_record_id and prior_start is not null) then raise exception ''refresh_cycle'';end if;
 delete from public.period_date_ranges');
end $patch$;

create function petal_private.cycle_device_ready(i public.health_installations) returns boolean
language sql stable security definer set search_path='' as $$
 select not exists(select 1 from petal_private.health_wipe_commands w where w.installation_id=i.installation_id
 and w.target_user_id=i.user_id and w.enrollment_generation=i.enrollment_generation
 and w.acknowledged_at is null and (w.claimed_at is not null or w.expires_at>current_timestamp))
$$;
revoke all on function petal_private.cycle_device_ready(public.health_installations) from public,anon,authenticated;

create function public.parent_cycle_records(p_family_id uuid,p_teen_id uuid)
returns jsonb language plpgsql stable security definer set search_path='' as $$
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 return jsonb_build_object('records',coalesce((select jsonb_agg(jsonb_build_object(
 'record_id',r.record_id,'version',r.edit_version,'start_date',r.start_date,'end_date',r.end_date,
 'pending',r.prior_start is not null) order by r.start_date desc)
 from public.period_date_ranges r join public.health_installations i using(installation_id,user_id,enrollment_generation,family_id,teen_id)
 where r.family_id=p_family_id and r.teen_id=p_teen_id and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)
 and petal_private.cycle_device_ready(i)),'[]'::jsonb));
end $$;

create function public.edit_shared_cycle(p_family_id uuid,p_teen_id uuid,p_record_id uuid,p_version uuid,p_start date,p_end date)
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
 phone:=petal_private.phone_access(p_family_id,p_teen_id);
 if (p_end is null or r.end_date is null) and ((phone->>'locked')::boolean or exists(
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

create function public.teen_cycle_changes(p_installation_id uuid,p_enrollment_generation uuid,p_ack uuid default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare i public.health_installations%rowtype;
begin
 i:=petal_private.require_health_installation(p_installation_id,p_enrollment_generation);
 if not petal_private.cycle_device_ready(i) then raise exception 'wipe_pending';end if;
 if p_ack is not null then
 update public.period_date_ranges set prior_start=null,prior_end=null where installation_id=i.installation_id and user_id=i.user_id
 and enrollment_generation=i.enrollment_generation and edit_version=p_ack;
 if not found then raise exception 'refresh_cycle';end if;
 end if;
 return jsonb_build_object('records',coalesce((select jsonb_agg(jsonb_build_object(
 'record_id',record_id,'version',edit_version,'start_date',start_date,'end_date',end_date,'prior_start',prior_start,'prior_end',prior_end,'phone_version',phone_version))
 from public.period_date_ranges where installation_id=i.installation_id and user_id=i.user_id and enrollment_generation=i.enrollment_generation and prior_start is not null),'[]'::jsonb));
end $$;

create function public.family_notice_detail(p_event_id uuid) returns jsonb language sql stable security definer set search_path='' as $$
 select coalesce((select jsonb_build_object('topic',e.topic,
 'name',coalesce(to_jsonb(a)->>'display_name',to_jsonb(a)->>'name'),
 'outcome',case when e.topic='submission.reviewed' then e.payload->>'outcome'
 when e.topic='parent.action_recorded' then (select pa.outcome from public.parent_actions pa where pa.id=e.source_id and pa.family_id=e.family_id) end,
 'kind',x.kind)
 from public.family_notices n join petal_private.outbox e on e.id=n.source_event_id and e.family_id=n.family_id
 join public.memberships m on m.family_id=n.family_id and m.user_id=n.recipient_user_id and m.role=n.recipient_role and m.active
 left join public.family_actors a on a.id=n.teen_id and a.family_id=n.family_id and a.role='teen'
 left join public.extra_outcome_requests x on e.topic='extra_outcome.requested' and x.id=e.source_id and x.family_id=e.family_id
 where n.event_id=p_event_id and n.recipient_user_id=auth.uid() and n.expires_at>clock_timestamp()
 and ((n.recipient_role='teen' and (n.teen_id is null or m.actor_id=n.teen_id)) or
 (n.recipient_role='parent' and not n.parent_alert_suppressed and not coalesce((auth.jwt()->>'is_anonymous')::boolean,false)))),'{}'::jsonb)
$$;

do $permissions$
declare f regprocedure;
begin
 foreach f in array array[
 'public.redeem_parent_reward(boolean,text,uuid,uuid,integer,bigint,text,uuid)'::regprocedure,
 'public.approve_frozen_reward(uuid,text,text,uuid)'::regprocedure,
 'public.parent_cycle_records(uuid,uuid)'::regprocedure,
 'public.edit_shared_cycle(uuid,uuid,uuid,uuid,date,date)'::regprocedure,
 'public.teen_cycle_changes(uuid,uuid,uuid)'::regprocedure,
 'public.family_notice_detail(uuid)'::regprocedure] loop
 execute format('revoke all on function %s from public,anon,service_role',f);
 execute format('grant execute on function %s to authenticated',f);
 end loop;
end $permissions$;
notify pgrst,'reload schema';
select count(*)=6 as functions_ready,bool_and(has_function_privilege('authenticated',oid,'execute')) as authenticated_ready,
 bool_and(not has_function_privilege('anon',oid,'execute')) as anonymous_blocked
 from pg_proc where pronamespace='public'::regnamespace and proname in ('redeem_parent_reward','approve_frozen_reward','parent_cycle_records','edit_shared_cycle','teen_cycle_changes','family_notice_detail');
commit;
