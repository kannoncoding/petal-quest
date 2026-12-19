import {PGlite} from '@electric-sql/pglite';
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
// Disposable synthetic PostgreSQL; no hosted service, credentials or live Auth.
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const db=new PGlite({extensions:{pgcrypto}});
const q=(s,a=[])=>db.query(s,a),val=async(s,a=[])=>Object.values((await q(s,a)).rows[0]??{})[0];
const F='10000000-0000-0000-0000-000000000000',T='11000000-0000-0000-0000-000000000003',P='10000000-0000-0000-0000-000000000001',P2='10000000-0000-0000-0000-000000000002',U='10000000-0000-0000-0000-000000000003',B='20000000-0000-0000-0000-000000000001';
async function as(user,fn,anonymous=user===U){await db.exec('begin;set local role authenticated');try{await q("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,role:'authenticated',is_anonymous:anonymous})]);const x=await fn();await db.exec('commit');return x}catch(e){await db.exec('rollback');throw e}}
const rpc=(n,a)=>val(`select public.${n}(${a.map((_,i)=>'$'+(i+1)).join(',')})`,a);
try{
 await db.exec(`create role anon nologin;create role authenticated nologin;create role service_role nologin;create schema auth;
 create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);
 create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
 create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
 grant usage on schema public,auth to anon,authenticated;`);
 for(const n of (await fs.readdir(path.join(root,'migrations'))).filter(x=>x.endsWith('.sql')).sort())await db.exec(await fs.readFile(path.join(root,'migrations',n),'utf8'));
 await db.exec(await fs.readFile(path.join(root,'review/fixture.sql'),'utf8'));
 for(const n of ['phase12-parent-rewards-upgrade.sql','phase12-teen-rewards-upgrade.sql','phase12-family-trial-repairs.sql','phase12-parent-family-readmodels.sql'])await db.exec(await fs.readFile(path.join(root,n),'utf8'));
 await db.exec(await fs.readFile(path.join(root,'pq008-phone-access.sql'),'utf8'));
 await db.exec(await fs.readFile(path.join(root,'pq011-adventure.sql'),'utf8'));
 const read=(user=P)=>as(user,()=>rpc('get_adventure_levels',[F,T]));
 const deliver=(user,level)=>as(user,()=>rpc('deliver_adventure_benefit',[F,T,level]));
 const initial=await read();
 assert.equal(initial.level,0);
 assert.deepEqual(initial.rewards,[]);
 assert.equal((await read(U)).level,0);
 await assert.rejects(()=>read(B));
 const otherFamily='20000000-0000-0000-0000-000000000000';
 const otherTeen='22000000-0000-0000-0000-000000000003';
 await assert.rejects(()=>as(P,()=>rpc('get_adventure_levels',[F,otherTeen])));
 await assert.rejects(()=>as(U,()=>rpc('get_adventure_levels',[otherFamily,otherTeen])));
 await assert.rejects(()=>deliver(P,5));
 for(const signature of ['get_adventure_levels(uuid,uuid)','deliver_adventure_benefit(uuid,uuid,integer)']){
   assert.equal(await val("select has_function_privilege('anon',$1,'execute')",['public.'+signature]),false);
 }
 console.log('PASS empty family without imported history, permissions and locked benefits');

 await db.exec(`begin;
 -- The synthetic catalogue contains only the three attitude tasks.
 alter table public.task_occurrences disable trigger zz_phase10_vacation_snapshot;
 do $$
 declare f uuid:='${F}'; t uuid:='${T}'; d date:='${initial.started_on}';
   k text; def uuid; rule uuid; occ uuid;
 begin
   foreach k in array array['duty-wd-001','duty-wd-004','duty-wd-014'] loop
     insert into public.task_definitions(family_id,title,enabled,catalogue_key)
       values(f,k,true,k) returning id into def;
     insert into public.rule_versions(family_id,definition_id,version,points,weekdays,current_version,approved_source)
       values(f,def,1,10,array[0,1,2,3,4,5,6],true,'test') returning id into rule;
     insert into public.task_occurrences(family_id,definition_id,teen_id,rule_version_id,local_date,points_snapshot)
       values(f,def,t,rule,d,10) returning id into occ;
     insert into public.submissions(family_id,occurrence_id,teen_id,status) values(f,occ,t,'approved');
   end loop;
   insert into public.day_results(family_id,teen_id,local_date,first_published_at,effective_seal_at)
     values(f,t,d,now(),now());
   insert into public.daily_accounting(family_id,teen_id,local_date,revision,actual_score,protected_score,earned_xp,rule_snapshot)
     values(f,t,d,1,90,90,90,'{}');
 end $$;
 set local role authenticated;`);
 await q("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:P,role:'authenticated',is_anonymous:false})]);
 const real=await rpc('get_adventure_levels',[F,T]);
 assert.equal(real.level,1);
 assert.equal(real.rewards[0].coins,25);
 await db.exec('rollback');
 console.log('PASS real approved attitude submissions, published score and sealed result');

 // Control day inputs while exercising the real progression, award and delivery code.
 await db.exec(`create table public.test_days(
   d date primary key,score int,good int,failed int,own int,extras int,sealed boolean);
 create or replace function petal_private.adventure_days(f uuid,t uuid)
 returns table(d date,score int,good int,failed int,own int,extras int,sealed boolean)
 language sql stable security definer set search_path='' as $$
   select * from public.test_days where f='${F}' and t='${T}' order by d
 $$;`);
 const days=(count,score=100,good=3,failed=0,sealed=true)=>q(`
   insert into public.test_days
   select coalesce((select max(d) from public.test_days),current_date-5000)+i,
     $2,$3,$4,5,1,$5 from generate_series(1,$1::int) i`,[count,score,good,failed,sealed]);
 await days(1,100,3,0,false);
 assert.deepEqual((await read()).rewards,[]);
 await db.exec('update public.test_days set sealed=true');
 const first=await read(U);
 assert.equal(first.level,1);
 assert.equal(first.rewards.length,1);
 assert.deepEqual((await read(P2)).rewards,first.rewards);
 console.log('PASS only sealed progress earns a reward, replay is safe');
 await days(1);
 assert.equal((await read()).level,2);
 await days(1,90,2);
 assert.equal((await read()).level,2);
 await days(1,90,1);
 assert.equal((await read()).level,3);
 console.log('PASS partial increments combine across days, one level per day');

 await db.exec("truncate public.test_days");
 await days(364);
 assert.equal((await read()).level,49);
 await days(1);
 const top=await read();
 assert.equal(top.level,50);
 assert.equal(top.best,50);
 assert.deepEqual(top.rewards.map(r=>r.level).sort((a,b)=>a-b),Array.from({length:50},(_,i)=>i+1));
 assert.deepEqual((await read(U)).rewards,top.rewards);
 console.log('PASS all 50 levels, one reward per level');

 const benefit=s=>s.rewards.find(r=>r.level===5);
 assert.ok(benefit(top).benefit);
 await assert.rejects(()=>deliver(B,5));
 await assert.rejects(()=>deliver(U,5));
 await assert.rejects(()=>deliver(P,4));
 assert.equal(benefit(await read()).delivered,false);
 assert.equal((await deliver(P,5)).delivered,true);
 assert.equal((await deliver(P2,5)).delivered,true);
 assert.equal(await val('select delivered_by from petal_private.adventure_rewards where level=5'),P);
 const paid=await read(U);
 assert.equal(benefit(paid).delivered,true);
 assert.equal(paid.rewards.filter(r=>r.delivered).length,1);
 console.log('PASS authorized, idempotent benefit delivery');

 for(const [score,failed,loss] of [[59,9,5],[59,0,4],[60,0,3],[74,0,3],[75,0,2],[84,0,2],[85,0,1],[89,0,1],[90,1,1]]){
   const before=(await read()).level;
   await days(1,score,0,failed);
   const state=await read();
   assert.equal(state.level,before-loss,`score ${score}, failures ${failed}`);
   assert.equal(state.best,50);
   assert.deepEqual(state.rewards,paid.rewards);
 }
 await days(10,0,0,9);
 assert.equal((await read()).level,0);
 await days(1,100,2);
 assert.equal((await read()).level,0);
 await days(1,100,1);
 assert.equal((await read()).level,0,'three checks required on the same day');
 await days(2);
 await days(1,100,2);
 assert.equal((await read()).level,2);
 await days(1,100,1);
 assert.equal((await read()).level,3);
 await days(365);
 const regained=await read();
 assert.equal(regained.level,50);
 assert.deepEqual(regained.rewards,paid.rewards);
 assert.equal(await val("select count(*)::int from public.wallet_events where source_key like 'adventure:%'"),50);
 assert.equal(await val("select sum(coin_delta)::int from public.wallet_events where source_key like 'adventure:%'"),3500);
 console.log('PASS loss thresholds, five-level cap, floor and reconquest without duplicate awards');
} catch(e){
 console.error(e.stack?.split('\n').slice(0,6).join('\n'),e.where);
 process.exitCode=1;
} finally{await db.close()}
