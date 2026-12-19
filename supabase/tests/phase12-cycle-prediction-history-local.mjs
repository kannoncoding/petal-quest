import {PGlite} from '@electric-sql/pglite';
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {randomUUID} from 'node:crypto';
// Disposable synthetic PostgreSQL; no hosted service, credentials or live Auth.
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const db=new PGlite({extensions:{pgcrypto}});
const q=(s,a=[])=>db.query(s,a),val=async(s,a=[])=>Object.values((await q(s,a)).rows[0]??{})[0];
const F='10000000-0000-0000-0000-000000000000',T='11000000-0000-0000-0000-000000000003',P='10000000-0000-0000-0000-000000000001',P2='10000000-0000-0000-0000-000000000002',U='10000000-0000-0000-0000-000000000003',B='20000000-0000-0000-0000-000000000001';
async function as(user,fn,anonymous=user===U){await db.exec('begin;set local role authenticated');try{await q("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,role:'authenticated',is_anonymous:anonymous})]);const x=await fn();await db.exec('commit');return x}catch(e){await db.exec('rollback');throw e}}
const rpc=(n,a)=>val(`select public.${n}(${a.map((_,i)=>'$'+(i+1)).join(',')})`,a);
const stats=(u=P)=>as(u,()=>rpc('get_parent_month_stats',[F,T]));
let month,today,count=0;
const health=(u=P,m=month)=>as(u,()=>rpc('get_parent_health_month',[F,T,m]));
async function test(n,f){await f();console.log('PASS '+n);count++}
async function replica(fn){await db.exec('set session_replication_role=replica');try{return await fn()}finally{await db.exec('set session_replication_role=origin')}}
try{
 await db.exec(`create role anon nologin;create role authenticated nologin;create role service_role nologin;create schema auth;
 create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);
 create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
 create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
 grant usage on schema public,auth to anon,authenticated;`);
 for(const n of (await fs.readdir(path.join(root,'migrations'))).filter(x=>x.endsWith('.sql')).sort())await db.exec(await fs.readFile(path.join(root,'migrations',n),'utf8'));
 await db.exec(await fs.readFile(path.join(root,'review/fixture.sql'),'utf8'));
 for(const n of ['phase12-parent-rewards-upgrade.sql','phase12-teen-rewards-upgrade.sql','phase12-family-trial-repairs.sql','phase12-parent-family-readmodels.sql','phase12-cycle-prediction-history.sql'])await db.exec(await fs.readFile(path.join(root,n),'utf8'));
 const history=(u=P,f=F,t=T)=>as(u,()=>rpc('get_parent_cycle_prediction_history',[f,t]));
 await test('unavailable and empty without a shared installation',async()=>{const h=await history();assert.equal(h.shared_status_available,false);assert.deepEqual(h.period_history,[])});
 const I=randomUUID(),G=randomUUID();
 const install=(i=I,u=U,f=F,t=T,g=G)=>q('insert into public.health_installations(installation_id,user_id,family_id,teen_id,enrollment_generation) values($1,$2,$3,$4,$5)',[i,u,f,t,g]);
 const range=(start,end=null,i=I,u=U,f=F,t=T,g=G)=>q('insert into public.period_date_ranges values($1,$2,$3,$4,$5,$6,$7,$8)',[i,u,g,randomUUID(),f,t,start,end]);
 await install();
 await test('available without history',async()=>{const h=await history();assert.equal(h.shared_status_available,true);assert.deepEqual(h.period_history,[])});
 await range('2020-01-01','2020-01-05');await range('2020-01-01','2020-01-05');await range('2020-01-01','2020-01-06');await range('2020-01-01');
 await test('true origins, duplicate removal, conflicts and ongoing null survive',async()=>{const h=await history();assert.deepEqual(h.period_history,[{start_date:'2020-01-01',end_date:'2020-01-05'},{start_date:'2020-01-01',end_date:'2020-01-06'},{start_date:'2020-01-01',end_date:null}]);assert.equal(h.as_of_date,await val("select (current_timestamp at time zone 'America/Costa_Rica')::date::text"));assert.deepEqual(Object.keys(h).sort(),['as_of_date','family_id','period_history','shared_status_available','teen_id']);assert(!JSON.stringify(h).match(/notes|pain|installation|record_id|generation/))});
 for(let m=1;m<=15;m++)await range(`2021-${String(Math.ceil(m/2)).padStart(2,'0')}-${m%2?'01':'15'}`);
 await test('bounded latest thirteen distinct starts deterministic on repeat',async()=>{const h=await history();assert.equal(h.period_history.length,13);assert.equal(h.period_history[0].start_date,'2021-02-01');assert.deepEqual(await history(),h)});
 await range('2099-01-01');
 await test('future dates excluded',async()=>assert(!(await history()).period_history.some(r=>r.start_date==='2099-01-01')));
 await range('2021-02-01','2021-02-05');await range('2021-02-01','2021-02-05');await range('2021-02-01','2021-02-06');
 await test('bound counts distinct starts while preserving every conflicting end at boundary',async()=>{const h=await history();assert.equal(new Set(h.period_history.map(r=>r.start_date)).size,13);assert.equal(h.period_history.length,15);assert.deepEqual(h.period_history.filter(r=>r.start_date==='2021-02-01').map(r=>r.end_date),['2021-02-05','2021-02-06',null])});
 await test('cross-family, wrong Teen, anonymous and Teen callers denied',async()=>{for(const u of [U,B])await assert.rejects(()=>history(u),/parent_required|identity/);await assert.rejects(()=>history(P,'20000000-0000-0000-0000-000000000000'),/parent_required/);await assert.rejects(()=>history(P,F,'22000000-0000-0000-0000-000000000003'),/active_teen_required/);await assert.rejects(()=>as(U,()=>rpc('get_parent_cycle_prediction_history',[F,T]),false),/parent_required|identity/)});
 const U2=randomUUID(),T2=randomUUID(),I2=randomUUID();
 await q("insert into auth.users(id,is_anonymous) values($1,true)",[U2]);await q("insert into public.family_actors(id,family_id,role) values($1,$2,'teen')",[T2,F]);await q("insert into public.memberships(family_id,user_id,actor_id,role) values($1,$2,$3,'teen')",[F,U2,T2]);await install(I2,U2,F,T2);await range('2022-03-01',null,I2,U2,F,T2);
 await test('same family second Teen scoped independently',async()=>{assert.deepEqual((await history(P,F,T2)).period_history,[{start_date:'2022-03-01',end_date:null}]);assert(!(await history()).period_history.some(r=>r.start_date==='2022-03-01'))});
 // Corrupt synthetic rows exercise every join coordinate; no production writes.
 await range('2023-01-01',null,I,U,F,T,randomUUID());await range('2023-02-01',null,I,U,F,T2);await range('2023-03-01',null,I,U,'20000000-0000-0000-0000-000000000000',T);
 await test('obsolete generation and mismatched family or Teen rows excluded',async()=>assert(!(await history()).period_history.some(r=>r.start_date.startsWith('2023'))));
 const wipe=randomUUID();await q('insert into petal_private.health_wipe_commands(id,installation_id,target_user_id,family_id,teen_id,enrollment_generation,issuer_user_id,request_id) values($1,$2,$3,$4,$5,$6,$7,$8)',[wipe,I,U,F,T,G,P2,randomUUID()]);
 await test('pending wipe suppresses availability and history only for target Teen',async()=>{const h=await history();assert.equal(h.shared_status_available,false);assert.deepEqual(h.period_history,[]);assert.equal((await history(P,F,T2)).period_history.length,1)});
 await q("update petal_private.health_wipe_commands set expires_at=now()-interval '1 day' where id=$1",[wipe]);
 await test('expired unclaimed wipe no longer suppresses history',async()=>assert.equal((await history()).period_history.length,15));
 await q('update petal_private.health_wipe_commands set claimed_at=now() where id=$1',[wipe]);
 await test('claimed wipe remains blocked after expiry and issuer revocation',async()=>{await q('update public.memberships set active=false where user_id=$1',[P2]);assert.deepEqual((await history()).period_history,[])});
 await q('delete from petal_private.health_wipe_commands where id=$1',[wipe]);
 await test('deletion is reflected immediately and reads do not persist projections',async()=>{const snapshot=()=>val("select md5(jsonb_build_array((select jsonb_agg(to_jsonb(x) order by record_id) from public.period_date_ranges x),(select jsonb_agg(to_jsonb(x) order by installation_id) from public.health_installations x))::text)");const before=await snapshot();await history();await history();assert.equal(await snapshot(),before);await q("delete from public.period_date_ranges where installation_id=$1 and start_date='2021-02-01'",[I]);assert(!(await history()).period_history.some(r=>r.start_date==='2021-02-01'))});
 await test('rotation hides old generation',async()=>{await replica(()=>q('update public.health_installations set enrollment_generation=$1 where installation_id=$2',[randomUUID(),I]));assert.deepEqual((await history()).period_history,[])});
 await test('revoked Teen and Parent denied',async()=>{await q('update public.memberships set active=false where user_id=$1',[U]);await assert.rejects(()=>history(),/active_teen_required/);await q('update public.memberships set active=true where user_id=$1',[U]);await q('update public.memberships set active=false where user_id=$1',[P]);await assert.rejects(()=>history(),/parent_required/);await q('update public.memberships set active=true where user_id=$1',[P])});
 await test('rerun safe, correct function properties and private permissions',async()=>{const results=await db.exec(await fs.readFile(path.join(root,'phase12-cycle-prediction-history.sql'),'utf8'));const readiness=results.flatMap(x=>x.rows??[]).find(x=>'cycle_history_ready' in x);assert.deepEqual(readiness,{cycle_history_ready:true,anonymous_history_blocked:true,private_tables_still_blocked:true});assert.equal(await val("select has_function_privilege('authenticated','public.get_parent_cycle_prediction_history(uuid,uuid)','execute')"),true);for(const table of ['health_wipe_commands','health_alert_recipients','health_installation_generations'])assert.equal(await val(`select has_table_privilege('authenticated','petal_private.${table}','select')`),false)});
 console.log(`RESULT ${count} passed; disposable synthetic local PostgreSQL only.`);
}finally{await db.close()}
