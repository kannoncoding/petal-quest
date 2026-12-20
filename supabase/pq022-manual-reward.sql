begin;
create table petal_private.manual_redemptions (
 request_id uuid primary key, family_id uuid not null, teen_id uuid not null,
 actor uuid not null, amount integer not null check(amount>0), balance_before bigint not null check(balance_before>=amount),
 decision_note text not null check(length(decision_note)<=2000), created_at timestamptz not null default clock_timestamp(),
 foreign key(family_id,teen_id) references public.family_actors(family_id,id)
);
alter table petal_private.manual_redemptions enable row level security;
revoke all on petal_private.manual_redemptions from public,anon,authenticated,service_role;

create function public.redeem_manual_reward(p_family_id uuid,p_teen_id uuid,p_amount integer,p_expected_balance bigint,p_note text,p_request_id uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare old_row petal_private.manual_redemptions%rowtype; balance bigint;
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 perform 1 from public.families where id=p_family_id for update;
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 if p_request_id is null or p_amount is null or p_amount<=0 or p_expected_balance is null then raise exception 'invalid_redemption';end if;
 select * into old_row from petal_private.manual_redemptions where request_id=p_request_id;
 if found then
  if (old_row.family_id,old_row.teen_id,old_row.actor,old_row.amount,old_row.balance_before,old_row.decision_note)
    is distinct from (p_family_id,p_teen_id,auth.uid(),p_amount,p_expected_balance,trim(coalesce(p_note,''))) then raise exception 'request_conflict';end if;
 else
  if (petal_private.coin_freeze(p_family_id,p_teen_id)->>'frozen')::boolean is not false then raise exception 'attitude_coin_freeze';end if;
  select coalesce(sum(coin_delta),0) into balance from public.wallet_events where family_id=p_family_id and teen_id=p_teen_id;
  if balance<>p_expected_balance then raise exception 'stale_balance';end if;
  if balance<p_amount then raise exception 'insufficient_coins';end if;
  insert into petal_private.manual_redemptions(request_id,family_id,teen_id,actor,amount,balance_before,decision_note)
   values(p_request_id,p_family_id,p_teen_id,auth.uid(),p_amount,balance,trim(coalesce(p_note,'')));
  insert into public.wallet_events(family_id,teen_id,source_key,earned_xp_delta,coin_delta)
   values(p_family_id,p_teen_id,'manual-reward:'||p_request_id,0,-p_amount);
 end if;
 return jsonb_build_object('request_id',p_request_id,'status','redeemed','balance_after',p_expected_balance-p_amount);
end $$;

alter function public.get_parent_rewards(uuid,uuid) rename to parent_rewards_before_pq022;
create function public.get_parent_rewards(p_family_id uuid,p_teen_id uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare r jsonb:=public.parent_rewards_before_pq022(p_family_id,p_teen_id);
begin
 perform petal_private.require_reward_parent(p_family_id,p_teen_id);
 return r||jsonb_build_object('manual_rewards',coalesce((select jsonb_agg(jsonb_build_object(
 'date',(created_at at time zone 'America/Costa_Rica')::date,'amount',amount,'note',decision_note) order by created_at desc)
 from petal_private.manual_redemptions where family_id=p_family_id and teen_id=p_teen_id),'[]'::jsonb));
end $$;
revoke execute on function public.parent_rewards_before_pq022(uuid,uuid) from public,anon,authenticated,service_role;
revoke execute on function public.get_parent_rewards(uuid,uuid),public.redeem_manual_reward(uuid,uuid,integer,bigint,text,uuid) from public,anon,service_role;
grant execute on function public.get_parent_rewards(uuid,uuid),public.redeem_manual_reward(uuid,uuid,integer,bigint,text,uuid) to authenticated;
notify pgrst,'reload schema';
select has_function_privilege('authenticated','public.redeem_manual_reward(uuid,uuid,integer,bigint,text,uuid)','execute') as redemption_ready,
not has_function_privilege('anon','public.redeem_manual_reward(uuid,uuid,integer,bigint,text,uuid)','execute') as anonymous_blocked,
not has_table_privilege('authenticated','petal_private.manual_redemptions','select') as history_private;
commit;
