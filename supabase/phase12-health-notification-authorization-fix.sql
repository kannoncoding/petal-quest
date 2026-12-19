-- DEVELOPMENT ONLY / forward repair. Apply once before replacing parent-checkin-push.
-- No journal content, policy change, RLS change or existing receipt deletion.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $guard$
begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regprocedure('public.claim_high_pain_push(integer)') is null
  or to_regprocedure('public.complete_high_pain_push(uuid,uuid,boolean)') is null
  or to_regclass('petal_private.family_devices') is null
  or to_regclass('petal_private.health_alert_recipients') is null
  or to_regclass('cron.job') is null
  or to_regprocedure('petal_private.wake_family_events_worker()') is null then raise exception 'Expected Dev notification schema missing';end if;
 if strpos(pg_get_functiondef('petal_private.wake_family_events_worker()'::regprocedure),'https://hijtwgugzzpjjkuutyfy.supabase.co/functions/v1/swift-worker')=0
  or (select count(*) from cron.job where jobname='petal-family-events-development' and strpos(command,'https://hijtwgugzzpjjkuutyfy.supabase.co/functions/v1/swift-worker')>0)<>1 then raise exception 'Fixed Dev route guard failed';end if;
 if to_regprocedure('public.authorize_high_pain_push(uuid,uuid,uuid,uuid)') is not null
  or to_regprocedure('public.authorize_parent_checkin_display(uuid,uuid,uuid,uuid,uuid)') is not null then raise exception 'Health authorization repair already installed';end if;
end
$guard$;

-- Authoritative business identity comes from the delivery row, never the envelope.
create function petal_private.parent_checkin_destination_current(p_delivery_id uuid,p_installation_id uuid,p_binding_id uuid)
returns boolean language sql stable security definer set search_path='' as $$
 select exists(
  select 1 from petal_private.health_alert_recipients q
  join public.health_installations i on i.installation_id=q.installation_id and i.user_id=q.target_user_id
   and i.enrollment_generation=q.enrollment_generation and i.family_id=q.family_id
  join public.memberships p on p.user_id=q.recipient_user_id and p.family_id=q.family_id and p.role='parent' and p.active
  join public.memberships t on t.user_id=i.user_id and t.family_id=i.family_id and t.actor_id=i.teen_id and t.role='teen' and t.active
  join petal_private.family_devices d on d.installation_id=p_installation_id and d.binding_id=p_binding_id
   and d.user_id=q.recipient_user_id and d.family_id=q.family_id and d.app='parent' and d.active
  where q.id=p_delivery_id and q.local_date=(clock_timestamp() at time zone 'America/Costa_Rica')::date
   and q.created_at>=d.enrolled_at and length(d.token) between 1 and 4096
   and exists(select 1 from petal_private.health_checkin_policy where singleton and include_backdated=false and push_text='High pain levels today - please check in')
   and not exists(select 1 from petal_private.health_wipe_commands w where w.installation_id=i.installation_id
    and w.target_user_id=i.user_id and w.enrollment_generation=i.enrollment_generation and w.claimed_at is not null)
 );
$$;
revoke execute on function petal_private.parent_checkin_destination_current(uuid,uuid,uuid) from public,anon,authenticated;

-- First call returns binding handles only. Each selected destination is rechecked
-- in a second call immediately before its FCM send. Tokens stay server-side.
create function public.authorize_high_pain_push(p_delivery_id uuid,p_lease_id uuid,p_installation_id uuid default null,p_binding_id uuid default null)
returns jsonb language plpgsql security definer set search_path='' as $$
declare q petal_private.health_alert_recipients%rowtype;answer jsonb;
begin
 select * into q from petal_private.health_alert_recipients where id=p_delivery_id;
 if not found or q.lease_id is distinct from p_lease_id or q.lease_until<=clock_timestamp()
  or q.lease_until is null or q.delivered_at is not null then return jsonb_build_object('authorized',false);end if;
 if p_installation_id is null and p_binding_id is null then
  select coalesce(jsonb_agg(jsonb_build_object('installation_id',d.installation_id,'binding_id',d.binding_id)),'[]'::jsonb) into answer
  from petal_private.family_devices d where petal_private.parent_checkin_destination_current(q.id,d.installation_id,d.binding_id);
  return jsonb_build_object('authorized',jsonb_array_length(answer)>0,'destinations',answer);
 end if;
 if p_installation_id is null or p_binding_id is null
  or not petal_private.parent_checkin_destination_current(q.id,p_installation_id,p_binding_id) then return jsonb_build_object('authorized',false);end if;
 select jsonb_build_object('authorized',true,'token',d.token,'installation_id',d.installation_id,'binding_id',d.binding_id,
  'recipient_user_id',q.recipient_user_id,'family_id',q.family_id,'teen_id',i.teen_id,'local_date',q.local_date,
  'push_text','High pain levels today - please check in') into answer
 from petal_private.family_devices d join public.health_installations i on i.installation_id=q.installation_id
  and i.user_id=q.target_user_id and i.enrollment_generation=q.enrollment_generation and i.family_id=q.family_id
 where d.installation_id=p_installation_id and d.binding_id=p_binding_id;
 return coalesce(answer,jsonb_build_object('authorized',false));
end $$;
revoke execute on function public.authorize_high_pain_push(uuid,uuid,uuid,uuid) from public,anon,authenticated;
grant execute on function public.authorize_high_pain_push(uuid,uuid,uuid,uuid) to service_role;

-- Receiver permission is own-recipient only, returns no token/date/content, and
-- stays valid after complete_high_pain_push clears a successfully delivered lease.
create function public.authorize_parent_checkin_display(p_delivery_id uuid,p_family_id uuid,p_teen_id uuid,p_installation_id uuid,p_binding_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity();allowed boolean;
begin
 select exists(select 1 from petal_private.health_alert_recipients q join public.health_installations i
  on i.installation_id=q.installation_id and i.user_id=q.target_user_id and i.enrollment_generation=q.enrollment_generation and i.family_id=q.family_id
  where q.id=p_delivery_id and q.recipient_user_id=u and q.family_id=p_family_id and i.teen_id=p_teen_id
   and petal_private.parent_checkin_destination_current(q.id,p_installation_id,p_binding_id)) into allowed;
 return jsonb_build_object('authorized',allowed);
end $$;
revoke execute on function public.authorize_parent_checkin_display(uuid,uuid,uuid,uuid,uuid) from public,anon;
grant execute on function public.authorize_parent_checkin_display(uuid,uuid,uuid,uuid,uuid) to authenticated;
notify pgrst,'reload schema';
commit;
select
 has_function_privilege('service_role','public.authorize_high_pain_push(uuid,uuid,uuid,uuid)','EXECUTE') as worker_authorization_ready,
 not has_function_privilege('authenticated','public.authorize_high_pain_push(uuid,uuid,uuid,uuid)','EXECUTE') as client_worker_access_blocked,
 not has_function_privilege('anon','public.authorize_parent_checkin_display(uuid,uuid,uuid,uuid,uuid)','EXECUTE') as anonymous_display_access_blocked,
 not has_function_privilege('authenticated','petal_private.parent_checkin_destination_current(uuid,uuid,uuid)','EXECUTE') as internal_helper_blocked;
