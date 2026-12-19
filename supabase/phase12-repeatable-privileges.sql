-- Apply after Phase 12 Family Trial repairs
-- Preserve existing applications as historical records
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';

alter table public.parent_reward_applications
 add column grant_minutes integer check (grant_minutes > 0);
alter table public.parent_reward_history
 add column grant_key text,
 add column grant_minutes integer check (grant_minutes > 0),
 add check ((grant_key is null) = (grant_minutes is null));

create function petal_private.repeatable_privilege_minutes(privilege_key text)
returns integer language sql immutable strict set search_path='' as $$
 select case privilege_key
  when 'whatsapp' then 15
  when 'tv_30mins' then 30
  when 'youtube_music' then 30
  when 'youtube' then 15
 end
$$;

create function petal_private.reward_privileges(f uuid,t uuid,active_keys text[])
returns jsonb language sql stable set search_path='' as $$
 select jsonb_agg(
  jsonb_build_object('key',c.key,'title',c.title,'position',c.sort_order,
   'active',c.key=any(coalesce(active_keys,'{}')),
   'repeatable_minutes',petal_private.repeatable_privilege_minutes(c.key),
   'last_granted_for',last_grant.local_date)
  order by c.sort_order)
 from petal_private.parent_reward_catalogue() c
 left join lateral (
  select a.local_date
  from public.parent_reward_applications a
  where a.family_id=f and a.teen_id=t and a.restore_key=c.key and a.grant_minutes is not null
  order by a.local_date desc limit 1
 ) last_grant on true
$$;

create function petal_private.reward_privilege_selectable(privilege_key text,active_keys text[])
returns boolean language sql immutable strict set search_path='' as $$
 select petal_private.repeatable_privilege_minutes(privilege_key) is not null
     or not privilege_key=any(active_keys)
$$;

revoke execute on function petal_private.repeatable_privilege_minutes(text),
 petal_private.reward_privileges(uuid,uuid,text[]),
 petal_private.reward_privilege_selectable(text,text[]) from public,anon,authenticated;

-- Preserve authorization and trial read model wrappers
-- Preserve score rules and request replay logic
-- Guard each transformation against unexpected SQL
do $upgrade$
declare
 sig text;
 source text;
 old_rows text:=$rows$(select jsonb_agg(jsonb_build_object('key',c.key,'title',c.title,'position',c.sort_order,'active',c.key=any(coalesce(s.active_keys,'{}'))) order by c.sort_order) from petal_private.parent_reward_catalogue() c)$rows$;
 old_capacity text:='cardinality(coalesce(s.active_keys,''{}''))<(select count(*) from petal_private.parent_reward_catalogue())';
 old_apply_capacity text:='cardinality(keys)<(select count(*) from petal_private.parent_reward_catalogue())';
 old_apply_choice text:='or p_restore_key=any(keys)';
 old_append text:='keys:=array_append(keys,p_restore_key);';
 old_application text:=$application$insert into public.parent_reward_applications values(p_family_id,p_teen_id,p_source_date,a.revision,a.protected_score,p_restore_key,loss,cash,u,p_request_id,nullif(trim(p_reason),''),clock_timestamp());$application$;
 old_history text:=$history$insert into public.parent_reward_history(family_id,teen_id,actor_id,request_id,action,before_state,after_state,reason,local_date) values(p_family_id,p_teen_id,u,p_request_id,'daily_apply',before_state,to_jsonb(s),nullif(trim(p_reason),''),p_source_date);$history$;
begin
 sig:='public.get_parent_rewards_before_family_trial(uuid,uuid)';
 source:=pg_get_functiondef(sig::regprocedure);
 if strpos(source,old_rows)=0 or strpos(source,old_capacity)=0 then raise exception 'Expected Parent reward read model missing'; end if;
 source:=replace(source,old_rows,'petal_private.reward_privileges(p_family_id,p_teen_id,s.active_keys)');
 source:=replace(source,old_capacity,$capacity$exists(select 1 from petal_private.parent_reward_catalogue() c where petal_private.reward_privilege_selectable(c.key,coalesce(s.active_keys,'{}')))$capacity$);
 execute source;

 sig:='public.get_teen_rewards_before_family_trial()';
 source:=pg_get_functiondef(sig::regprocedure);
 if strpos(source,old_rows)=0 then raise exception 'Expected Teen reward read model missing'; end if;
 execute replace(source,old_rows,'petal_private.reward_privileges(m.family_id,m.actor_id,s.active_keys)');

 sig:='public.apply_parent_daily_rewards(uuid,uuid,date,integer,integer,text,text[],uuid,text)';
 source:=pg_get_functiondef(sig::regprocedure);
 if strpos(source,old_apply_capacity)=0 or strpos(source,old_apply_choice)=0 or
    strpos(source,old_append)=0 or strpos(source,old_application)=0 or strpos(source,old_history)=0 or
    strpos(source,'cash integer;')=0 then raise exception 'Expected daily reward implementation missing'; end if;
 source:=replace(source,'cash integer;','cash integer; timed_minutes integer;');
 source:=replace(source,old_apply_capacity,'exists(select 1 from petal_private.parent_reward_catalogue() c where petal_private.reward_privilege_selectable(c.key,keys))');
 source:=replace(source,old_apply_choice,'or not petal_private.reward_privilege_selectable(p_restore_key,keys)');
 source:=replace(source,old_append,$append$timed_minutes:=petal_private.repeatable_privilege_minutes(p_restore_key);
  if not p_restore_key=any(keys) then keys:=array_append(keys,p_restore_key); end if;$append$);
 source:=replace(source,old_application,$application$insert into public.parent_reward_applications(
  family_id,teen_id,local_date,revision,protected_score,restore_key,loss_keys,cash_colones,actor_id,request_id,reason,grant_minutes
 ) values(p_family_id,p_teen_id,p_source_date,a.revision,a.protected_score,p_restore_key,loss,cash,u,p_request_id,nullif(trim(p_reason),''),timed_minutes);$application$);
 source:=replace(source,old_history,$history$insert into public.parent_reward_history(
  family_id,teen_id,actor_id,request_id,action,before_state,after_state,reason,local_date,grant_key,grant_minutes
 ) values(p_family_id,p_teen_id,u,p_request_id,'daily_apply',before_state,to_jsonb(s),nullif(trim(p_reason),''),p_source_date,
  case when timed_minutes is not null then p_restore_key end,timed_minutes);$history$);
 execute source;
end
$upgrade$;

notify pgrst,'reload schema';
commit;
