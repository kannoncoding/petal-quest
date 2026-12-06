-- PQ004 / development. Apply after Phase 12. New earned coins use 82% of XP.
-- A published day keeps its original rate through all revisions.
begin;

create function petal_private.coins_from_xp(p_xp integer,p_percent integer)
returns integer language sql immutable strict set search_path='' as $$
 select round(p_xp::numeric*p_percent/100)::integer;
$$;

create function petal_private.day_coin_percent(p_family_id uuid,p_teen_id uuid,p_date date)
returns integer language sql stable set search_path='' as $$
 select coalesce((
  select coalesce((a.rule_snapshot->>'coin_percent')::integer,100)
  from public.daily_accounting a
  where a.family_id=p_family_id and a.teen_id=p_teen_id and a.local_date=p_date
  order by a.revision desc limit 1
 ),82);
$$;

revoke execute on function petal_private.coins_from_xp(integer,integer),
 petal_private.day_coin_percent(uuid,uuid,date) from public,anon,authenticated;

create or replace function petal_private.day_state(p_family_id uuid,p_teen_id uuid,p_date date) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare actual integer;virtual integer;converted integer;ded integer;protected integer;earned integer;provenance boolean;
begin
 select coalesce(sum(case when coalesce(c.outcome,case when dc.id is not null then 'approved' end)='approved' then o.points_snapshot else 0 end),0),
 coalesce(sum(case when c.outcome='excused' then o.points_snapshot else 0 end),0),
 coalesce(sum(case when c.outcome='excused' and b.status='approved' then least(o.points_snapshot,b.points_snapshot) else 0 end),0),coalesce(bool_or(b.status='approved'),false)
 into actual,virtual,converted,provenance from public.task_occurrences o
 left join public.submissions s on s.occurrence_id=o.id left join public.decisions dc on dc.submission_id=s.id
 left join lateral(select outcome from public.occurrence_corrections where occurrence_id=o.id order by created_at desc,id desc limit 1) c on true
 left join public.bonus_activities b on b.occurrence_id=o.id where o.family_id=p_family_id and o.teen_id=p_teen_id and o.local_date=p_date;
 select coalesce(sum(e.points),0) into ded from public.deduction_entries e where e.family_id=p_family_id and e.teen_id=p_teen_id and e.local_date=p_date and not exists(select 1 from public.deduction_reversals where entry_id=e.id);
 actual:=greatest(0,actual+converted-ded);virtual:=virtual-converted;protected:=greatest(0,actual+least(virtual,greatest(0,100-actual)));
 -- Deductions consume actual first, then any remaining virtual protection, exactly once.
 select greatest(0,coalesce(sum(case when coalesce(c.outcome,case when dc.id is not null then 'approved' end) in ('approved','excused') then o.points_snapshot else 0 end),0)-ded) into protected
 from public.task_occurrences o left join public.submissions s on s.occurrence_id=o.id left join public.decisions dc on dc.submission_id=s.id left join lateral(select outcome from public.occurrence_corrections where occurrence_id=o.id order by created_at desc,id desc limit 1) c on true where o.family_id=p_family_id and o.teen_id=p_teen_id and o.local_date=p_date;
 virtual:=greatest(0,protected-actual);earned:=case when actual<85 then 0 when actual=100 and not provenance then 200 else actual end;
 return jsonb_build_object('actual_score',actual,'virtual_remaining',virtual,'protected_score',protected,'converted_points',converted,'conversion_history',provenance,'earned_xp',earned,'coins_earned',petal_private.coins_from_xp(earned,petal_private.day_coin_percent(p_family_id,p_teen_id,p_date)),'deduction_points',ded);
end $$;

create or replace function petal_private.recompute_day(p_family_id uuid,p_teen_id uuid,p_date date,p_source uuid) returns jsonb language plpgsql security definer set search_path='' as $$
declare state jsonb;a public.daily_accounting%rowtype;n integer;delta integer;coin_percent integer;coin_delta integer;
begin
 if clock_timestamp()>=petal_private.day_deadline(p_family_id,p_teen_id,p_date) then raise exception 'day_sealed';end if;
 state:=petal_private.day_state(p_family_id,p_teen_id,p_date);
 insert into petal_private.day_edit_versions(family_id,teen_id,local_date,version) values(p_family_id,p_teen_id,p_date,1) on conflict(family_id,teen_id,local_date) do update set version=petal_private.day_edit_versions.version+1 returning version into n;
 if not exists(select 1 from public.day_results where family_id=p_family_id and teen_id=p_teen_id and local_date=p_date) then return state||jsonb_build_object('edit_revision',n,'revision',null,'status','pending');end if;
 select * into a from public.daily_accounting where family_id=p_family_id and teen_id=p_teen_id and local_date=p_date order by revision desc limit 1;
 coin_percent:=coalesce((a.rule_snapshot->>'coin_percent')::integer,case when a.revision is null then 82 else 100 end);
 delta:=(state->>'earned_xp')::integer-coalesce(a.earned_xp,0);
 coin_delta:=(state->>'coins_earned')::integer-petal_private.coins_from_xp(coalesce(a.earned_xp,0),coin_percent);
 insert into public.daily_accounting(family_id,teen_id,local_date,revision,actual_score,virtual_remaining,protected_score,converted_points,conversion_history,earned_xp,rule_snapshot)
 values(p_family_id,p_teen_id,p_date,n,(state->>'actual_score')::integer,(state->>'virtual_remaining')::integer,(state->>'protected_score')::integer,(state->>'converted_points')::integer,(state->>'conversion_history')::boolean,(state->>'earned_xp')::integer,jsonb_build_object('version','phase9-owner-confirmed-v1','source_id',p_source,'deductions',state->'deduction_points','coin_percent',coin_percent));
 insert into public.wallet_events(family_id,teen_id,source_key,local_date,earned_xp_delta,coin_delta) values(p_family_id,p_teen_id,'day:'||p_teen_id||':'||p_date||':'||n,p_date,delta,coin_delta);
 return state||jsonb_build_object('edit_revision',n,'revision',n,'status','finalized');
end $$;

create or replace function petal_private.phase9_history(p_dashboard jsonb,p_from date,p_to date) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare f uuid:=(p_dashboard->>'family_id')::uuid;t uuid:=(p_dashboard->>'teen_id')::uuid;answer jsonb;coins bigint;
begin
 select coalesce(sum(coin_delta),0) into coins from public.wallet_events where family_id=f and teen_id=t;
 answer:=p_dashboard||jsonb_build_object(
 'occurrence_corrections',(select coalesce(jsonb_agg(to_jsonb(x) order by created_at,id),'[]') from public.occurrence_corrections x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'deduction_reversals',(select coalesce(jsonb_agg(to_jsonb(x) order by created_at,id),'[]') from public.deduction_reversals x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'bonus_activities',(select coalesce(jsonb_agg(to_jsonb(x) order by created_at,id),'[]') from public.bonus_activities x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'bonus_reviews',(select coalesce(jsonb_agg(to_jsonb(x) order by created_at,id),'[]') from public.bonus_reviews x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'appeal_resolutions',(select coalesce(jsonb_agg(to_jsonb(x) order by created_at,id),'[]') from public.appeal_resolutions x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'reflection_notes',(select coalesce(jsonb_agg(to_jsonb(x) order by local_date),'[]') from public.reflection_notes x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'reflection_note_history',(select coalesce(jsonb_agg(to_jsonb(x) order by updated_at,id),'[]') from public.reflection_note_history x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'readiness',coalesce(p_dashboard->'readiness','{}')||jsonb_build_object('excuses_and_conversion','parent_offer_teen_submission_parent_review_before_seal','negative_corrections','debt_allowed_spending_blocked_until_repaid','appeals','parent_resolution_before_seal','historical_generation','immutable_effective_day_task_manifest_required'),
 'balance',coalesce(p_dashboard->'balance','{}')||jsonb_build_object('available_coins',coins,'coin_debt',greatest(0,-coins),'spending_blocked',coins<0),
 'deductions',(select coalesce(jsonb_agg(to_jsonb(x)||jsonb_build_object('reversed',exists(select 1 from public.deduction_reversals where entry_id=x.id)) order by created_at,id),'[]') from public.deduction_entries x where family_id=f and teen_id=t and local_date between p_from and p_to),
 'tasks',(select coalesce(jsonb_agg(x||jsonb_build_object('status',coalesce((select outcome from public.occurrence_corrections where occurrence_id=(x->>'id')::uuid order by created_at desc,id desc limit 1),x->>'status')) order by x->>'local_date',x->>'id'),'[]') from jsonb_array_elements(p_dashboard->'tasks') x),
 'day_summaries',(select coalesce(jsonb_agg(x||jsonb_build_object('edit_revision',petal_private.current_day_revision(f,t,(x->>'local_date')::date),'preview',petal_private.day_state(f,t,(x->>'local_date')::date),'coins_earned',petal_private.coins_from_xp((x->>'earned_xp')::integer,petal_private.day_coin_percent(f,t,(x->>'local_date')::date))) order by x->>'local_date'),'[]') from jsonb_array_elements(p_dashboard->'day_summaries') x));
 return answer;
end $$;

create or replace function petal_private.review_extra_outcome(p_outcome_request_id uuid,p_outcome text,p_note text,p_request_id uuid,p_cash_amount integer default null) returns jsonb language plpgsql security definer set search_path='' as $$
declare u uuid:=petal_private.require_identity(true);r public.extra_outcome_requests%rowtype;answer jsonb;award integer:=0;a public.parent_actions%rowtype;
begin
 select * into r from public.extra_outcome_requests where id=p_outcome_request_id;
 if not found then raise exception 'parent_required' using errcode='42501';end if;
 perform 1 from public.families where id=r.family_id for update;
 if not petal_private.is_member(r.family_id,'parent') then raise exception 'parent_required' using errcode='42501';end if;
 answer:=petal_private.begin_request(p_request_id,'review_extra_outcome',jsonb_build_object('id',p_outcome_request_id,'outcome',p_outcome,'note',coalesce(p_note,''),'cash_amount',p_cash_amount));
 if answer is not null then return answer;end if;
 select * into r from public.extra_outcome_requests where id=p_outcome_request_id for update;
 if p_cash_amount is not null and r.kind<>'cash' then raise exception 'cash_request_required';end if;
 if p_outcome not in ('confirmed','declined') or p_outcome is null then raise exception 'invalid_outcome';end if;
 select * into a from public.parent_actions where source_kind='extra_outcome' and source_id=r.id;
 if found then
 if a.outcome<>p_outcome then raise exception 'outcome_already_resolved';end if;
 answer:=to_jsonb(a);
 else
 if r.status<>'requested' then raise exception 'outcome_already_resolved';end if;
 if r.kind='cash' and p_outcome='confirmed' and (p_cash_amount is null or p_cash_amount<0 or length(trim(coalesce(p_note,'')))=0) then raise exception 'explicit_cash_amount_and_reason_required';end if;
 if p_outcome='confirmed' and r.kind='achievement' then
 award:=(r.catalogue_snapshot->>'xp')::integer;
 if award is null or award<=0 then raise exception 'saved_achievement_xp_required';end if;
 -- Explicit parent confirmation identifies this qualifying accomplishment request.
 insert into public.wallet_events(family_id,teen_id,source_key,earned_xp_delta,coin_delta) values(r.family_id,r.teen_id,'achievement:'||r.id,award,petal_private.coins_from_xp(award,82));
 end if;
 insert into public.parent_actions(family_id,teen_id,source_kind,source_id,outcome,note,snapshot,parent_user_id) values(r.family_id,r.teen_id,'extra_outcome',r.id,p_outcome,coalesce(p_note,''),r.catalogue_snapshot||jsonb_build_object('awarded_xp',award,'cash_payment_automatic',false,'cash_amount',p_cash_amount),u) returning * into a;
 update public.extra_outcome_requests set status=p_outcome where id=r.id;answer:=to_jsonb(a);
 end if;
 answer:=answer||jsonb_build_object('request_id',p_request_id);update petal_private.idempotency set result=answer where user_id=u and request_id=p_request_id;return answer;
end $$;

commit;
