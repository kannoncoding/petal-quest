-- Owner forward upgrade. Catalogue only: existing requests retain their snapshots.
-- Warrior Girl uses the existing explicit parent-confirmation workflow; no automatic streak award.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
do $$
declare c jsonb; a jsonb; updated jsonb; expected jsonb;
 warrior constant jsonb := '{"id":"achievement-007","title":"Warrior Girl","xp":200,"sourceCondition":"2 weeks good behavior consistency","preciseAwardCondition":"pending specification"}'::jsonb;
begin
 if current_user in ('anon','authenticated') then raise exception 'Owner SQL Editor required'; end if;
 if to_regclass('petal_private.phase8_catalogue') is null then raise exception 'Phase8 catalogue required'; end if;
 select catalogue into strict c from petal_private.phase8_catalogue where singleton for update;
 a:=c->'achievements';
 if jsonb_typeof(a) is distinct from 'array' or jsonb_array_length(a) not in (6,7) then raise exception 'Expected six or seven achievements'; end if;
 expected:='[{"id":"achievement-001","title":"Aced Test","xp":50},{"id":"achievement-002","title":"Student of Excellence I","xp":250},{"id":"achievement-003","title":"Student of Excellence II","xp":300},{"id":"achievement-004","title":"Student of Excellence III","xp":400},{"id":"achievement-005","title":"Girl Machine","xp":1000},{"id":"achievement-006","title":"Wise Princess","xp":2000}]'::jsonb;
 if exists(select 1 from jsonb_array_elements(expected) e where (select count(*) from jsonb_array_elements(a) v where v->>'id'=e->>'id')<>1
 or not exists(select 1 from jsonb_array_elements(a) v where v @> e)) then raise exception 'Existing achievement identity/title/XP mismatch'; end if;
 if (select count(distinct v->>'id') from jsonb_array_elements(a) v)<>jsonb_array_length(a) then raise exception 'Duplicate achievement IDs'; end if;
 if jsonb_array_length(a)=7 and not exists(select 1 from jsonb_array_elements(a) v where v=warrior) then raise exception 'Existing Warrior Girl metadata mismatch'; end if;
 -- Retain each original JSONB object and its stable ID, inserting only the new object.
 select jsonb_agg(v order by ord) into updated from jsonb_array_elements(a) with ordinality x(v,ord) where v->>'id'<>'achievement-007';
 if (select array_agg(v->>'id' order by ord) from jsonb_array_elements(updated) with ordinality x(v,ord)) <> array['achievement-001','achievement-002','achievement-003','achievement-004','achievement-005','achievement-006'] then raise exception 'Existing achievement order mismatch'; end if;
 updated:=jsonb_insert(updated,'{4}',warrior,false);
 if a is distinct from updated then
 update petal_private.phase8_catalogue set catalogue=jsonb_set(c,'{achievements}',updated,false) where singleton;
 end if;
end $$;
select exists(select 1 from jsonb_array_elements(catalogue->'achievements') v where v->>'id'='achievement-007' and v->>'title'='Warrior Girl' and v->>'xp'='200') as warrior_girl_ready,
 jsonb_array_length(catalogue->'achievements') as achievement_count,
 (select array_agg(v->>'id' order by ord) from jsonb_array_elements(catalogue->'achievements') with ordinality x(v,ord)) = array['achievement-001','achievement-002','achievement-003','achievement-004','achievement-007','achievement-005','achievement-006'] as order_ready
from petal_private.phase8_catalogue where singleton;
commit;
