import {PGlite} from '@electric-sql/pglite';
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {randomUUID} from 'node:crypto';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const db=new PGlite({extensions:{pgcrypto}});
const q=(s,a=[])=>db.query(s,a),val=async(s,a=[])=>Object.values((await q(s,a)).rows[0])[0];
const P='10000000-0000-0000-0000-000000000001',U='10000000-0000-0000-0000-000000000003',B='20000000-0000-0000-0000-000000000001';
async function as(user,fn){await db.exec('begin;set local role authenticated');try{await q("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,role:'authenticated',is_anonymous:user===U})]);const x=await fn();await db.exec('commit');return x}catch(e){await db.exec('rollback');throw e}}
const rpc=(n,a)=>val(`select public.${n}(${a.map((_,i)=>'$'+(i+1)).join(',')})`,a);
let count=0;async function test(n,f){await f();console.log('PASS '+n);count++}
try{
await db.exec(`create role anon nologin;create role authenticated nologin;create role service_role nologin;create schema auth;create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;grant usage on schema public,auth to anon,authenticated;`);
for(const n of (await fs.readdir(path.join(root,'migrations'))).filter(x=>x.endsWith('.sql')).sort())await db.exec(await fs.readFile(path.join(root,'migrations',n),'utf8'));
await db.exec(await fs.readFile(path.join(root,'review/fixture.sql'),'utf8'));
const before=await val('select catalogue from petal_private.phase8_catalogue'),tracker=await val('select tracker_rules from petal_private.phase8_catalogue');
const install=await fs.readFile(path.join(root,'phase12-warrior-girl-achievement.sql'),'utf8');
await test('installation changes only achievements; no awards or requests',async()=>{const result=await db.exec(install);assert.deepEqual(result.at(-2).rows[0],{warrior_girl_ready:true,achievement_count:7,order_ready:true});const after=await val('select catalogue from petal_private.phase8_catalogue');assert.deepEqual(after.achievements.filter(x=>x.id!=='achievement-007'),before.achievements);assert.deepEqual({...after,achievements:before.achievements},before);assert.deepEqual(await val('select tracker_rules from petal_private.phase8_catalogue'),tracker);for(const table of ['wallet_events','xp_events','extra_outcome_requests','parent_actions'])assert.equal(await val(`select count(*)::int from public.${table}`),0)});
await test('reinstall is idempotent and preserves original entries',async()=>{const first=await val('select catalogue from petal_private.phase8_catalogue');await db.exec(install);assert.deepEqual(await val('select catalogue from petal_private.phase8_catalogue'),first)});
const date=await val("select (clock_timestamp() at time zone 'America/Costa_Rica')::date::text");let request;
await test('teen requests Warrior Girl with saved 200XP snapshot and no payment',async()=>{request=await as(U,()=>rpc('request_extra_outcome',['achievement','achievement-007',date,'Synthetic parent review',randomUUID()]));assert.equal(request.authority,'parent_confirmation_required');assert.equal(request.catalogue_snapshot.xp,200);assert.equal(await val('select count(*)::int from public.wallet_events'),0)});
const review=(user,id=randomUUID())=>as(user,()=>rpc('review_extra_outcome',[request.id,'confirmed','Synthetic confirmation',id]));
await test('teen and cross-family parent cannot confirm',async()=>{for(const u of [U,B])await assert.rejects(()=>review(u),/parent_required|identity|anonymous/);assert.equal(await val('select count(*)::int from public.wallet_events'),0)});
await test('parent confirmation pays exactly 200XP and existing 200 coins once; replays do not duplicate',async()=>{const id=randomUUID(),receipt=await review(P,id);assert.equal(receipt.snapshot.awarded_xp,200);assert.deepEqual(await review(P,id),receipt);await review(P);assert.equal(await val('select count(*)::int from public.wallet_events'),1);assert.equal(await val('select sum(earned_xp_delta)::int from public.wallet_events'),200);assert.equal(await val('select sum(coin_delta)::int from public.wallet_events'),200);assert.equal(await val('select count(*)::int from public.parent_actions'),1)});
await test('invalid existing Warrior Girl amount fails without rewriting catalogue',async()=>{await q("update petal_private.phase8_catalogue set catalogue=jsonb_set(catalogue,'{achievements,4,xp}','201')");const bad=await val('select catalogue from petal_private.phase8_catalogue');await assert.rejects(()=>db.exec(install),/Warrior Girl metadata mismatch/);await db.exec('rollback');assert.deepEqual(await val('select catalogue from petal_private.phase8_catalogue'),bad)});
console.log(`RESULT ${count} passed; synthetic disposable PostgreSQL only; no hosted deployment or multi-connection concurrency verified.`);
}finally{await db.close()}
