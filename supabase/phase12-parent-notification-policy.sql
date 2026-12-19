-- DEVELOPMENT ONLY
-- Apply after Phase 10 notice coalescing and the Phase 12 reminder upgrades
begin;
set local lock_timeout = '5s';
set local statement_timeout = '30s';

create or replace function petal_private.parent_family_alert_allowed(p_source_event_id uuid, p_family_id uuid)
returns boolean language sql stable security definer set search_path = '' as $$
 select coalesce((
  select case e.topic
   when 'submission.pending' then true
   when 'submission.resubmitted' then true
   when 'reward.requested' then true
   when 'extra_outcome.requested' then exists (
    select 1 from public.extra_outcome_requests r
    where r.id = e.source_id and r.family_id = e.family_id and r.kind in ('achievement', 'privilege')
   )
   when 'school.item_saved' then exists (
    select 1 from public.school_item_history h
    join public.memberships m on m.family_id = h.family_id and m.user_id = h.actor_id
      and m.actor_id = h.teen_id and m.role = 'teen'
    where h.id = e.source_id and h.family_id = e.family_id and h.action = 'create'
   )
   when 'personal_reminder.created' then true -- The personal reminder materializer verifies the source owned by the Teen
   else false
  end
  from petal_private.outbox e
  where e.id = p_source_event_id and e.family_id = p_family_id
 ), false);
$$;
revoke execute on function petal_private.parent_family_alert_allowed(uuid, uuid) from public, anon, authenticated;

-- Keep historical notices and receipts
-- Flag existing notices to prevent delivery or recovery
alter table public.family_notices add column if not exists parent_alert_suppressed boolean not null default false;
update public.family_notices n
set parent_alert_suppressed = true
where n.recipient_role = 'parent' and not n.parent_alert_suppressed
 and not petal_private.parent_family_alert_allowed(n.source_event_id, n.family_id);

create or replace function petal_private.guard_parent_family_alert()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
 if new.recipient_role = 'parent' and not petal_private.parent_family_alert_allowed(new.source_event_id, new.family_id) then
  return null;
 end if;
 return new;
end $$;
revoke execute on function petal_private.guard_parent_family_alert() from public, anon, authenticated;
drop trigger if exists phase12_parent_family_alert_guard on public.family_notices;
create trigger phase12_parent_family_alert_guard before insert on public.family_notices
 for each row execute function petal_private.guard_parent_family_alert();

-- Apply the same suppression rule to the invoker list RPC and all notice reads
drop policy if exists parent_family_alert_visibility on public.family_notices;
create policy parent_family_alert_visibility on public.family_notices as restrictive
 for select to authenticated using (recipient_role = 'teen' or not parent_alert_suppressed);

create or replace function public.list_family_notices(p_limit integer default 50,p_before timestamptz default null)
returns jsonb language sql security invoker set search_path='' as $$
 select jsonb_build_object('notices',coalesce(jsonb_agg(to_jsonb(n)-'source_event_id'-'recipient_role'-'parent_alert_suppressed'
  order by n.created_at desc,n.event_id desc),'[]'::jsonb))
 from (select * from public.family_notices where p_before is null or created_at<p_before
  order by created_at desc,event_id desc limit greatest(1,least(coalesce(p_limit,50),100))) n;
$$;

-- The Parent app may have received an envelope before the new policy was applied
create or replace function public.authorize_parent_family_notice_display(p_event_id uuid)
returns jsonb language sql security invoker set search_path = '' as $$
 select jsonb_build_object('authorized', exists (
  select 1 from public.family_notices n where n.event_id = p_event_id and n.recipient_role = 'parent'
 ));
$$;
revoke execute on function public.authorize_parent_family_notice_display(uuid) from public, anon;
grant execute on function public.authorize_parent_family_notice_display(uuid) to authenticated;

update petal_private.family_notice_deliveries q
set state = 'dead', lease_id = null, lease_until = null
from public.family_notices n
where n.event_id = q.event_id and n.recipient_role = 'parent' and n.parent_alert_suppressed
 and q.state in ('pending', 'leased');

-- Existing worker and completion RPCs share this last authorization check
create or replace function petal_private.family_delivery_authorized(p_delivery_id uuid,p_lease_id uuid) returns boolean language sql stable security definer set search_path='' as $$
 select exists(select 1 from petal_private.family_notice_deliveries q join public.family_notices n on n.event_id=q.event_id
 join petal_private.family_devices d on d.installation_id=q.installation_id join public.memberships m on m.user_id=n.recipient_user_id and m.family_id=n.family_id
 where q.id=p_delivery_id and q.lease_id=p_lease_id and q.state='leased' and q.lease_until>clock_timestamp() and n.expires_at>clock_timestamp() and (n.recipient_role='teen' or not n.parent_alert_suppressed)
 and n.created_at>=d.enrolled_at and d.active and d.binding_id=q.binding_id and d.user_id=n.recipient_user_id and d.family_id=n.family_id and d.app=n.recipient_role
 and m.active and m.role=n.recipient_role and (m.role='parent' or m.actor_id=n.teen_id));
$$;
create or replace function public.claim_family_event_push(p_limit integer default 10) returns jsonb language plpgsql security definer set search_path='' as $$
declare e record;answer jsonb;
begin
 -- Reconcile committed facts independently for each source even if immediate fanout failed
 for e in select id from petal_private.outbox where created_at>clock_timestamp()-interval '7 days' order by created_at loop
 begin perform petal_private.materialize_family_notice(e.id);exception when others then null;end;
 end loop;
 insert into petal_private.family_notice_deliveries(event_id,installation_id,binding_id)
 select n.event_id,d.installation_id,d.binding_id from public.family_notices n join petal_private.family_devices d on d.user_id=n.recipient_user_id and d.family_id=n.family_id and d.app=n.recipient_role
 join public.memberships m on m.user_id=n.recipient_user_id and m.family_id=n.family_id
 where n.expires_at>clock_timestamp() and (n.recipient_role='teen' or not n.parent_alert_suppressed) and n.created_at>=d.enrolled_at and d.active and m.active and m.role=n.recipient_role and (m.role='parent' or m.actor_id=n.teen_id)
 on conflict(event_id,installation_id,binding_id) do nothing;
 update petal_private.family_notice_deliveries q set state='dead',lease_id=null,lease_until=null
 where state in ('pending','leased') and ((attempts>=8 and (state='pending' or lease_until<=clock_timestamp())) or exists(select 1 from public.family_notices n where n.event_id=q.event_id and n.expires_at<=clock_timestamp()));
 with candidates as (
 select q.id from petal_private.family_notice_deliveries q join public.family_notices n on n.event_id=q.event_id
 join petal_private.family_devices d on d.installation_id=q.installation_id join public.memberships m on m.user_id=n.recipient_user_id and m.family_id=n.family_id
 where (q.state='pending' or (q.state='leased' and q.lease_until<=clock_timestamp())) and q.next_attempt_at<=clock_timestamp() and q.attempts<8 and n.expires_at>clock_timestamp() and (n.recipient_role='teen' or not n.parent_alert_suppressed)
 and n.created_at>=d.enrolled_at and d.active and d.binding_id=q.binding_id and d.user_id=n.recipient_user_id and d.family_id=n.family_id and d.app=n.recipient_role
 and m.active and m.role=n.recipient_role and (m.role='parent' or m.actor_id=n.teen_id)
 order by case when n.created_at>=clock_timestamp()-interval '10 minutes' then 0 else 1 end,q.next_attempt_at,q.id for update of q skip locked limit greatest(1,least(coalesce(p_limit,10),20))
 ), claimed as (
 update petal_private.family_notice_deliveries q set state='leased',attempts=q.attempts+1,lease_id=gen_random_uuid(),lease_until=clock_timestamp()+interval '90 seconds'
 from candidates c where q.id=c.id returning q.*)
 select coalesce(jsonb_agg(jsonb_build_object('delivery_id',q.id,'lease_id',q.lease_id,'event_id',n.event_id)), '[]'::jsonb) into answer
 from claimed q join public.family_notices n on n.event_id=q.event_id;
 return jsonb_build_object('deliveries',answer);
end $$;


-- Cron continues to reconcile every recent event
-- Install the immediate wake up when configured
do $$
begin
 if to_regprocedure('petal_private.wake_family_events_worker()') is not null then
  drop trigger if exists phase12_personal_reminder_worker_webhook on petal_private.outbox;
  create trigger phase12_personal_reminder_worker_webhook after insert on petal_private.outbox for each row
   when (new.topic = 'personal_reminder.created') execute function petal_private.wake_family_events_worker();
 end if;
end $$;
notify pgrst, 'reload schema';
commit;
