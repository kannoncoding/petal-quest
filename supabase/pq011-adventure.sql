begin;
set local lock_timeout='5s';
create table petal_private.adventure_launch (
 singleton boolean primary key default true check(singleton),
 started_at timestamptz not null default now(), started_on date not null default ((now() at time zone 'America/Costa_Rica')::date)
);
insert into petal_private.adventure_launch default values;
create table petal_private.adventure_rewards (
 family_id uuid not null, teen_id uuid not null, level integer not null check(level between 1 and 50),
 earned_on date not null, coins int not null check(coins>0), badge text, benefit text,
 delivered_by uuid, delivered_at timestamptz,
 primary key(family_id,teen_id,level),
 foreign key(family_id,teen_id) references public.family_actors(family_id,id)
);
alter table petal_private.adventure_launch enable row level security;
alter table petal_private.adventure_rewards enable row level security;
revoke all on petal_private.adventure_launch,petal_private.adventure_rewards from public,anon,authenticated,service_role;

create function petal_private.adventure_goal(n int) returns int[] language plpgsql immutable set search_path='' as $$
declare days int:=2+(n-3)/4+case when n>=47 then 1 else 0 end;
begin
 if n=1 then return array[3,0,0,0];end if;
 if n=2 then return array[0,1,0,0];end if;
 if n=3 then return array[3,1,3,0];end if;
 return array[3*days,days,days*least(5,2+n/12),case when n%5=0 then days else days/2 end];
end $$;

create function petal_private.adventure_days(f uuid,t uuid)
returns table(d date,score int,good int,failed int,own int,extras int,sealed boolean)
language sql stable security definer set search_path='' as $$
 select r.local_date,a.protected_score,
 count(*) filter(where x.attitude and x.outcome='approved')::int,
 count(*) filter(where x.attitude and x.outcome='rejected')::int,
 count(*) filter(where x.submitted and x.outcome='approved')::int,
 count(*) filter(where x.optional and x.outcome='approved')::int,
 now()>=r.effective_seal_at
 from public.day_results r
 join lateral (select v.protected_score from public.daily_accounting v
  where v.family_id=f and v.teen_id=t and v.local_date=r.local_date order by v.revision desc limit 1) a on true
 left join lateral (
  select def.catalogue_key in ('duty-we-001','duty-we-005','duty-we-014','duty-wd-001','duty-wd-004','duty-wd-014') attitude,
    coalesce(c.outcome,s.status,'open') outcome,s.id is not null submitted,o.points_snapshot<5 optional
  from public.task_occurrences o join public.task_definitions def on def.id=o.definition_id and def.family_id=f
  left join public.submissions s on s.occurrence_id=o.id and s.family_id=f and s.teen_id=t
  left join lateral (select z.outcome from public.occurrence_corrections z where z.occurrence_id=o.id order by z.created_at desc,z.id desc limit 1) c on true
  where o.family_id=f and o.teen_id=t and o.local_date=r.local_date
 ) x on true
 where r.family_id=f and r.teen_id=t and r.first_published_at is not null
 and r.local_date between (select started_on from petal_private.adventure_launch) and (now() at time zone 'America/Costa_Rica')::date
 and r.first_published_at >= (select started_at from petal_private.adventure_launch)
 group by r.local_date,a.protected_score,r.effective_seal_at order by r.local_date
$$;

create function petal_private.adventure_prize(n int) returns jsonb language sql immutable set search_path='' as $$
 select jsonb_build_object('coins',25+case when n%5=0 then 100 else 0 end+case when n%10=0 then 250 else 0 end,
 'badge',case when n%5=0 then (array['Rose','Crystal','Moon','Star','Lotus','Crown','Wings','Flame','Aurora','Eternal']) [n/5] end,
 'benefit',case n when 5 then 'Choose a family dinner' when 10 then '30 extra minutes of entertainment'
 when 15 then 'Choose a family movie' when 20 then 'Dessert outing' when 25 then 'Special day with a parent'
 when 30 then 'Hikari Shop treat' when 35 then 'Choose a family activity' when 40 then 'Special purchase'
 when 45 then 'Choose a weekend outing' when 50 then 'Legendary family reward' end)
$$;

create function public.get_adventure_levels(p_family_id uuid,p_teen_id uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare
 f uuid:=p_family_id; t uuid:=p_teen_id; n int:=0; peak int:=0; prev int; loss int; i int;
 row_day record; progress int[]:=array[0,0,0,0]; goal int[]; prize jsonb;
 history jsonb:='[]'; quests jsonb:='[]'; rewards jsonb; settled boolean:=true;
 labels text[]:=array['Approved attitude checks','Days with 90+ points','Your own approved submissions','Approved optional quests'];
begin
 perform petal_private.require_identity(false);
 if not petal_private.can_read_teen(f,t) or not exists(select 1 from public.memberships m where m.family_id=f and m.actor_id=t and m.role='teen' and m.active) then
  raise exception 'family_access_required' using errcode='42501';end if;
 if petal_private.is_member(f,'parent') then perform petal_private.require_reward_parent(f,t);end if;
 perform pg_advisory_xact_lock(hashtextextended(t::text,301));
 for row_day in select * from petal_private.adventure_days(f,t) order by d loop
  prev:=n;
  settled:=settled and row_day.sealed;
  loss:=least(5,row_day.failed+case when row_day.score<60 then 4 when row_day.score<75 then 3 when row_day.score<85 then 2 when row_day.score<90 then 1 else 0 end);
  if loss>0 then
   n:=greatest(0,n-loss);
   progress:=array[0,0,0,0];
  elsif n<50 then
   goal:=petal_private.adventure_goal(n+1);
   progress:=array[case when n=0 then row_day.good else progress[1]+row_day.good end,
    progress[2]+1,progress[3]+row_day.own,progress[4]+row_day.extras];
   if progress[1]>=goal[1] and progress[2]>=goal[2] and progress[3]>=goal[3] and progress[4]>=goal[4] then
    n:=n+1;peak:=greatest(peak,n);progress:=array[0,0,0,0];
    if settled then
     prize:=petal_private.adventure_prize(n);
     insert into petal_private.adventure_rewards(family_id,teen_id,level,earned_on,coins,badge,benefit)
      values(f,t,n,row_day.d,(prize->>'coins')::int,prize->>'badge',prize->>'benefit') on conflict do nothing;
     if found then
      insert into public.wallet_events(family_id,teen_id,source_key,earned_xp_delta,coin_delta)
       values(f,t,'adventure:'||f||':'||t||':'||n,0,(prize->>'coins')::int);
     end if;
    end if;
   end if;
  end if;
  history:=history||jsonb_build_array(jsonb_build_object('date',row_day.d,'before',prev,'after',n,'score',row_day.score,'failed',row_day.failed));
 end loop;
 if n<50 then
  goal:=petal_private.adventure_goal(n+1);
  if n=0 then labels[1]:='All 3 attitude checks approved in one day';progress[1]:=0;end if;
  for i in 1..4 loop
   if goal[i]>0 then quests:=quests||jsonb_build_array(jsonb_build_object('label',labels[i],'current',least(goal[i],progress[i]),'target',goal[i]));end if;
  end loop;
 end if;
 prize:=case when n<50 and n>=peak then petal_private.adventure_prize(n+1) else '{}'::jsonb end;
 select coalesce(jsonb_agg(jsonb_build_object('level',r.level,'coins',r.coins,'badge',r.badge,'benefit',r.benefit,'delivered',r.delivered_at is not null) order by r.level),'[]') into rewards
 from petal_private.adventure_rewards r where r.family_id=f and r.teen_id=t;
 return jsonb_build_object('family_id',f,'teen_id',t,'level',n,'best',peak,'started_on',(select started_on from petal_private.adventure_launch),
 'rank',(array['Apprentice','Rising Warrior','Guardian','Petal Knight','Crystal Knight','Celestial Warrior','Warrior Princess','Divine Princess','Holy Flame Princess','Legendary Princess','Eternal Queen'])[1+n/5],
 'next_level',case when n<50 then n+1 end,'quests',quests,'next_coins',coalesce((prize->>'coins')::int,0),
 'next_badge',prize->>'badge','next_benefit',prize->>'benefit','history',history,'rewards',rewards);
end $$;

create function public.deliver_adventure_benefit(p_family_id uuid,p_teen_id uuid,p_level int) returns jsonb
language plpgsql security definer set search_path='' as $$
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 update petal_private.adventure_rewards set delivered_by=auth.uid(),delivered_at=clock_timestamp()
 where family_id=p_family_id and teen_id=p_teen_id and level=p_level and benefit is not null and delivered_at is null;
 if not exists(select 1 from petal_private.adventure_rewards where family_id=p_family_id and teen_id=p_teen_id and level=p_level and delivered_at is not null) then raise exception 'benefit_unavailable';end if;
 return jsonb_build_object('delivered',true);
end $$;
revoke execute on function petal_private.adventure_goal(int),petal_private.adventure_prize(int),petal_private.adventure_days(uuid,uuid) from public,anon,authenticated,service_role;
revoke execute on function public.get_adventure_levels(uuid,uuid),public.deliver_adventure_benefit(uuid,uuid,int) from public,anon,service_role;
grant execute on function public.get_adventure_levels(uuid,uuid),public.deliver_adventure_benefit(uuid,uuid,int) to authenticated;
notify pgrst,'reload schema';
select to_regprocedure('public.get_adventure_levels(uuid,uuid)') is not null levels_ready,
 not has_function_privilege('anon','public.get_adventure_levels(uuid,uuid)','execute') anonymous_blocked,
 not has_table_privilege('authenticated','petal_private.adventure_rewards','update') rewards_private,
 (select started_on from petal_private.adventure_launch) started_on;
commit;
