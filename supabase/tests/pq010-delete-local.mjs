import {PGlite} from '@electric-sql/pglite';
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {randomUUID} from 'node:crypto';
// Disposable in-memory SQL only. No credentials, hosted service or app files.
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const db=new PGlite({extensions:{pgcrypto}});
const q=(sql,args=[])=>db.query(sql,args);
const val=async(sql,args=[])=>Object.values((await q(sql,args)).rows[0])[0];
const rpc=(name,args)=>val(`select public.${name}(${args.map((_,i)=>'$'+(i+1)).join(',')})`,args);
const F='10000000-0000-0000-0000-000000000000',T='11000000-0000-0000-0000-000000000003';
const P='10000000-0000-0000-0000-000000000001',P2='10000000-0000-0000-0000-000000000002',U='10000000-0000-0000-0000-000000000003',B='20000000-0000-0000-0000-000000000001';
let count=0;
async function as(user,fn){await db.exec('begin;set local role authenticated');try{await q("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,role:'authenticated',is_anonymous:user===U})]);const x=await fn();await db.exec('commit');return x}catch(e){await db.exec('rollback');throw e}}
async function test(name,fn){await fn();console.log('PASS '+name);count++}
const fails=(fn,re)=>assert.rejects(fn,re);
try{
 await db.exec(`create role anon nologin;create role authenticated nologin;create role service_role nologin;create schema auth;
 create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);
 create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
 create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
 grant usage on schema public,auth to anon,authenticated;`);
 for(const name of (await fs.readdir(path.join(root,'migrations'))).filter(n=>n.endsWith('.sql')).sort()){
  try{await db.exec(await fs.readFile(path.join(root,'migrations',name),'utf8'))}catch(e){throw Error(name+': '+e.message)}
 }
 await db.exec(await fs.readFile(path.join(root,'review/fixture.sql'),'utf8'));
 const before=await val("select md5(coalesce(jsonb_agg(to_jsonb(x))::text,'')) from public.task_occurrences x");
 await test('forward SQL applies without rewriting existing task facts',async()=>{await db.exec(await fs.readFile(path.join(root,'phase12-reminder-review-upgrade.sql'),'utf8'));assert.equal(await val("select md5(coalesce(jsonb_agg(to_jsonb(x))::text,'')) from public.task_occurrences x"),before)});
 const today=await val("select (clock_timestamp() at time zone 'America/Costa_Rica')::date::text");
 const old=await val("select ((clock_timestamp() at time zone 'America/Costa_Rica')::date-1)::text");
 const next=await val("select ((clock_timestamp() at time zone 'America/Costa_Rica')::date+1)::text");
 const school=randomUUID(),routine=randomUUID(),version=randomUUID();
 await q('insert into public.school_items(id,family_id,teen_id,title,created_by) values($1,$2,$3,$4,$5)',[school,F,T,'Synthetic school reminder',U]);
 await q("insert into public.assigned_routine_versions(id,routine_id,family_id,teen_id,version,effective_from,title,local_times,weekdays,active,created_by) values($1,$2,$3,$4,1,$5,'Synthetic extra reminder',array['08:00','17:00'],array[0,1,2,3,4,5,6],true,$6)",[version,routine,F,T,old,P]);
 const act=(user,kind,item,action,revision,request=randomUUID(),dt=today,note=null)=>as(user,()=>rpc('reminder_review_action',[F,T,kind,item,dt,action,revision,request,note]));
 await act(U,'routine',version,'submit',0);
 await act(P,'routine',version,'returned',1);
 await act(U,'routine',version,'submit',2);
 await act(P,'routine',version,'approved',3);
 // Pre-existing completed school item, including outside the active school term.
 await q("update public.school_items set completed=true where id=$1",[school]);
 await q("insert into public.reminder_reviews(family_id,teen_id,kind,item_id,local_date,title,source_version,status,version,submitted_at) values($1,$2,'school',$3,$4,'Synthetic school reminder',1,'excused',4,clock_timestamp())",[F,T,school,today]);
 await db.exec(await fs.readFile(path.join(root,'pq010-delete.sql'),'utf8'));
 await test('PQ010 school removal requires approval and hides historic reviews',async()=>{
  const rev=await val('select version from public.school_items where id=$1',[school]);
  const args=[F,T,school,'remove',null,rev,randomUUID(),null];
  const pending=await as(U,()=>rpc('school_item_action',args));
  assert.equal(pending.item.removed,false);
  assert.deepEqual(await as(U,()=>rpc('school_item_action',args)),pending);
  const approve=[F,T,school,'approve',null,rev,randomUUID(),pending.change_id];
  await fails(()=>as(U,()=>rpc('school_item_action',approve)),/parent_required/);
  assert.equal((await as(P,()=>rpc('school_item_action',approve))).item.removed,true);
  assert.equal((await as(U,()=>rpc('list_reminder_reviews',[F,T,today,today]))).reviews.some(x=>x.item_id===school),false);
  await fails(()=>act(P,'school',school,'returned',4),/reminder_removed/);
 });
 await test('PQ010 deletes only selected routine date, rejects stale actions and replays receipt',async()=>{
  const receipt=randomUUID();
  await fails(()=>act(U,'routine',version,'delete',4),/parent_required/);
  await fails(()=>act(B,'routine',version,'delete',4),/family_access_required/);
  await fails(()=>act(P,'routine',version,'delete',3),/stale_reminder/);
  const remove=()=>act(P,'routine',version,'delete',4,receipt);
  assert.deepEqual(await remove(),{request_id:receipt,removed:true});
  assert.deepEqual(await remove(),{request_id:receipt,removed:true});
  await fails(()=>act(U,'routine',version,'submit',4),/reminder_removed/);
  for(const user of [P,U]) {
   const result=await as(user,()=>rpc('list_reminder_reviews',[F,T,today,next]));
   assert.deepEqual(result.reviews,[]);
   assert.deepEqual(result.routines.map(x=>x.local_date),[next]);
  }
  assert.equal((await act(P,'routine',version,'delete',0,randomUUID(),next)).removed,true);
 });
 for(const status of ['pending','submitted','approved','returned','excused','rejected']){
  await test('PQ010 Parent removes school and extra reminders in state '+status,async()=>{
   const item=randomUUID(),extra=randomUUID();
   await q('insert into public.school_items(id,family_id,teen_id,title,created_by,completed) values($1,$2,$3,$4,$5,$6)',[item,F,T,status,P,!['pending','returned'].includes(status)]);
   await q("insert into public.assigned_routine_versions(id,routine_id,family_id,teen_id,version,effective_from,title,local_times,weekdays,active,created_by) values($1,$2,$3,$4,1,$5,$6,array['08:00'],array[0,1,2,3,4,5,6],true,$7)",[extra,randomUUID(),F,T,old,status,P]);
   if(status!=='pending') for(const [kind,id] of [['school',item],['routine',extra]]){
    await q('insert into public.reminder_reviews(family_id,teen_id,kind,item_id,local_date,title,source_version,status,version,submitted_at) values($1,$2,$3,$4,$5,$6,1,$6,1,clock_timestamp())',[F,T,kind,id,today,status]);
   }
   const removal=await as(P,()=>rpc('school_item_action',[F,T,item,'remove',null,1,randomUUID(),null]));
   assert.equal(removal.item.removed,true);
   assert.equal((await act(P,'routine',extra,'delete',status==='pending'?0:1)).removed,true);
   const result=await as(U,()=>rpc('list_reminder_reviews',[F,T,today,today]));
   assert.deepEqual(result.routines,[]);
   assert.deepEqual(result.reviews,[]);
  });
 }
 await test('revoked Teen and inactive subject denied',async()=>{await q('update public.memberships set active=false where user_id=$1',[U]);await fails(()=>as(U,()=>rpc('list_reminder_reviews',[F,T,old,today])),/family_access_required/);await fails(()=>act(P,'routine',version,'rejected',4,randomUUID(),old),/active_teen_required/)});
 console.log(`RESULT ${count} passed; local disposable PostgreSQL only. Multi-connection locking and hosted deployment not verified.`);
}finally{await db.close()}
