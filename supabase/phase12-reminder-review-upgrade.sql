-- Forward-only development upgrade. Apply once after Phase10 school/routines.
-- New reminders are unscored. No existing data is backfilled or awarded XP.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$ begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regclass('public.school_items') is null or to_regclass('public.assigned_routine_versions') is null
 or to_regprocedure('petal_private.is_vacation(uuid,date)') is null
 or to_regprocedure('petal_private.materialize_family_notice(uuid)') is null then raise exception 'Phase10 school, routines, vacations and notifications required';end if;
 if to_regclass('public.reminder_reviews') is not null then raise exception 'Reminder review upgrade already installed';end if;
end $$;
create table public.reminder_reviews (
 id uuid primary key default gen_random_uuid(),family_id uuid not null references public.families(id),teen_id uuid not null,
 kind text not null check(kind in ('school','routine')),item_id uuid not null,local_date date not null,
 title text not null,source_version integer not null check(source_version>0),
 status text not null check(status in ('submitted','approved','returned','excused','rejected')),
 version integer not null check(version>0),note text check(length(note)<=1000),
 submitted_at timestamptz not null,reviewed_at timestamptz,
 foreign key(family_id,teen_id) references public.family_actors(family_id,id),
 unique(kind,item_id,local_date)
);
create table public.reminder_review_history (
 id uuid primary key default gen_random_uuid(),family_id uuid not null references public.families(id),teen_id uuid not null,
 review_id uuid not null references public.reminder_reviews(id),actor_id uuid not null references auth.users(id),
 action text not null,before_state jsonb,after_state jsonb not null,request_id uuid not null,
 created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_id)
);
alter table public.reminder_reviews enable row level security;
alter table public.reminder_review_history enable row level security;
revoke all on public.reminder_reviews,public.reminder_review_history from public,anon,authenticated;
grant select on public.reminder_reviews,public.reminder_review_history to authenticated;
create policy subject_read on public.reminder_reviews for select to authenticated using(petal_private.can_read_teen(family_id,teen_id));
create policy subject_read on public.reminder_review_history for select to authenticated using(petal_private.can_read_teen(family_id,teen_id));

create function public.list_reminder_reviews(p_family_id uuid,p_teen_id uuid,p_from date,p_to date) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 perform petal_private.require_identity(false);
 if not petal_private.can_read_teen(p_family_id,p_teen_id) then raise exception 'family_access_required' using errcode='42501';end if;
 if p_from is null or p_to is null or p_to<p_from or p_to-p_from>366 then raise exception 'invalid_reminder_range';end if;
 return jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'reviews',
 (select coalesce(jsonb_agg(to_jsonb(r) order by r.local_date,r.submitted_at),'[]'::jsonb) from public.reminder_reviews r
 where r.family_id=p_family_id and r.teen_id=p_teen_id and r.local_date between p_from and p_to));
end $$;

create function public.reminder_review_action(p_family_id uuid,p_teen_id uuid,p_kind text,p_item_id uuid,p_local_date date,p_action text,p_expected_version integer,p_request_id uuid,p_note text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare
 u uuid:=petal_private.require_identity(false);is_parent boolean;answer jsonb;before_state jsonb;
 r public.reminder_reviews%rowtype;s public.school_items%rowtype;v public.assigned_routine_versions%rowtype;
 today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;history_id uuid;
begin
 -- Same family lock as school edits, routine edits and membership revocation.
 perform 1 from public.families where id=p_family_id for update;
 if not petal_private.can_read_teen(p_family_id,p_teen_id) then raise exception 'family_access_required' using errcode='42501';end if;
 if not exists(select 1 from public.family_actors a join public.memberships m on m.family_id=a.family_id and m.actor_id=a.id
 where a.family_id=p_family_id and a.id=p_teen_id and a.role='teen' and m.role='teen' and m.active) then raise exception 'active_teen_required' using errcode='42501';end if;
 is_parent:=petal_private.is_member(p_family_id,'parent');
 if is_parent then perform petal_private.require_identity(true);end if;
 if p_action='submit' then
  if is_parent or not exists(select 1 from public.memberships where family_id=p_family_id and actor_id=p_teen_id and user_id=u and role='teen' and active) then raise exception 'teen_owner_required' using errcode='42501';end if;
 elsif not is_parent then raise exception 'parent_required' using errcode='42501';end if;
 answer:=petal_private.begin_request(p_request_id,'reminder_review_action',jsonb_build_object('family',p_family_id,'teen',p_teen_id,'kind',p_kind,'item',p_item_id,'date',p_local_date,'action',p_action,'version',p_expected_version,'note',p_note));
 if answer is not null then return answer;end if;
 if p_kind is null or p_kind not in ('school','routine') or p_action is null or p_action not in ('submit','approved','returned','excused','rejected')
 or p_local_date is null or p_item_id is null or p_expected_version is null or p_expected_version<0 or length(coalesce(p_note,''))>1000 then raise exception 'invalid_reminder_action';end if;
 select * into r from public.reminder_reviews where family_id=p_family_id and teen_id=p_teen_id and kind=p_kind and item_id=p_item_id and local_date=p_local_date for update;
 if p_expected_version<>coalesce(r.version,0) then raise exception 'stale_reminder_refresh_required';end if;
 before_state:=case when r.id is not null then to_jsonb(r) end;
 if p_action='submit' then
  if p_local_date<>today then raise exception 'reminder_today_required';end if;
  if r.id is not null and r.status<>'returned' then raise exception 'reminder_not_submittable';end if;
  if p_kind='school' then
   select * into s from public.school_items where id=p_item_id and family_id=p_family_id and teen_id=p_teen_id for update;
   if not found or s.removed or s.completed or today>date '2026-11-27' or petal_private.is_vacation(p_family_id,today) then raise exception 'school_item_unavailable';end if;
   -- completed means suppress local notifications; the review is authoritative for approval.
   update public.school_items set completed=true,version=version+1,updated_at=clock_timestamp() where id=s.id;
  else
   select * into v from public.assigned_routine_versions where routine_id=(select routine_id from public.assigned_routine_versions where id=p_item_id and family_id=p_family_id and teen_id=p_teen_id)
    and family_id=p_family_id and teen_id=p_teen_id and effective_from<=p_local_date order by effective_from desc,version desc limit 1;
   if not found or v.id<>p_item_id or not v.active or not (extract(dow from p_local_date)::integer=any(v.weekdays)) then raise exception 'routine_occurrence_unavailable';end if;
  end if;
  if r.id is null then
   insert into public.reminder_reviews(family_id,teen_id,kind,item_id,local_date,title,source_version,status,version,note,submitted_at)
   values(p_family_id,p_teen_id,p_kind,p_item_id,p_local_date,case when p_kind='school' then s.title else v.title end,
    case when p_kind='school' then s.version else v.version end,'submitted',1,nullif(trim(p_note),''),clock_timestamp()) returning * into r;
  else
   update public.reminder_reviews set status='submitted',version=version+1,note=nullif(trim(p_note),''),submitted_at=clock_timestamp(),reviewed_at=null where id=r.id returning * into r;
  end if;
 else
  if r.id is null or r.status<>'submitted' then raise exception 'reminder_not_awaiting_review';end if;
  update public.reminder_reviews set status=p_action,version=version+1,note=nullif(trim(p_note),''),reviewed_at=clock_timestamp() where id=r.id returning * into r;
  if p_kind='school' then
   -- Returning resumes the original reminder; the other decisions suppress it.
   update public.school_items set completed=p_action<>'returned',version=version+1,updated_at=clock_timestamp() where id=p_item_id and family_id=p_family_id and teen_id=p_teen_id;
  end if;
 end if;
 insert into public.reminder_review_history(family_id,teen_id,review_id,actor_id,action,before_state,after_state,request_id)
 values(p_family_id,p_teen_id,r.id,u,p_action,before_state,to_jsonb(r),p_request_id) returning id into history_id;
 -- Dedicated audit topics resolve only against immutable reminder history below.
 insert into petal_private.outbox(family_id,topic,source_id,payload) values(p_family_id,case when p_action='submit' then 'reminder.submitted' else 'reminder.reviewed' end,history_id,jsonb_build_object('teen_id',p_teen_id));
 answer:=jsonb_build_object('request_id',p_request_id,'review',to_jsonb(r));
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;
 return answer;
end $$;

-- Preserve authoritative vacation metadata while exposing carried school reviews.
alter function public.list_school_items(uuid,uuid) rename to list_school_items_before_reminder_review;
create function public.list_school_items(p_family_id uuid,p_teen_id uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare answer jsonb;
begin
 answer:=public.list_school_items_before_reminder_review(p_family_id,p_teen_id);
 return answer||jsonb_build_object('items',(
  select coalesce(jsonb_agg(x.item||jsonb_build_object('review_status',coalesce(r.status,'pending'),'review_version',coalesce(r.version,0)) order by x.item->>'created_at'),'[]'::jsonb)
  from jsonb_array_elements(answer->'items') x(item)
  left join lateral (select status,version from public.reminder_reviews where family_id=p_family_id and teen_id=p_teen_id and kind='school' and item_id=(x.item->>'id')::uuid order by local_date desc,submitted_at desc limit 1) r on true
 ));
end $$;

-- One review per immutable routine version and calendar date, across all times.
create or replace function petal_private.routine_snapshot(p_family_id uuid,p_teen_id uuid,p_from date,p_to date) returns jsonb language sql stable security definer set search_path='' as $$
 select coalesce(jsonb_agg(to_jsonb(r)||jsonb_build_object('local_date',d::date,'review_status',coalesce(review.status,'pending'),'review_version',coalesce(review.version,0)) order by d,r.title,r.routine_id),'[]'::jsonb)
 from pg_catalog.generate_series(p_from::timestamp,p_to::timestamp,interval '1 day') d
 cross join lateral (select distinct on (routine_id) * from public.assigned_routine_versions where family_id=p_family_id and teen_id=p_teen_id and effective_from<=d::date order by routine_id,effective_from desc,version desc) r
 left join public.reminder_reviews review on review.family_id=p_family_id and review.teen_id=p_teen_id and review.kind='routine' and review.item_id=r.id and review.local_date=d::date
 where r.active and extract(dow from d)::integer=any(r.weekdays) and petal_private.can_read_teen(p_family_id,p_teen_id);
$$;

-- Keep create/edit/remove approval behavior; intercept only legacy completion.
alter function public.school_item_action(uuid,uuid,uuid,text,text,integer,uuid,uuid) rename to school_item_action_before_reminder_review;
create function public.school_item_action(p_family_id uuid,p_teen_id uuid,p_item_id uuid,p_action text,p_title text,p_expected_version integer,p_request_id uuid,p_change_id uuid default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare answer jsonb;r public.reminder_reviews%rowtype;s public.school_items%rowtype;today date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date;u uuid;prior jsonb;
begin
 if p_action is distinct from 'complete' then return public.school_item_action_before_reminder_review(p_family_id,p_teen_id,p_item_id,p_action,p_title,p_expected_version,p_request_id,p_change_id);end if;
 u:=petal_private.require_identity(false);
 perform 1 from public.families where id=p_family_id for update;
 if not petal_private.can_read_teen(p_family_id,p_teen_id) then raise exception 'family_access_required' using errcode='42501';end if;
 -- A separate receipt preserves the old school's retry contract including expected version.
 prior:=petal_private.begin_request(p_request_id,'school_complete_review',jsonb_build_object('family',p_family_id,'teen',p_teen_id,'item',p_item_id,'title',p_title,'version',p_expected_version,'change',p_change_id));
 if prior is not null then return prior;end if;
 select * into s from public.school_items where id=p_item_id and family_id=p_family_id and teen_id=p_teen_id for update;
 if not found or s.version is distinct from p_expected_version then raise exception 'stale_school_item';end if;
 select * into r from public.reminder_reviews where kind='school' and item_id=p_item_id and local_date=today;
 -- Internal delegated request gets an independent receipt; never reuse the caller key.
 answer:=public.reminder_review_action(p_family_id,p_teen_id,'school',p_item_id,today,'submit',coalesce(r.version,0),gen_random_uuid(),null);
 select * into s from public.school_items where id=p_item_id;
 answer:=jsonb_build_object('request_id',p_request_id,'item',to_jsonb(s),'change_id',null,'review',answer->'review');
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;return answer;
end $$;

-- The existing allowlist resolver remains in charge of every other topic.
alter function petal_private.materialize_family_notice(uuid) rename to materialize_family_notice_before_reminder_review;
create function petal_private.materialize_family_notice(p_event_id uuid) returns void language plpgsql security definer set search_path='' as $$
declare e petal_private.outbox%rowtype;h public.reminder_review_history%rowtype;recipient text;
begin
 select * into e from petal_private.outbox where id=p_event_id;
 if not found then return;end if;
 if e.topic not in ('reminder.submitted','reminder.reviewed') then perform petal_private.materialize_family_notice_before_reminder_review(p_event_id);return;end if;
 if e.created_at<clock_timestamp()-interval '7 days' then return;end if;
 select * into h from public.reminder_review_history where id=e.source_id and family_id=e.family_id;
 if not found or (e.topic='reminder.submitted') is distinct from (h.action='submit') then return;end if;
 recipient:=case when h.action='submit' then 'parent' else 'teen' end;
 insert into public.family_notices(source_event_id,recipient_user_id,family_id,recipient_role,teen_id,local_date,destination,created_at,expires_at)
 select e.id,m.user_id,e.family_id,m.role,h.teen_id,(h.after_state->>'local_date')::date,
  case when h.after_state->>'kind'='school' then 'school' else 'routines' end,e.created_at,e.created_at+interval '7 days'
 from public.memberships m where m.family_id=e.family_id and m.active and m.role=recipient and (recipient='parent' or m.actor_id=h.teen_id) and m.user_id<>h.actor_id
 on conflict(source_event_id,recipient_user_id) do nothing;
end $$;
revoke execute on function public.school_item_action_before_reminder_review(uuid,uuid,uuid,text,text,integer,uuid,uuid),public.list_school_items_before_reminder_review(uuid,uuid),petal_private.materialize_family_notice_before_reminder_review(uuid),petal_private.materialize_family_notice(uuid),petal_private.routine_snapshot(uuid,uuid,date,date) from public,anon,authenticated;
revoke execute on function public.list_reminder_reviews(uuid,uuid,date,date),public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text),public.school_item_action(uuid,uuid,uuid,text,text,integer,uuid,uuid) from public,anon;
grant execute on function public.list_reminder_reviews(uuid,uuid,date,date),public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text),public.school_item_action(uuid,uuid,uuid,text,text,integer,uuid,uuid) to authenticated;
revoke execute on function public.list_school_items(uuid,uuid) from public,anon;
grant execute on function public.list_school_items(uuid,uuid) to authenticated;
notify pgrst,'reload schema';
select to_regclass('public.reminder_reviews') is not null as reminder_reviews_ready,
 has_function_privilege('authenticated','public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text)','EXECUTE') as authenticated_actions_ready,
 not has_function_privilege('anon','public.reminder_review_action(uuid,uuid,text,uuid,date,text,integer,uuid,text)','EXECUTE') as anonymous_actions_blocked;
commit;
