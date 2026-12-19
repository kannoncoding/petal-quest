-- Apply after the Phase 12 reminder review upgrade
-- Preserve existing local reminders
begin;

create table petal_private.personal_reminder_shares (
 id uuid primary key,
 family_id uuid not null references public.families(id) on delete cascade,
 teen_id uuid not null,
 created_by uuid not null,
 title text,
 local_time time without time zone,
 local_date date,
 weekdays integer[],
 time_zone text,
 deleted boolean not null default false,
 foreign key(family_id,teen_id) references public.family_actors(family_id,id) on delete cascade
);
create index personal_reminder_shares_subject
 on petal_private.personal_reminder_shares(family_id,teen_id) where not deleted;
alter table petal_private.personal_reminder_shares enable row level security;
revoke all on petal_private.personal_reminder_shares from public,anon,authenticated;

create function public.save_personal_reminder_share(
 p_family_id uuid,p_teen_id uuid,p_reminder_id uuid,p_action text,p_title text,
 p_local_time time without time zone,p_local_date date,p_weekdays integer[],p_time_zone text,p_request_id uuid
) returns jsonb language plpgsql security definer set search_path='' as $$
declare
 u uuid:=petal_private.require_identity(false);
 answer jsonb;
begin
 -- Serialize writes with membership revocation and family changes
 perform 1 from public.families where id=p_family_id for update;
 if not exists(
  select 1 from public.memberships m join public.family_actors a on a.family_id=m.family_id and a.id=m.actor_id
  where m.family_id=p_family_id and m.actor_id=p_teen_id and m.user_id=u and m.active and m.role='teen' and a.role='teen'
 ) then raise exception 'teen_owner_required' using errcode='42501'; end if;
 if p_action is null or p_action not in ('create','update','delete') or p_reminder_id is null then
  raise exception 'invalid_personal_reminder_action';
 end if;
 if p_action<>'delete' and (
  p_title is null or length(trim(p_title)) not between 1 and 160 or length(p_title)>160
  or p_local_time is null or p_local_time>=time '24:00'
  or p_time_zone is null or length(p_time_zone) not between 1 and 100
  or p_weekdays is null or cardinality(p_weekdays)>7 or array_position(p_weekdays,null) is not null
  or not p_weekdays <@ array[1,2,3,4,5,6,7]
  or (p_local_date is null)=(cardinality(p_weekdays)=0)
  or p_local_date not between date '0001-01-01' and date '9999-12-31'
 ) then raise exception 'invalid_personal_reminder_schedule'; end if;
 answer:=petal_private.begin_request(p_request_id,'save_personal_reminder_share',
  jsonb_build_object('family',p_family_id,'teen',p_teen_id,'reminder',p_reminder_id,'action',p_action,
   'title',p_title,'time',p_local_time,'date',p_local_date,'weekdays',p_weekdays,'zone',p_time_zone));
 if answer is not null then return answer; end if;
 if p_action='create' then
  insert into petal_private.personal_reminder_shares(id,family_id,teen_id,created_by,title,local_time,local_date,weekdays,time_zone)
  values(p_reminder_id,p_family_id,p_teen_id,u,p_title,p_local_time,p_local_date,p_weekdays,p_time_zone)
  on conflict(id) do nothing;
  if found then
   insert into petal_private.outbox(family_id,topic,source_id,payload)
   values(p_family_id,'personal_reminder.created',p_reminder_id,jsonb_build_object('teen_id',p_teen_id));
  elsif not exists(select 1 from petal_private.personal_reminder_shares
   where id=p_reminder_id and family_id=p_family_id and teen_id=p_teen_id and created_by=u and deleted) then
   raise exception 'personal_reminder_unavailable';
  end if;
 elsif p_action='update' then
  update petal_private.personal_reminder_shares
  set title=p_title,local_time=p_local_time,local_date=p_local_date,weekdays=p_weekdays,time_zone=p_time_zone
  where id=p_reminder_id and family_id=p_family_id and teen_id=p_teen_id and created_by=u and not deleted;
  if not found then raise exception 'personal_reminder_unavailable'; end if;
 else
  -- A tombstone blocks a delayed create request after a lost receipt
  -- even if the request reaches the server after deletion
  insert into petal_private.personal_reminder_shares as r(id,family_id,teen_id,created_by,deleted)
  values(p_reminder_id,p_family_id,p_teen_id,u,true)
  on conflict(id) do update
  set deleted=true,title=null,local_time=null,local_date=null,weekdays=null,time_zone=null
  where r.family_id=p_family_id and r.teen_id=p_teen_id and r.created_by=u;
  if not found then raise exception 'personal_reminder_unavailable'; end if;
  update public.family_notices n set expires_at=least(n.expires_at,clock_timestamp())
  from petal_private.outbox e where e.id=n.source_event_id and e.family_id=p_family_id
   and e.source_id=p_reminder_id and e.topic='personal_reminder.created' and n.recipient_role='parent';
  if exists(select 1 from pg_catalog.pg_attribute where attrelid='public.family_notices'::regclass
   and attname='parent_alert_suppressed' and not attisdropped) then
   execute 'update public.family_notices n set parent_alert_suppressed=true
    from petal_private.outbox e where e.id=n.source_event_id and e.family_id=$1
     and e.source_id=$2 and e.topic=''personal_reminder.created'' and n.recipient_role=''parent'''
    using p_family_id,p_reminder_id;
  end if;
 end if;
 answer:=jsonb_build_object('request_id',p_request_id);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;
 return answer;
end $$;

create function public.list_personal_reminder_shares(p_family_id uuid,p_teen_id uuid)
returns jsonb language plpgsql stable security definer set search_path='' as $$
begin
 perform petal_private.require_identity(true);
 if not petal_private.is_member(p_family_id,'parent') or not petal_private.can_read_teen(p_family_id,p_teen_id) then
  raise exception 'parent_access_required' using errcode='42501';
 end if;
 return jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'reminders',(
  select coalesce(jsonb_agg(jsonb_build_object(
   'id',r.id,'title',r.title,'local_time',r.local_time,'local_date',r.local_date,'weekdays',r.weekdays,'time_zone',r.time_zone
  ) order by r.local_date nulls last,r.local_time,r.title,r.id),'[]'::jsonb)
  from petal_private.personal_reminder_shares r
  where r.family_id=p_family_id and r.teen_id=p_teen_id and not r.deleted
 ));
end $$;

alter function petal_private.materialize_family_notice(uuid) rename to materialize_family_notice_before_personal_reminders;
create function petal_private.materialize_family_notice(p_event_id uuid)
returns void language plpgsql security definer set search_path='' as $$
declare e petal_private.outbox%rowtype;r petal_private.personal_reminder_shares%rowtype;
begin
 select * into e from petal_private.outbox where id=p_event_id;
 if not found then return; end if;
 if e.topic<>'personal_reminder.created' then
  perform petal_private.materialize_family_notice_before_personal_reminders(p_event_id);
  return;
 end if;
 if e.created_at<clock_timestamp()-interval '7 days' then return; end if;
 -- Match save and delete lock order before taking the share lock and inserting family notices
 perform 1 from public.families where id=e.family_id for key share;
 select * into r from petal_private.personal_reminder_shares
 where id=e.source_id and family_id=e.family_id and not deleted for share;
 if not found then return; end if;
 insert into public.family_notices(source_event_id,recipient_user_id,family_id,recipient_role,teen_id,local_date,destination,created_at,expires_at)
 select e.id,m.user_id,e.family_id,'parent',r.teen_id,(e.created_at at time zone 'America/Costa_Rica')::date,
  'routines',e.created_at,e.created_at+interval '7 days'
 from public.memberships m
 where m.family_id=e.family_id and m.active and m.role='parent' and m.user_id<>r.created_by
 on conflict(source_event_id,recipient_user_id) do nothing;
end $$;

revoke execute on function petal_private.materialize_family_notice_before_personal_reminders(uuid),
 petal_private.materialize_family_notice(uuid) from public,anon,authenticated;
revoke execute on function public.save_personal_reminder_share(uuid,uuid,uuid,text,text,time,date,integer[],text,uuid),
 public.list_personal_reminder_shares(uuid,uuid) from public,anon;
grant execute on function public.save_personal_reminder_share(uuid,uuid,uuid,text,text,time,date,integer[],text,uuid),
 public.list_personal_reminder_shares(uuid,uuid) to authenticated;
notify pgrst,'reload schema';
commit;
