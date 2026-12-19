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
const F='10000000-0000-0000-0000-000000000000',T='11000000-0000-0000-0000-000000000003',P='10000000-0000-0000-0000-000000000001',P2='10000000-0000-0000-0000-000000000002',U='10000000-0000-0000-0000-000000000003',B='20000000-0000-0000-0000-000000000001';
async function as(user,fn){await db.exec('begin;set local role authenticated');try{await q("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,role:'authenticated',is_anonymous:user===U})]);const x=await fn();await db.exec('commit');return x}catch(e){await db.exec('rollback');throw e}}
const rpc=(n,a)=>val(`select public.${n}(${a.map((_,i)=>'$'+(i+1)).join(',')})`,a);
let count=0;async function test(n,f){await f();console.log('PASS '+n);count++}
try{
await db.exec(`create role anon nologin;create role authenticated nologin;create role service_role nologin;create schema auth;create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;grant usage on schema public,auth to anon,authenticated;`);
for(const n of (await fs.readdir(path.join(root,'migrations'))).filter(x=>x.endsWith('.sql')).sort())await db.exec(await fs.readFile(path.join(root,'migrations',n),'utf8'));
await db.exec(await fs.readFile(path.join(root,'review/fixture.sql'),'utf8'));
await db.exec(await fs.readFile(path.join(root,'phase12-parent-rewards-upgrade.sql'),'utf8'));
const permissionSnapshot=()=>q(`select n.nspname,p.proname,p.proacl,pg_get_functiondef(p.oid) definition from pg_proc p join pg_namespace n on n.oid=p.pronamespace where p.proname in ('get_parent_rewards','apply_parent_daily_rewards','set_parent_privilege','require_reward_parent','parent_reward_catalogue') order by n.nspname,p.proname`);
const beforePermissions=await permissionSnapshot();
await db.exec(await fs.readFile(path.join(root,'phase12-teen-rewards-upgrade.sql'),'utf8'));
const get=(u=U)=>as(u,()=>rpc('get_teen_rewards',[]));
const snapshot=async()=>{
 const names=['parent_reward_states','parent_reward_applications','parent_reward_history','daily_accounting','wallet_events','xp_events'];
 const values={};for(const name of names)values[name]=(await q(`select * from public.${name} order by to_jsonb(${name})::text`)).rows;
 values.idempotency=(await q('select * from petal_private.idempotency')).rows;return values;
};
await test('parent implementations and ACLs unchanged',async()=>assert.deepEqual(await permissionSnapshot(),beforePermissions));
await test('bound anonymous Teen gets narrow thirteen ordered defaults without writes',async()=>{
 const before=await snapshot(),s=await get();assert.deepEqual(Object.keys(s).sort(),['family_id','privileges','skincare_active','teen_id']);
 assert.equal(s.family_id,F);assert.equal(s.teen_id,T);assert.equal(s.skincare_active,false);assert.equal(s.privileges.length,13);
 s.privileges.forEach((p,i)=>{assert.deepEqual(Object.keys(p).sort(),['active','key','position','title']);assert.equal(p.position,i+1);assert.equal(p.active,false)});
 assert.deepEqual(await snapshot(),before);
});
await test('read reflects parent state without exposing reasons history or accounting',async()=>{
 await q('insert into public.parent_reward_states(family_id,teen_id,version,active_keys,skincare_active) values($1,$2,7,$3,true)',[F,T,['whatsapp','youtube']]);
 const before=await snapshot(),s=await get();assert.equal(s.skincare_active,true);assert.deepEqual(s.privileges.filter(p=>p.active).map(p=>p.key),['whatsapp','youtube']);assert.deepEqual(await snapshot(),before);
});
await test('parents foreign parent and unbound identity denied',async()=>{
 for(const u of [P,P2,B])await assert.rejects(()=>get(u),/active_teen_required/);
 const unbound=randomUUID();await q('insert into auth.users(id,is_anonymous) values($1,true)',[unbound]);await assert.rejects(()=>get(unbound),/active_teen_required/);
 await assert.rejects(()=>as(U,()=>rpc('get_teen_rewards',[F,T])),/does not exist/);
});
await test('foreign Teen can read only own binding; direct state/history remain parent-only',async()=>{
 const s=await get('20000000-0000-0000-0000-000000000003');assert.notEqual(s.family_id,F);assert(s.privileges.every(p=>!p.active));
 for(const table of ['parent_reward_states','parent_reward_history','parent_reward_applications'])assert.equal((await as(U,()=>q(`select * from public.${table}`))).rows.length,0);
});
await test('revoked inactive and mismatched actor roles rejected',async()=>{
 await q('update public.memberships set active=false where user_id=$1',[U]);await assert.rejects(()=>get(),/active_teen_required/);
 await q('update public.memberships set active=true,revoked_at=now() where user_id=$1',[U]);await assert.rejects(()=>get(),/active_teen_required/);
 await q('update public.memberships set revoked_at=null where user_id=$1',[U]);
 await q("update public.family_actors set role='parent' where id=$1",[T]);await assert.rejects(()=>get(),/active_teen_required/);
 await q("update public.family_actors set role='teen' where id=$1",[T]);assert.equal((await get()).teen_id,T);
});
await test('anon role blocked authenticated without subject blocked and Teen cannot parent-write',async()=>{
 await db.exec('begin;set local role anon');try{await assert.rejects(()=>rpc('get_teen_rewards',[]),/permission denied/)}finally{await db.exec('rollback')}
 await assert.rejects(()=>get(''),/authentication_required|invalid input/);
 await assert.rejects(()=>as(U,()=>rpc('set_parent_privilege',[F,T,'whatsapp',false,7,'Synthetic reason',randomUUID()])),/permanent_identity_required|parent_required/);
 assert.equal(await val("select has_function_privilege('authenticated','public.get_teen_rewards()','execute')"),true);
 assert.equal(await val("select has_function_privilege('service_role','public.get_teen_rewards()','execute')"),false);
});
console.log(`RESULT ${count} passed; synthetic disposable PostgreSQL only; hosted deployment not performed.`);
}finally{await db.close()}
