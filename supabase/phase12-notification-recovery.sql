-- DEVELOPMENT ONLY / forward addition. Apply after phase12-health-notification-authorization-fix.sql.
-- Read-only minimal envelope recovery: no journal, scores, tokens, policy/RLS changes or receipt resets.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $guard$
begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regprocedure('petal_private.parent_checkin_destination_current(uuid,uuid,uuid)') is null
  or to_regprocedure('public.authorize_parent_checkin_display(uuid,uuid,uuid,uuid,uuid)') is null then
  raise exception 'Apply health notification authorization repair first';end if;
 if to_regprocedure('public.list_parent_checkin_notices(uuid)') is not null then
  raise exception 'Notification recovery already installed';end if;
end
$guard$;
create function public.list_parent_checkin_notices(p_installation_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity();answer jsonb;
begin
 select coalesce(jsonb_agg(jsonb_build_object(
  'event_id',q.id,'recipient_user_id',q.recipient_user_id,'family_id',q.family_id,'teen_id',i.teen_id,
  'installation_id',d.installation_id,'binding_id',d.binding_id,'local_date',q.local_date,
  'expires_at_epoch',extract(epoch from ((q.local_date+1)::timestamp at time zone 'America/Costa_Rica'))::bigint
 ) order by q.created_at,q.id),'[]'::jsonb) into answer
 from petal_private.health_alert_recipients q
 join public.health_installations i on i.installation_id=q.installation_id and i.user_id=q.target_user_id
  and i.enrollment_generation=q.enrollment_generation and i.family_id=q.family_id
 join petal_private.family_devices d on d.installation_id=p_installation_id
  and d.user_id=u and d.family_id=q.family_id and d.app='parent'
 where q.recipient_user_id=u
  and petal_private.parent_checkin_destination_current(q.id,d.installation_id,d.binding_id);
 -- Include transport-completed rows: a successful FCM send does not prove local display.
 return jsonb_build_object('notices',answer);
end $$;
revoke execute on function public.list_parent_checkin_notices(uuid) from public,anon;
grant execute on function public.list_parent_checkin_notices(uuid) to authenticated;
notify pgrst,'reload schema';
commit;
select has_function_privilege('authenticated','public.list_parent_checkin_notices(uuid)','EXECUTE') as authenticated_recovery_ready,
 not has_function_privilege('anon','public.list_parent_checkin_notices(uuid)','EXECUTE') as anonymous_recovery_blocked;
