-- Apply once after phase12-reminder-review-upgrade.sql.
begin;
set local lock_timeout='5s';

-- Keep the school approval, identity, version and receipt checks outside term too.
create or replace function public.school_item_action_before_reminder_review(p_family_id uuid,p_teen_id uuid,p_item_id uuid,p_action text,p_title text,p_expected_version integer,p_request_id uuid,p_change_id uuid default null) returns jsonb language plpgsql security definer set search_path='' as $$
declare answer jsonb;begin
 perform petal_private.require_identity(false);
 if not petal_private.can_read_teen(p_family_id,p_teen_id) then raise exception 'family_access_required' using errcode='42501';end if;
 select result into answer from petal_private.idempotency where user_id=auth.uid() and request_id=p_request_id;
 if answer is null and p_action not in ('approve','reject','remove') and ((clock_timestamp() at time zone 'America/Costa_Rica')::date>date '2026-11-27' or petal_private.is_vacation(p_family_id,(clock_timestamp() at time zone 'America/Costa_Rica')::date)) then raise exception 'school_term_inactive';end if;
 return public.school_item_action_before_vacations(p_family_id,p_teen_id,p_item_id,p_action,p_title,p_expected_version,p_request_id,p_change_id);
end $$;

-- Suppress all times of one occurrence without changing the immutable schedule.
create table petal_private.removed_routine_days(
 family_id uuid not null,teen_id uuid not null,item_id uuid not null references public.assigned_routine_versions(id),
 local_date date not null,actor_id uuid not null references auth.users(id),request_id uuid not null,
 removed_at timestamptz not null default clock_timestamp(),primary key(item_id,local_date)
);
alter table petal_private.removed_routine_days enable row level security;
revoke all on petal_private.removed_routine_days from public,anon,authenticated;

alter function petal_private.routine_snapshot(uuid,uuid,date,date) rename to routine_snapshot_before_pq010;
create function petal_private.routine_snapshot(p_family_id uuid,p_teen_id uuid,p_from date,p_to date) returns jsonb language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(item order by pos),'[]'::jsonb)
 from jsonb_array_elements(petal_private.routine_snapshot_before_pq010(p_family_id,p_teen_id,p_from,p_to)) with ordinality x(item,pos)
 where not exists(select from petal_private.removed_routine_days d where d.item_id=(item->>'id')::uuid and d.local_date=(item->>'local_date')::date)
$$;
revoke execute on function petal_private.routine_snapshot(uuid,uuid,date,date) from public,anon,authenticated;

alter function public.list_reminder_reviews(uuid,uuid,date,date) rename to list_reminder_reviews_before_pq010;
create function public.list_reminder_reviews(p_family_id uuid,p_teen_id uuid,p_from date,p_to date) returns jsonb language plpgsql security definer set search_path='' as $$
declare answer jsonb;
begin
 answer:=public.list_reminder_reviews_before_pq010(p_family_id,p_teen_id,p_from,p_to);
 return answer||jsonb_build_object('routines',petal_private.routine_snapshot(p_family_id,p_teen_id,p_from,p_to),
 'reviews',(select coalesce(jsonb_agg(item order by pos),'[]'::jsonb)
 from jsonb_array_elements(answer->'reviews') with ordinality x(item,pos)
 where case item->>'kind' when 'school' then exists(select from public.school_items s where s.id=(item->>'item_id')::uuid and not s.removed)
 else not exists(select from petal_private.removed_routine_days d where d.item_id=(item->>'item_id')::uuid and d.local_date=(item->>'local_date')::date) end));
end $$;

alter function public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text) rename to reminder_review_action_before_pq010;
create function public.reminder_review_action(p_family_id uuid,p_teen_id uuid,p_kind text,p_item_id uuid,p_local_date date,p_action text,p_expected_version integer,p_request_id uuid,p_note text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(false);answer jsonb;revision integer;
begin
 perform 1 from public.families where id=p_family_id for update;
 if not petal_private.can_read_teen(p_family_id,p_teen_id) then raise exception 'family_access_required' using errcode='42501';end if;
 if p_action is distinct from 'delete' then
  if (p_kind='school' and exists(select from public.school_items where id=p_item_id and family_id=p_family_id and teen_id=p_teen_id and removed))
   or (p_kind='routine' and exists(select from petal_private.removed_routine_days where item_id=p_item_id and local_date=p_local_date and family_id=p_family_id and teen_id=p_teen_id))
  then raise exception 'reminder_removed';end if;
  return public.reminder_review_action_before_pq010(p_family_id,p_teen_id,p_kind,p_item_id,p_local_date,p_action,p_expected_version,p_request_id,p_note);
 end if;
 if not petal_private.is_member(p_family_id,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 perform petal_private.require_identity(true);
 if p_kind is distinct from 'routine' or p_local_date is null or p_note is not null then raise exception 'invalid_removal';end if;
 answer:=petal_private.begin_request(p_request_id,'delete_routine_day',jsonb_build_object('family',p_family_id,'teen',p_teen_id,'item',p_item_id,'date',p_local_date,'version',p_expected_version));
 if answer is not null then return answer;end if;
 select version into revision from public.reminder_reviews where family_id=p_family_id and teen_id=p_teen_id and kind='routine' and item_id=p_item_id and local_date=p_local_date;
 if coalesce(revision,0) is distinct from p_expected_version then raise exception 'stale_reminder';end if;
 if not exists(select from jsonb_array_elements(petal_private.routine_snapshot(p_family_id,p_teen_id,p_local_date,p_local_date)) x where (x->>'id')::uuid=p_item_id) then raise exception 'routine_occurrence_unavailable';end if;
 insert into petal_private.removed_routine_days(family_id,teen_id,item_id,local_date,actor_id,request_id)
 values(p_family_id,p_teen_id,p_item_id,p_local_date,u,p_request_id);
 answer:=jsonb_build_object('request_id',p_request_id,'removed',true);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;
 return answer;
end $$;
revoke execute on function public.list_reminder_reviews_before_pq010(uuid,uuid,date,date),public.reminder_review_action_before_pq010(uuid,uuid,text,uuid,date,text,integer,uuid,text) from public,anon,authenticated;
revoke execute on function public.list_reminder_reviews(uuid,uuid,date,date),public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text) from public,anon;
grant execute on function public.list_reminder_reviews(uuid,uuid,date,date),public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text) to authenticated;
notify pgrst,'reload schema';
select to_regprocedure('public.reminder_review_action_before_pq010(uuid,uuid,text,uuid,date,text,integer,uuid,text)') is not null as removal_ready,
 not has_function_privilege('anon','public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text)','execute') as anonymous_blocked,
 (select relrowsecurity from pg_class where oid='petal_private.removed_routine_days'::regclass) as rls_enabled;
commit;
