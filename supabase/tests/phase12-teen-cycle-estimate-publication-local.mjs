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
 for(const n of ['phase12-parent-rewards-upgrade.sql','phase12-teen-rewards-upgrade.sql','phase12-family-trial-repairs.sql','phase12-parent-family-readmodels.sql','phase12-cycle-prediction-history.sql','phase12-teen-cycle-estimate-publication.sql'])await db.exec(await fs.readFile(path.join(root,n),'utf8'));
 const I=randomUUID(),G=randomUUID();
 const read=()=>as(P,()=>rpc('get_parent_cycle_estimate',[F,T]));
 const source=()=>val('select petal_private.cycle_estimate_sources($1,$2,$3,$4,$5)',[I,U,G,F,T]);
 const d=await val("select (current_timestamp at time zone 'America/Costa_Rica')::date::text");
 const date=n=>val('select ($1::date+$2::int)::text',[d,n]);
 const start=await date(14),end=await date(21),valid=await date(30);
 const publish=async(status='ESTIMATED',user=U,src=undefined,g=G,a=start,b=end,v=valid)=>{const captured=src??await source();return as(user,async()=>rpc('publish_teen_cycle_estimate',[I,g,JSON.stringify(captured),status,a,b,d,v,'date-history-v1']));};
 await test('no installation unavailable',async()=>assert.equal((await read()).status,'unavailable'));
 await q('insert into public.health_installations(installation_id,user_id,family_id,teen_id,enrollment_generation) values($1,$2,$3,$4,$5)',[I,U,F,T,G]);
 await test('empty control installation waiting',async()=>assert.equal((await read()).status,'waiting_for_teen'));
 for(const offset of [-42,-14])await q('insert into public.period_date_ranges values($1,$2,$3,$4,$5,$6,$7,$8)',[I,U,G,randomUUID(),F,T,await date(offset),await date(offset+4)]);
 await test('exact Teen dates read without server recomputation',async()=>{assert.deepEqual(await publish(),{status:'saved'});const h=await read();assert.equal(h.status,'available');assert.deepEqual(h.estimate,{status:'ESTIMATED',expected_start:start,expected_end:end,calculated_on:d,valid_through:valid,algorithm_version:'date-history-v1'});assert.deepEqual(Object.keys(h).sort(),['as_of_date','estimate','family_id','status','teen_id'])});
 await test('idempotent replay and no-op upsert preserve timestamp',async()=>{const stamp=()=>val('select published_at::text from petal_private.teen_cycle_estimate_publications');const before=await stamp();await publish();await q('update public.period_date_ranges set start_date=start_date where installation_id=$1',[I]);assert.equal(await stamp(),before)});
 await test('Parent foreign obsolete generation and invalid payload denied',async()=>{await assert.rejects(()=>publish('ESTIMATED',P));await assert.rejects(()=>publish('ESTIMATED',B));await assert.rejects(()=>publish('ESTIMATED',U,undefined,randomUUID()));await assert.rejects(()=>publish('ESTIMATED',U,[]));await assert.rejects(()=>publish('OTHER'));await assert.rejects(()=>publish('INSUFFICIENT_HISTORY'));const bad=await source();bad[0].notes='private';await assert.rejects(()=>publish('ESTIMATED',U,bad))});
 await test('invalid date bounds and malformed sources rejected',async()=>{await assert.rejects(async()=>publish('ESTIMATED',U,undefined,G,await date(-14)));await assert.rejects(async()=>publish('ESTIMATED',U,undefined,G,start,await date(24)));await assert.rejects(async()=>publish('ESTIMATED',U,undefined,G,start,end,await date(-1)));const bad=await source();delete bad[0].end_date;await assert.rejects(()=>publish('ESTIMATED',U,bad))});
 await test('effective edit and ABA invalidate permanently',async()=>{await q('update public.period_date_ranges set end_date=end_date+1 where installation_id=$1',[I]);assert.equal((await read()).status,'waiting_for_teen');await q('update public.period_date_ranges set end_date=end_date-1 where installation_id=$1',[I]);assert.equal((await read()).status,'waiting_for_teen');await publish()});
 await test('read rechecks source digest',async()=>{await replica(()=>q('update public.period_date_ranges set end_date=end_date+1 where installation_id=$1',[I]));assert.equal((await read()).status,'waiting_for_teen');await replica(()=>q('update public.period_date_ranges set end_date=end_date-1 where installation_id=$1',[I]))});
 const I2=randomUUID(),G2=randomUUID();await q('insert into public.health_installations(installation_id,user_id,family_id,teen_id,enrollment_generation) values($1,$2,$3,$4,$5)',[I2,U,F,T,G2]);
 await q("insert into petal_private.teen_cycle_estimate_publications select $1,user_id,$2,family_id,teen_id,md5('[]'::jsonb::text),status,expected_start,expected_end,calculated_on,valid_through,algorithm_version,published_at from petal_private.teen_cycle_estimate_publications where installation_id=$3",[I2,G2,I]);
 await test('matching devices collapse disagreement hides all dates',async()=>{await q('update petal_private.teen_cycle_estimate_publications set calculated_on=calculated_on-1,valid_through=valid_through-1 where installation_id=$1',[I2]);assert.equal((await read()).status,'available');await q('update petal_private.teen_cycle_estimate_publications set expected_start=expected_start+1 where installation_id=$1',[I2]);assert.equal((await read()).status,'conflict');assert.equal((await read()).estimate,null);await q('delete from public.health_installations where installation_id=$1',[I2])});
 await test('expired publication has no dates',async()=>{await q('update petal_private.teen_cycle_estimate_publications set valid_through=$1::date-1',[d]);assert.equal((await read()).status,'expired');assert.equal((await read()).estimate,null);await publish()});
 const wipe=randomUUID();await q('insert into petal_private.health_wipe_commands(id,installation_id,target_user_id,family_id,teen_id,enrollment_generation,issuer_user_id,request_id) values($1,$2,$3,$4,$5,$6,$7,$8)',[wipe,I,U,F,T,G,P2,randomUUID()]);
 await test('pending wipe hides publication',async()=>assert.equal((await read()).status,'unavailable'));
 await q("update petal_private.health_wipe_commands set claimed_at=now(),expires_at=now()-interval '1 day' where id=$1",[wipe]);await q('update public.memberships set active=false where user_id=$1',[P2]);
 await test('claimed expired wipe remains hidden after issuer revocation',async()=>assert.equal((await read()).status,'unavailable'));await q('delete from petal_private.health_wipe_commands where id=$1',[wipe]);
 await test('clear history rejects stale publication and accepts negative result',async()=>{const old=await source();await q('delete from public.period_date_ranges where installation_id=$1',[I]);assert.equal((await read()).status,'waiting_for_teen');await assert.rejects(()=>publish('ESTIMATED',U,old));await publish('INSUFFICIENT_HISTORY',U,[],G,null,null,null);assert.equal((await read()).estimate.status,'INSUFFICIENT_HISTORY')});
 await test('rotation hides obsolete publication',async()=>{await replica(()=>q('update public.health_installations set enrollment_generation=$1 where installation_id=$2',[randomUUID(),I]));assert.equal((await read()).status,'waiting_for_teen')});
 await test('foreign family and revoked Teen denied',async()=>{await assert.rejects(()=>as(P,()=>rpc('get_parent_cycle_estimate',[randomUUID(),T])));await q('update public.memberships set active=false where user_id=$1',[U]);await assert.rejects(()=>read());await q('update public.memberships set active=true where user_id=$1',[U])});
 await test('owner rerun readiness and private permissions',async()=>{const r=await db.exec(await fs.readFile(path.join(root,'phase12-teen-cycle-estimate-publication.sql'),'utf8'));assert.deepEqual(r.flatMap(x=>x.rows??[]).find(x=>'teen_estimate_publish_ready' in x),{teen_estimate_publish_ready:true,parent_estimate_read_ready:true,publication_private:true,anonymous_rpc_blocked:true})});
 console.log(`RESULT ${count} passed; disposable synthetic local PostgreSQL only.`);
}finally{await db.close()}
