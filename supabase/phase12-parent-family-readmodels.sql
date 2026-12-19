-- Forward-only, read-only Parent models. Apply after the installed family-trial repair.
-- No occurrences, accounting, wallets, requests or health-sharing policy are changed.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$ begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regprocedure('petal_private.require_reward_parent(uuid,uuid)') is null then
  raise exception 'Missing Parent reward authorization helper; install the Parent Rewards upgrade first';end if;
 if to_regprocedure('petal_private.attitude_day(uuid,uuid,date)') is null then
  raise exception 'Missing attitude helper; install the family trial repair first';end if;
end $$;

create function public.get_parent_month_stats(p_family_id uuid,p_teen_id uuid) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare today date:=(current_timestamp at time zone 'America/Costa_Rica')::date;
 first_day date:=date_trunc('month',today)::date;answer jsonb;archive_rows jsonb:='[]'::jsonb;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 -- Tracker history is optional on installed trial families. Resolve its table
 -- only when present, after authorization, without creating or importing history.
 if to_regclass('public.tracker_import_days') is not null then
  execute 'select coalesce(jsonb_agg(jsonb_build_object(''local_date'',local_date,''recorded_score'',recorded_score,''task_details_available'',task_details_available,''tasks'',tasks)),''[]''::jsonb)
   from public.tracker_import_days where family_id=$1 and teen_id=$2 and local_date between $3 and $4'
  into archive_rows using p_family_id,p_teen_id,first_day,today;
 end if;
 with native_days as (
  select d.local_date,a.protected_score score from public.day_results d
  left join lateral(select protected_score from public.daily_accounting a where a.family_id=d.family_id and a.teen_id=d.teen_id and a.local_date=d.local_date order by revision desc limit 1) a on true
  where d.family_id=p_family_id and d.teen_id=p_teen_id and d.local_date between first_day and today and d.first_published_at is not null
 ), archive_days as (
  select d.* from jsonb_to_recordset(archive_rows) as d(local_date date,recorded_score integer,task_details_available boolean,tasks jsonb)
  where not exists(select 1 from native_days n where n.local_date=d.local_date)
 ), published as (
  select local_date,score from native_days union all select local_date,recorded_score from archive_days
 ), optional_rows as (
  select o.local_date,case when d.catalogue_key ~ '^duty-(wd|we)-0(0[7-9]|1[0-3])$' then 'duty-'||right(d.catalogue_key,3) else coalesce(d.catalogue_key,d.id::text) end key,
   o.title_snapshot title,coalesce(c.outcome,s.status,'open')='approved' completed
  from public.task_occurrences o join native_days n on n.local_date=o.local_date
  join public.task_definitions d on d.id=o.definition_id and d.family_id=o.family_id
  left join public.submissions s on s.occurrence_id=o.id
  left join lateral(select outcome from public.occurrence_corrections where occurrence_id=o.id order by created_at desc,id desc limit 1)c on true
  where o.family_id=p_family_id and o.teen_id=p_teen_id and o.points_snapshot>=0 and o.points_snapshot<5
  union all
  select d.local_date,case when (t->>'order')::integer between 7 and 13 then 'duty-'||lpad(t->>'order',3,'0') else 'archive-'||regexp_replace(lower(t->>'title'),'[^a-z0-9]','','g') end,t->>'title',(t->>'completed')::boolean
  from archive_days d cross join lateral jsonb_array_elements(case when d.task_details_available then d.tasks else '[]'::jsonb end)t
  where jsonb_typeof(t->'points')='number' and (t->>'points')::numeric>=0 and (t->>'points')::numeric<5
 ), optional_counts as (
  select key,(array_agg(title order by local_date desc,title))[1] title,count(*) filter(where completed)::integer completed,count(*)::integer eligible,
   count(*) filter(where completed)::numeric/count(*) completion_rate from optional_rows group by key
 ), requests as (
  select r.outcome_key key,count(*)::integer count,
   (array_agg(nullif(trim(r.catalogue_snapshot->>'title'),'') order by r.created_at desc,r.id desc) filter(where nullif(trim(r.catalogue_snapshot->>'title'),'') is not null))[1] snapshot_title
  from public.extra_outcome_requests r
  where r.family_id=p_family_id and r.teen_id=p_teen_id and r.kind='privilege'
  and (r.created_at at time zone 'America/Costa_Rica')::date between first_day and today group by r.outcome_key
 ), catalogue as (
  select v->>'id' key,v->>'title' title from jsonb_array_elements(petal_private.outcome_catalogue()->'privileges')v
 ), request_counts as (
  select c.key,c.title,coalesce(r.count,0) count from catalogue c left join requests r using(key)
  union all select r.key,coalesce(r.snapshot_title,'Previously requested privilege'),r.count from requests r where not exists(select 1 from catalogue c where c.key=r.key)
 )
 select jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'period_start',first_day,'as_of_date',today,
  'avg_score',(select avg(score) from published),'published_days',(select count(*) from published),
  'failed_attitude_days',(select count(*) from (select local_date from public.task_occurrences where family_id=p_family_id and teen_id=p_teen_id and local_date between first_day and today union select local_date from archive_days)d where (petal_private.attitude_day(p_family_id,p_teen_id,d.local_date)->>'failed_attitude_count')::integer>0),
  'least_done_optional',(select coalesce(jsonb_agg(to_jsonb(o) order by completion_rate,completed,key),'[]') from (select * from optional_counts order by completion_rate,completed,key limit 3)o),
  'has_optional_data',exists(select 1 from optional_counts),'has_requests',exists(select 1 from requests),
  'most_requested_privileges',(select coalesce(jsonb_agg(to_jsonb(r) order by count desc,key),'[]') from (select * from request_counts where count>0 order by count desc,key limit 3)r),
  'least_requested_privileges',case when exists(select 1 from requests) then (select coalesce(jsonb_agg(to_jsonb(r) order by count,key),'[]') from (select * from request_counts order by count,key limit 3)r) else '[]'::jsonb end)
 into answer;
 return answer;
end $$;

create function public.get_parent_health_month(p_family_id uuid,p_teen_id uuid,p_month_start date) returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare today date:=(current_timestamp at time zone 'America/Costa_Rica')::date;last_day date;ranges jsonb;alerts jsonb;available boolean;installations jsonb;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 if p_month_start is null or p_month_start<>date_trunc('month',p_month_start)::date then raise exception 'invalid_month_start';end if;
 last_day:=least(today,(p_month_start+interval '1 month -1 day')::date);
 select exists(select 1 from public.health_installations i where i.family_id=p_family_id and i.teen_id=p_teen_id and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)) into available;
 select coalesce(jsonb_agg(jsonb_build_object('installation_id',v->>'installation_id','enrollment_generation',v->>'enrollment_generation','latest_wipe_status',v->'latest_wipe_status') order by v->>'installation_id'),'[]') into installations
 from jsonb_array_elements(petal_private.list_health_installations()->'installations')v
 where v->>'family_id'=p_family_id::text and v->>'teen_id'=p_teen_id::text;
 select coalesce(jsonb_agg(jsonb_build_object('start_date',start_date,'end_date',end_date,'ongoing',ongoing) order by start_date,end_date),'[]') into ranges from (
  select distinct greatest(r.start_date,p_month_start) start_date,least(coalesce(r.end_date,today),last_day) end_date,r.end_date is null ongoing
  from public.period_date_ranges r join public.health_installations i on i.installation_id=r.installation_id and i.user_id=r.user_id
   and i.enrollment_generation=r.enrollment_generation and i.family_id=r.family_id and i.teen_id=r.teen_id
  where r.family_id=p_family_id and r.teen_id=p_teen_id and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)
   and r.start_date<=last_day and coalesce(r.end_date,today)>=p_month_start
 )s;
 select coalesce(jsonb_agg(local_date order by local_date),'[]') into alerts from (
  select distinct q.local_date from petal_private.health_alert_recipients q
  join public.health_installations i on i.installation_id=q.installation_id and i.user_id=q.target_user_id
   and i.enrollment_generation=q.enrollment_generation and i.family_id=q.family_id
  where q.family_id=p_family_id and i.teen_id=p_teen_id and q.recipient_user_id=auth.uid()
   and q.local_date between p_month_start and last_day and petal_private.health_visible(i.family_id,i.teen_id,i.user_id)
 )s;
 return jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'period_start',p_month_start,'as_of_date',today,
  'period_ranges',ranges,'high_pain_dates',alerts,'shared_status_available',available,'installations',installations);
end $$;
revoke execute on function public.get_parent_month_stats(uuid,uuid),public.get_parent_health_month(uuid,uuid,date) from public,anon;
grant execute on function public.get_parent_month_stats(uuid,uuid),public.get_parent_health_month(uuid,uuid,date) to authenticated;
notify pgrst,'reload schema';
select
 to_regprocedure('public.get_parent_month_stats(uuid,uuid)') is not null as month_stats_ready,
 to_regprocedure('public.get_parent_health_month(uuid,uuid,date)') is not null as health_month_ready,
 not has_function_privilege('anon','public.get_parent_month_stats(uuid,uuid)','EXECUTE')
 and not has_function_privilege('anon','public.get_parent_health_month(uuid,uuid,date)','EXECUTE') as anonymous_rpc_blocked;
commit;
