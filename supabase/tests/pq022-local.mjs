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
 await db.exec(await fs.readFile(path.join(root,'pq022-manual-reward.sql'),'utf8'));
 const wallet=()=>val("select coalesce(sum(coin_delta),0)::int from public.wallet_events where family_id=$1 and teen_id=$2",[F,T]);
 await q("insert into public.wallet_events(family_id,teen_id,source_key,coin_delta) values($1,$2,'fixture',500)",[F,T]);
 const balance=await wallet(),id=randomUUID();
 const redeem=(user,amount=100,key=randomUUID(),before=balance)=>as(user,()=>rpc('redeem_manual_reward',[F,T,amount,before,'test',key]));
 for(const user of [B,U])await assert.rejects(()=>redeem(user),/parent_required|identity/);
 for(const n of [0,-1,balance+1])await assert.rejects(()=>redeem(P,n),/invalid_redemption|insufficient_coins/);
 await redeem(P,100,id);await redeem(P,100,id);
 await assert.rejects(()=>redeem(P2),/stale_balance/);
 await assert.rejects(()=>redeem(P,99,id),/request_conflict/);
 assert.equal(await wallet(),balance-100);
 const r=await as(P2,()=>rpc('get_parent_rewards',[F,T]));
 assert.equal(r.manual_rewards.length,1);assert.equal(r.manual_rewards[0].note,'test');assert.equal(r.phone_access.locked,false);
 assert.equal(await val("select earned_xp_delta from public.wallet_events where source_key='manual-reward:'||$1::text",[id]),0);
 await db.exec(`create or replace function petal_private.coin_freeze(p_family_id uuid,p_teen_id uuid) returns jsonb language sql stable as $$ select '{"frozen":true}'::jsonb $$`);
 await assert.rejects(()=>redeem(P,1,randomUUID(),balance-100),/attitude_coin_freeze/);
 assert.equal(await wallet(),balance-100);
 console.log('PASS manual redemption, authority, invalid amounts, replay, stale balance, notes, XP, freeze and phone access')
} catch(e){console.error(e.message,e.where);process.exitCode=1} finally{await db.close()}
