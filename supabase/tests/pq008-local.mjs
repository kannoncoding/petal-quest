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
 for(const n of ['phase12-parent-rewards-upgrade.sql','phase12-teen-rewards-upgrade.sql','phase12-family-trial-repairs.sql','phase12-parent-family-readmodels.sql'])await db.exec(await fs.readFile(path.join(root,n),'utf8'));
 today=await val("select (current_timestamp at time zone 'America/Costa_Rica')::date::text");
 await db.exec(await fs.readFile(path.join(root,'pq008-phone-access.sql'),'utf8'));
 const read=async()=> (await as(P,()=>rpc('get_parent_rewards',[F,T]))).phone_access;
 const teen=async()=> (await as(U,()=>rpc('get_teen_rewards',[]))).phone_access;
 const change=(user,v,active,id=randomUUID())=>as(user,()=>rpc('set_phone_access',[F,T,v,active,id]));
 const id=randomUUID();
 await test('initial state',async()=>{assert.equal((await read()).locked,false);assert.deepEqual(await read(),await teen())});
 await test('authority',async()=>{for(const u of [B,U])await assert.rejects(()=>change(u,0,false),/parent_required|identity/);assert.equal(await val("select has_function_privilege('anon','public.set_phone_access(uuid,uuid,bigint,boolean,uuid)','execute')"),false)});
 const I=randomUUID(),G=randomUUID();
 await q('insert into public.health_installations(installation_id,user_id,family_id,teen_id,enrollment_generation) values($1,$2,$3,$4,$5)',[I,U,F,T,G]);
 await q('insert into public.period_date_ranges values($1,$2,$3,$4,$5,$6,current_date-40,null)',[I,U,G,randomUUID(),F,T]);
 await test('manual lock and replay',async()=>{await change(P,0,false,id);await change(P,0,false,id);assert.equal((await read()).version,1);assert.equal((await teen()).locked,true);await assert.rejects(()=>change(P2,0,false),/stale_phone_action/)});
 await test('reject early unlock',async()=>{await assert.rejects(()=>change(P,1,true),/attitude_streak_required/)});
 await db.exec("update petal_private.phone_access_events set changed_at=now()-interval '10 days'");
 const lock=(await read()).locked_on;
 const ranges=async()=> (await health(P,lock.slice(0,7)+'-01')).period_ranges;
 await test('calendar pause',async()=>assert.equal((await ranges())[0].end_date,lock));
 await db.exec(`create or replace function petal_private.attitude_day(p_family_id uuid,p_teen_id uuid,p_date date) returns jsonb language sql stable as $$select jsonb_build_object('published',p_date < (now() at time zone 'America/Costa_Rica')::date,'clean',p_date <> (now() at time zone 'America/Costa_Rica')::date-7)$$`);
 await test('six clean days insufficient',async()=>{assert.equal((await read()).days_remaining,1);await assert.rejects(()=>change(P,1,true),/attitude_streak_required/)});
 await db.exec(`create or replace function petal_private.attitude_day(p_family_id uuid,p_teen_id uuid,p_date date) returns jsonb language sql stable as $$select '{"published":true,"clean":true}'::jsonb$$`);
 await test('requires parent confirmation',async()=>{assert.equal((await read()).days_remaining,0);assert.equal((await read()).locked,true);await change(P2,1,true);assert.equal((await teen()).locked,false);assert.equal((await teen()).locked_on,lock)});
 await test('calendar waits for confirmation',async()=>{assert.equal((await ranges())[0].end_date,lock);await db.exec('update public.period_date_ranges set end_date=null');assert.equal((await ranges())[0].end_date,lock);await change(P,2,false);assert.equal((await ranges())[0].end_date,lock);await db.exec("update petal_private.phone_access_events set changed_at=now()-interval '8 days' where version=3");await change(P,3,true);const rec=await val('select record_id from public.period_date_ranges where installation_id=$1',[I]);const start=await val('select start_date::text from public.period_date_ranges where installation_id=$1',[I]);await as(U,()=>rpc('upsert_reviewed_period_range',[I,G,rec,start,null,4]));assert.equal((await health(P,today.slice(0,7)+'-01')).period_ranges[0].end_date,today)});
} catch(e){console.error(e.message,e.where);process.exitCode=1} finally{await db.close()}
