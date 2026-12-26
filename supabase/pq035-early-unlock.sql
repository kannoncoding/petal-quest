begin;
alter table petal_private.phone_access_events add column early_days integer check(early_days is null or (early_days between 1 and 7 and not locked));
create function public.unlock_phone_early(p_expected_days integer,p_family_id uuid,p_teen_id uuid,p_expected_version bigint,p_active boolean,p_request_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare s jsonb; prior petal_private.phone_access_events%rowtype;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 if p_active is not true or p_expected_days is null or p_expected_days not between 1 and 7 or p_expected_version is null or p_request_id is null then raise exception 'missing_phone_action';end if;
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 perform pg_advisory_xact_lock(hashtextextended(p_teen_id::text,82));
 select * into prior from petal_private.phone_access_events where request_id=p_request_id;
 if found then
  if prior.early_days is distinct from p_expected_days or prior.family_id<>p_family_id or prior.teen_id<>p_teen_id or prior.actor<>auth.uid() or prior.locked=p_active or prior.version<>p_expected_version+1 then raise exception 'request_conflict';end if;
 else
  s:=petal_private.phone_access(p_family_id,p_teen_id);
  if (s->>'version')::bigint<>p_expected_version or (s->>'locked')::boolean<>p_active then raise exception 'stale_phone_action';end if;
  if (s->>'days_remaining')::int is distinct from p_expected_days then raise exception 'stale_phone_action';end if;
  insert into petal_private.phone_access_events(family_id,teen_id,version,request_id,actor,locked,early_days)
  values(p_family_id,p_teen_id,p_expected_version+1,p_request_id,auth.uid(),false,p_expected_days);
 end if;
 return jsonb_build_object('request_id',p_request_id,'status','saved');
end $$;

revoke all on function public.unlock_phone_early(integer,uuid,uuid,bigint,boolean,uuid) from public,anon,service_role;
grant execute on function public.unlock_phone_early(integer,uuid,uuid,bigint,boolean,uuid) to authenticated;
notify pgrst,'reload schema';
select has_function_privilege('authenticated','public.unlock_phone_early(integer,uuid,uuid,bigint,boolean,uuid)','execute') as early_unlock_ready,
 not has_function_privilege('anon','public.unlock_phone_early(integer,uuid,uuid,bigint,boolean,uuid)','execute') as anonymous_blocked;
commit;
