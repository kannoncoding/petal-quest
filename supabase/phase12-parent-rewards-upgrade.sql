-- Forward-only Phase12 Parent Rewards. Existing accounting and legacy catalogues remain untouched.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regclass('public.daily_accounting') is null then raise exception 'Phase12 prerequisites required';end if;
end$$;
create table public.parent_reward_states(
 family_id uuid not null,teen_id uuid not null,version integer not null default 0 check(version>=0),
 active_keys text[] not null default '{}',skincare_active boolean not null default false,
 primary key(family_id,teen_id),foreign key(family_id,teen_id) references public.family_actors(family_id,id)
);
create table public.parent_reward_applications(
 family_id uuid not null,teen_id uuid not null,local_date date not null,revision integer not null,
 protected_score integer not null,restore_key text,loss_keys text[] not null,cash_colones integer not null,
 actor_id uuid not null references auth.users(id),request_id uuid not null,reason text,
 created_at timestamptz not null default clock_timestamp(),primary key(family_id,teen_id,local_date),
 foreign key(family_id,teen_id) references public.family_actors(family_id,id)
);
create table public.parent_reward_history(
 id uuid primary key default gen_random_uuid(),family_id uuid not null,teen_id uuid not null,
 actor_id uuid not null references auth.users(id),request_id uuid not null,action text not null,
 before_state jsonb not null,after_state jsonb not null,reason text,local_date date,
 created_at timestamptz not null default clock_timestamp(),unique(actor_id,request_id),
 foreign key(family_id,teen_id) references public.family_actors(family_id,id)
);
create function petal_private.parent_reward_catalogue() returns table(key text,title text,sort_order integer)
language sql immutable set search_path='' as $$values
 ('whatsapp','Whatsapp +15m',1),('camera_gallery','Camera + Gallery',2),('walkman','Walkman',3),('anbernic','Anbernic',4),
 ('pokemon_go','Pokemon Go',5),('chess_com','Chess.com',6),('pokemon_tcg','Pokemon TCG',7),('stumble_guys','Stumble Guys',8),
 ('make_up_stylist','Make Up stylist',9),('meowdoku','Meowdoku',10),('youtube_music','Youtube Music',11),('youtube','Youtube',12),('tv_30mins','TV 30mins',13)$$;
create function petal_private.require_reward_parent(f uuid,t uuid) returns void language plpgsql security definer set search_path='' as $$begin
 perform petal_private.require_identity(true);
 if not petal_private.is_member(f,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 if not exists(select 1 from public.family_actors a join public.memberships m on m.family_id=a.family_id and m.actor_id=a.id where a.family_id=f and a.id=t and a.role='teen' and m.role='teen' and m.active) then raise exception 'active_teen_required' using errcode='42501';end if;
end$$;
create function public.get_parent_rewards(p_family_id uuid,p_teen_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare s public.parent_reward_states%rowtype;a public.daily_accounting%rowtype;ap public.parent_reward_applications%rowtype;
 d date:=(clock_timestamp() at time zone 'America/Costa_Rica')::date-1;n integer;published timestamptz;sealed timestamptz;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 select * into s from public.parent_reward_states where family_id=p_family_id and teen_id=p_teen_id;
 select * into a from public.daily_accounting where family_id=p_family_id and teen_id=p_teen_id and local_date=d order by revision desc limit 1;
 select first_published_at,effective_seal_at into published,sealed from public.day_results where family_id=p_family_id and teen_id=p_teen_id and local_date=d;
 select * into ap from public.parent_reward_applications where family_id=p_family_id and teen_id=p_teen_id and local_date=d;
 n:=cardinality(coalesce(s.active_keys,'{}'))+case when coalesce(s.skincare_active,false) then 1 else 0 end;
 return jsonb_build_object('family_id',p_family_id,'teen_id',p_teen_id,'manual_rpc_ready',true,'state_version',coalesce(s.version,0),'privileges',(select jsonb_agg(jsonb_build_object('key',c.key,'title',c.title,'position',c.sort_order,'active',c.key=any(coalesce(s.active_keys,'{}'))) order by c.sort_order) from petal_private.parent_reward_catalogue() c),
 'skincare_active',coalesce(s.skincare_active,false),'day',jsonb_build_object('local_date',d,'revision',a.revision,'status',case when published is null then 'pending' when clock_timestamp()>=sealed then 'sealed' else 'finalized' end,
 'protected_score',a.protected_score,'actual_score',a.actual_score,'conversion_history',a.conversion_history,'earned_xp',a.earned_xp,'double_xp',coalesce(a.actual_score=100 and not a.conversion_history and a.earned_xp=200,false),
 'restore_allowance',case when a.protected_score>=90 and cardinality(coalesce(s.active_keys,'{}'))<13 then 1 else 0 end,
 'loss_min',case when a.protected_score<60 then n when a.protected_score<75 then least(n,2) when a.protected_score<85 then least(n,1) else 0 end,
 'loss_max',case when a.protected_score<60 then n when a.protected_score<75 then least(n,3) when a.protected_score<85 then least(n,1) else 0 end,
 'cash_colones',case when a.protected_score>=96 then 500*(a.protected_score-95) else 0 end,'skincare_eligible',coalesce(a.protected_score>=91,false),
 'application_state',case when ap.local_date is not null and ap.revision is distinct from a.revision then 'needs_review' when ap.local_date is not null then 'applied' when a.revision is null or published is null then 'pending' else 'available' end,'application',case when ap.local_date is null then null else to_jsonb(ap) end),
 'applications',(select coalesce(jsonb_agg(to_jsonb(ra) order by ra.local_date desc),'[]') from (select * from public.parent_reward_applications where family_id=p_family_id and teen_id=p_teen_id order by local_date desc limit 90) ra),'history',(select coalesce(jsonb_agg(to_jsonb(h) order by h.created_at desc,h.id),'[]') from public.parent_reward_history h where family_id=p_family_id and teen_id=p_teen_id));
end$$;
create function public.apply_parent_daily_rewards(p_family_id uuid,p_teen_id uuid,p_source_date date,p_expected_version integer,p_expected_revision integer,p_restore_key text,p_loss_keys text[],p_request_id uuid,p_reason text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);s public.parent_reward_states%rowtype;a public.daily_accounting%rowtype;ap public.parent_reward_applications%rowtype;answer jsonb;before_state jsonb;keys text[];loss text[]:=coalesce(p_loss_keys,'{}');n integer;lo integer;hi integer;cash integer;
begin
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 answer:=petal_private.begin_request(p_request_id,'apply_parent_daily_rewards',jsonb_build_object('family',p_family_id,'teen',p_teen_id,'date',p_source_date,'version',p_expected_version,'revision',p_expected_revision,'restore',p_restore_key,'loss',loss,'reason',p_reason));
 if answer is not null then return answer;end if;
 if p_source_date is distinct from (clock_timestamp() at time zone 'America/Costa_Rica')::date-1 or length(coalesce(p_reason,''))>1000 then raise exception 'invalid_reward_day';end if;
 select * into ap from public.parent_reward_applications where family_id=p_family_id and teen_id=p_teen_id and local_date=p_source_date;
 if ap.local_date is not null then
  answer:=public.get_parent_rewards(p_family_id,p_teen_id)||jsonb_build_object('request_id',p_request_id);
  update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;return answer;
 end if;
 select * into a from public.daily_accounting where family_id=p_family_id and teen_id=p_teen_id and local_date=p_source_date order by revision desc limit 1;
 if a.revision is null or not exists(select 1 from public.day_results where family_id=p_family_id and teen_id=p_teen_id and local_date=p_source_date and first_published_at is not null) then raise exception 'published_day_required';end if;
 if p_expected_revision is distinct from a.revision then raise exception 'stale_reward_day';end if;
 insert into public.parent_reward_states(family_id,teen_id) values(p_family_id,p_teen_id) on conflict do nothing;
 select * into s from public.parent_reward_states where family_id=p_family_id and teen_id=p_teen_id for update;
 if p_expected_version is distinct from s.version then raise exception 'stale_reward_state';end if;
 before_state:=to_jsonb(s);keys:=s.active_keys;n:=cardinality(keys)+case when s.skincare_active then 1 else 0 end;
 if cardinality(loss)<>(select count(distinct x) from unnest(loss) x) or exists(select 1 from unnest(loss) x where x is null or not(x=any(keys) or (x='skin-care' and s.skincare_active))) then raise exception 'invalid_loss_selection';end if;
 lo:=case when a.protected_score<60 then n when a.protected_score<75 then least(n,2) when a.protected_score<85 then least(n,1) else 0 end;
 hi:=case when a.protected_score<60 then n when a.protected_score<75 then least(n,3) when a.protected_score<85 then least(n,1) else 0 end;
 -- Lose-all is automatic; selective losses are explicit parent choices.
 if a.protected_score<60 then loss:=keys||case when s.skincare_active then array['skin-care'] else '{}'::text[] end;
 elsif cardinality(loss)<lo or cardinality(loss)>hi then raise exception 'reward_loss_selection_required';end if;
 if a.protected_score>=90 and cardinality(keys)<13 then
  if p_restore_key is null or not exists(select 1 from petal_private.parent_reward_catalogue() c where c.key=p_restore_key) or p_restore_key=any(keys) then raise exception 'reward_restore_selection_required';end if;
  keys:=array_append(keys,p_restore_key);
 elsif p_restore_key is not null then raise exception 'reward_restore_not_available';end if;
 select coalesce(array_agg(k),'{}') into keys from unnest(keys) k where not(k=any(loss));
 s.skincare_active:=case when 'skin-care'=any(loss) then false when a.protected_score>=91 then true else s.skincare_active end;
 update public.parent_reward_states set active_keys=keys,skincare_active=s.skincare_active,version=version+1 where family_id=p_family_id and teen_id=p_teen_id returning * into s;
 cash:=case when a.protected_score>=96 then 500*(a.protected_score-95) else 0 end;
 insert into public.parent_reward_applications values(p_family_id,p_teen_id,p_source_date,a.revision,a.protected_score,p_restore_key,loss,cash,u,p_request_id,nullif(trim(p_reason),''),clock_timestamp());
 insert into public.parent_reward_history(family_id,teen_id,actor_id,request_id,action,before_state,after_state,reason,local_date) values(p_family_id,p_teen_id,u,p_request_id,'daily_apply',before_state,to_jsonb(s),nullif(trim(p_reason),''),p_source_date);
 answer:=public.get_parent_rewards(p_family_id,p_teen_id)||jsonb_build_object('request_id',p_request_id);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;return answer;
end$$;
create function public.set_parent_privilege(p_family_id uuid,p_teen_id uuid,p_privilege_key text,p_active boolean,p_expected_version integer,p_reason text,p_request_id uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);s public.parent_reward_states%rowtype;answer jsonb;before_state jsonb;current_active boolean;
begin
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 answer:=petal_private.begin_request(p_request_id,'set_parent_privilege',jsonb_build_object('family',p_family_id,'teen',p_teen_id,'key',p_privilege_key,'active',p_active,'version',p_expected_version,'reason',p_reason));
 if answer is not null then return answer;end if;
 if p_active is null or p_privilege_key is null or not(p_privilege_key='skin-care' or exists(select 1 from petal_private.parent_reward_catalogue() c where c.key=p_privilege_key)) then raise exception 'invalid_privilege_key';end if;
 if p_reason is null or length(trim(p_reason)) not between 1 and 1000 then raise exception 'privilege_reason_required';end if;
 insert into public.parent_reward_states(family_id,teen_id) values(p_family_id,p_teen_id) on conflict do nothing;
 select * into s from public.parent_reward_states where family_id=p_family_id and teen_id=p_teen_id for update;
 if p_expected_version is distinct from s.version then raise exception 'stale_reward_state';end if;
 current_active:=case when p_privilege_key='skin-care' then s.skincare_active else p_privilege_key=any(s.active_keys) end;
 if current_active is distinct from p_active then
  before_state:=to_jsonb(s);
  if p_privilege_key='skin-care' then s.skincare_active:=p_active;
  elsif p_active then s.active_keys:=array_append(s.active_keys,p_privilege_key);
  else s.active_keys:=array_remove(s.active_keys,p_privilege_key);end if;
  update public.parent_reward_states set active_keys=s.active_keys,skincare_active=s.skincare_active,version=version+1 where family_id=p_family_id and teen_id=p_teen_id returning * into s;
  insert into public.parent_reward_history(family_id,teen_id,actor_id,request_id,action,before_state,after_state,reason)
  values(p_family_id,p_teen_id,u,p_request_id,case when p_active then 'manual_restore' else 'manual_lose' end,before_state,to_jsonb(s),trim(p_reason));
 end if;
 answer:=public.get_parent_rewards(p_family_id,p_teen_id)||jsonb_build_object('request_id',p_request_id);
 update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;
 return answer;
end$$;
revoke execute on function public.set_parent_privilege(uuid,uuid,text,boolean,integer,text,uuid) from public,anon;
grant execute on function public.set_parent_privilege(uuid,uuid,text,boolean,integer,text,uuid) to authenticated;

create function petal_private.reject_reward_audit_mutation() returns trigger language plpgsql set search_path='' as $$begin raise exception 'reward_audit_immutable';end$$;
create trigger immutable_reward_history before update or delete on public.parent_reward_history for each row execute function petal_private.reject_reward_audit_mutation();
create trigger immutable_reward_application before update or delete on public.parent_reward_applications for each row execute function petal_private.reject_reward_audit_mutation();
alter table public.parent_reward_states enable row level security;
alter table public.parent_reward_applications enable row level security;
alter table public.parent_reward_history enable row level security;
revoke all on public.parent_reward_states,public.parent_reward_applications,public.parent_reward_history from public,anon,authenticated;
grant select on public.parent_reward_states,public.parent_reward_applications,public.parent_reward_history to authenticated;
create policy parent_read on public.parent_reward_states for select to authenticated using(petal_private.is_member(family_id,'parent'));
create policy parent_read on public.parent_reward_applications for select to authenticated using(petal_private.is_member(family_id,'parent'));
create policy parent_read on public.parent_reward_history for select to authenticated using(petal_private.is_member(family_id,'parent'));
revoke execute on function petal_private.parent_reward_catalogue(),petal_private.require_reward_parent(uuid,uuid),petal_private.reject_reward_audit_mutation() from public,anon,authenticated;
grant execute on function petal_private.parent_reward_catalogue(),petal_private.require_reward_parent(uuid,uuid),petal_private.reject_reward_audit_mutation() to service_role;
revoke execute on function public.get_parent_rewards(uuid,uuid),public.apply_parent_daily_rewards(uuid,uuid,date,integer,integer,text,text[],uuid,text) from public,anon;
grant execute on function public.get_parent_rewards(uuid,uuid),public.apply_parent_daily_rewards(uuid,uuid,date,integer,integer,text,text[],uuid,text) to authenticated;
commit;
-- Owner verification contains booleans only.
select to_regprocedure('public.get_parent_rewards(uuid,uuid)') is not null as read_rpc_installed,
 to_regprocedure('public.apply_parent_daily_rewards(uuid,uuid,date,integer,integer,text,text[],uuid,text)') is not null as apply_rpc_installed,
 to_regprocedure('public.set_parent_privilege(uuid,uuid,text,boolean,integer,text,uuid)') is not null as manual_rpc_ready,
 not has_function_privilege('anon','public.get_parent_rewards(uuid,uuid)','execute') as anonymous_blocked,
 not has_table_privilege('authenticated','public.parent_reward_history','update') as audit_direct_updates_blocked;
