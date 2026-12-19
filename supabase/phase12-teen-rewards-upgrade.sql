-- Forward-only Teen self-read. Apply after the installed Parent Rewards upgrade.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required';end if;
 if to_regclass('public.parent_reward_states') is null
 or to_regprocedure('petal_private.parent_reward_catalogue()') is null
 or to_regprocedure('petal_private.require_identity(boolean)') is null
 or to_regprocedure('public.get_parent_rewards(uuid,uuid)') is null
 or to_regprocedure('public.set_parent_privilege(uuid,uuid,text,boolean,integer,text,uuid)') is null
 then raise exception 'Installed Parent Rewards upgrade required';end if;
 if (select count(*) from petal_private.parent_reward_catalogue())<>13 then raise exception 'Expected thirteen privileges';end if;
 if to_regprocedure('public.get_teen_rewards()') is not null then raise exception 'Teen rewards already installed';end if;
end$$;
-- Snapshot existing permissions and policies; this upgrade must not change them.
create temporary table teen_rewards_permission_snapshot on commit drop as
 select 'function'::text as kind,p.oid::text as id,jsonb_build_object('acl',p.proacl,'definition',pg_get_functiondef(p.oid)) as state
 from pg_proc p join pg_namespace n on n.oid=p.pronamespace
 where n.nspname in ('public','petal_private') and p.proname in ('get_parent_rewards','apply_parent_daily_rewards','set_parent_privilege','require_reward_parent','parent_reward_catalogue')
 union all select 'table',c.oid::text,jsonb_build_object('acl',c.relacl,'rls',c.relrowsecurity,'forced',c.relforcerowsecurity)
 from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and c.relname in ('parent_reward_states','parent_reward_history','parent_reward_applications')
 union all select 'policy',p.oid::text,to_jsonb(p) from pg_policy p where p.polrelid in ('public.parent_reward_states'::regclass,'public.parent_reward_history'::regclass,'public.parent_reward_applications'::regclass);
create function public.get_teen_rewards() returns jsonb
language plpgsql stable security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(false);m public.memberships%rowtype;s public.parent_reward_states%rowtype;
begin
 select x.* into strict m from public.memberships x
 join public.family_actors a on a.family_id=x.family_id and a.id=x.actor_id and a.role=x.role
 join public.families f on f.id=x.family_id
 where x.user_id=u and x.active and x.revoked_at is null and x.role='teen';
 select * into s from public.parent_reward_states where family_id=m.family_id and teen_id=m.actor_id;
 return jsonb_build_object('family_id',m.family_id,'teen_id',m.actor_id,
 'privileges',(select jsonb_agg(jsonb_build_object('key',c.key,'title',c.title,'position',c.sort_order,'active',c.key=any(coalesce(s.active_keys,'{}'))) order by c.sort_order) from petal_private.parent_reward_catalogue() c),
 'skincare_active',coalesce(s.skincare_active,false));
exception when no_data_found or too_many_rows then
 raise exception 'active_teen_required' using errcode='42501';
end$$;
revoke all on function public.get_teen_rewards() from public,anon,authenticated,service_role;
grant execute on function public.get_teen_rewards() to authenticated;
do $$declare unchanged boolean;begin
 select bool_and(case s.kind
 when 'function' then s.state=(select jsonb_build_object('acl',p.proacl,'definition',pg_get_functiondef(p.oid)) from pg_proc p where p.oid=s.id::oid)
 when 'table' then s.state=(select jsonb_build_object('acl',c.relacl,'rls',c.relrowsecurity,'forced',c.relforcerowsecurity) from pg_class c where c.oid=s.id::oid)
 when 'policy' then s.state=(select to_jsonb(p) from pg_policy p where p.oid=s.id::oid) end) into unchanged from teen_rewards_permission_snapshot s;
 if unchanged is distinct from true then raise exception 'Parent permissions changed';end if;
 if has_function_privilege('anon','public.get_teen_rewards()','execute') then raise exception 'Anonymous role must be blocked';end if;
end$$;
-- Readiness booleans only. Anonymous Auth users with active Teen bindings use authenticated.
select to_regprocedure('public.get_teen_rewards()') is not null as teen_read_rpc_installed,
 true as parent_write_permissions_unchanged,
 not has_function_privilege('anon','public.get_teen_rewards()','execute') as anonymous_read_blocked;
commit;
