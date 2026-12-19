-- Forward-only owner upgrade. No task, submission, score or historical backfill.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$ begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regprocedure('petal_private.materialize_family_notice(uuid)') is null or to_regclass('public.occurrence_corrections') is null then raise exception 'Phase10 notifications and Phase9 accounting required';end if;
 if to_regclass('public.task_reminders') is not null then raise exception 'Task reminder upgrade already installed';end if;
end $$;
create table public.task_reminders (
 id uuid primary key default gen_random_uuid(),family_id uuid not null references public.families(id),
 teen_id uuid not null,occurrence_id uuid not null,local_date date not null,
 reason text not null check(length(trim(reason)) between 1 and 1000 and reason ~ '[^[:space:]]'),
 actor_id uuid not null references auth.users(id),request_id uuid not null,
 created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_id),
 foreign key(occurrence_id,family_id) references public.task_occurrences(id,family_id),
 foreign key(family_id,teen_id) references public.family_actors(family_id,id)
);
create index task_reminders_subject_date on public.task_reminders(family_id,teen_id,local_date,created_at);
alter table public.task_reminders enable row level security;
revoke all on public.task_reminders from public,anon,authenticated;
grant select on public.task_reminders to authenticated;
create policy subject_read on public.task_reminders for select to authenticated using(petal_private.can_read_teen(family_id,teen_id));
create function public.send_task_reminder(p_occurrence_id uuid,p_reason text,p_request_id uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);o public.task_occurrences%rowtype;r public.task_reminders%rowtype;answer jsonb;
begin
 select * into o from public.task_occurrences where id=p_occurrence_id;
 if not found then raise exception 'parent_required' using errcode='42501';end if;
 perform 1 from public.families where id=o.family_id for update;
 if not petal_private.is_member(o.family_id,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 if not exists(select 1 from public.family_actors a join public.memberships m on m.family_id=a.family_id and m.actor_id=a.id
 where a.family_id=o.family_id and a.id=o.teen_id and a.role='teen' and m.role='teen' and m.active) then raise exception 'active_teen_required' using errcode='42501';end if;
 answer:=petal_private.begin_request(p_request_id,'send_task_reminder',jsonb_build_object('occurrence_id',p_occurrence_id,'reason',p_reason));
 if answer is not null then return answer;end if;
 if p_reason is null or length(trim(p_reason)) not between 1 and 1000 or p_reason !~ '[^[:space:]]' then raise exception 'invalid_reminder_reason';end if;
 select * into o from public.task_occurrences where id=p_occurrence_id for update;
 if exists(select 1 from public.submissions where occurrence_id=o.id) or exists(select 1 from public.occurrence_corrections where occurrence_id=o.id)
 or exists(select 1 from public.bonus_activities where occurrence_id=o.id) then raise exception 'task_not_unsubmitted';end if;
 if clock_timestamp()>=petal_private.day_deadline(o.family_id,o.teen_id,o.local_date) then raise exception 'day_sealed';end if;
 if o.local_date>(clock_timestamp() at time zone 'America/Costa_Rica')::date then raise exception 'future_task';end if;
 insert into public.task_reminders(family_id,teen_id,occurrence_id,local_date,reason,actor_id,request_id)
 values(o.family_id,o.teen_id,o.id,o.local_date,trim(p_reason),u,p_request_id) returning * into r;
 insert into petal_private.outbox(family_id,topic,source_id,payload) values(o.family_id,'task.reminder',r.id,'{}'::jsonb);
 answer:=jsonb_build_object('request_id',p_request_id,'task_reminder',to_jsonb(r));
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;
 return answer;
end $$;
create function public.list_task_reminders(p_family_id uuid,p_teen_id uuid,p_from date,p_to date) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 perform petal_private.require_identity(false);
 if not petal_private.can_read_teen(p_family_id,p_teen_id) then raise exception 'family_access_required' using errcode='42501';end if;
 if p_from is null or p_to is null or p_to<p_from or p_to-p_from>366 then raise exception 'invalid_reminder_range';end if;
 return jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'task_reminders',
 (select coalesce(jsonb_agg(to_jsonb(r) order by r.created_at,r.id),'[]'::jsonb) from public.task_reminders r
 where r.family_id=p_family_id and r.teen_id=p_teen_id and r.local_date between p_from and p_to));
end $$;
-- Resolve the topic solely against immutable reminder facts; never accept payload recipients.
alter function petal_private.materialize_family_notice(uuid) rename to materialize_family_notice_before_task_reminder;
create function petal_private.materialize_family_notice(p_event_id uuid) returns void language plpgsql security definer set search_path='' as $$
declare e petal_private.outbox%rowtype;r public.task_reminders%rowtype;
begin
 select * into e from petal_private.outbox where id=p_event_id;
 if not found then return;end if;
 if e.topic<>'task.reminder' then perform petal_private.materialize_family_notice_before_task_reminder(p_event_id);return;end if;
 if e.created_at<clock_timestamp()-interval '7 days' then return;end if;
 select * into r from public.task_reminders where id=e.source_id and family_id=e.family_id;
 if not found then return;end if;
 insert into public.family_notices(source_event_id,recipient_user_id,family_id,recipient_role,teen_id,local_date,destination,created_at,expires_at)
 select e.id,m.user_id,r.family_id,'teen',r.teen_id,r.local_date,case when r.local_date=(clock_timestamp() at time zone 'America/Costa_Rica')::date then 'today' else 'review' end,e.created_at,e.created_at+interval '7 days'
 from public.memberships m where m.family_id=r.family_id and m.actor_id=r.teen_id and m.role='teen' and m.active
 on conflict(source_event_id,recipient_user_id) do nothing;
end $$;
revoke execute on function petal_private.materialize_family_notice_before_task_reminder(uuid),petal_private.materialize_family_notice(uuid) from public,anon,authenticated;
revoke execute on function public.send_task_reminder(uuid,text,uuid),public.list_task_reminders(uuid,uuid,date,date) from public,anon;
grant execute on function public.send_task_reminder(uuid,text,uuid),public.list_task_reminders(uuid,uuid,date,date) to authenticated;
notify pgrst,'reload schema';
select to_regclass('public.task_reminders') is not null as task_reminders_ready,
 has_function_privilege('authenticated','public.send_task_reminder(uuid,text,uuid)','EXECUTE') as parent_rpc_ready,
 not has_function_privilege('anon','public.send_task_reminder(uuid,text,uuid)','EXECUTE') as anonymous_blocked,
 not has_table_privilege('authenticated','public.task_reminders','INSERT') as direct_writes_blocked;
commit;
