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
 await db.exec(await fs.readFile(path.join(root,'phase12-reminder-review-upgrade.sql'),'utf8'));
 await test('forward SQL preserves existing facts',async()=>{await db.exec(await fs.readFile(path.join(root,'phase12-task-reminder-upgrade.sql'),'utf8'));assert.equal(await val("select md5(coalesce(jsonb_agg(to_jsonb(x))::text,'')) from public.task_occurrences x"),before)});
 const today=await val("select (clock_timestamp() at time zone 'America/Costa_Rica')::date::text");
 const make=async(offset=0)=>{const id=randomUUID();await q(`insert into public.task_occurrences(id,family_id,definition_id,teen_id,rule_version_id,local_date,slot_key,points_snapshot) select $1::uuid,$2::uuid,id,$3::uuid,(select id from public.rule_versions where definition_id=d.id limit 1),$4::date+$5::integer,$1::uuid::text,10 from public.task_definitions d where id='13000000-0000-0000-0000-000000000001'`,[id,F,T,today,offset]);return id};
 const send=(user,id,reason='Please finish this task',req=randomUUID())=>as(user,()=>rpc('send_task_reminder',[id,reason,req]));
 const id=await make(),req=randomUUID();let receipt;
 await test('parent reminder creates immutable reason without scoring or submission',async()=>{receipt=await send(P,id,'  Please finish this task  ',req);assert.equal(receipt.task_reminder.reason,'Please finish this task');for(const t of ['submissions','decisions','xp_events','wallet_events','day_results','occurrence_corrections'])assert.equal(await val(`select count(*)::int from public.${t}`),0)});
 await test('retry is exact and conflicting payload rejected',async()=>{assert.deepEqual(await send(P,id,'  Please finish this task  ',req),receipt);await fails(()=>send(P,id,'changed',req),/idempotency_payload_conflict/)});
 await test('Teen and cross-family parents denied',async()=>{await fails(()=>send(U,id),/permanent_identity_required|parent_required/);await fails(()=>send(B,id),/parent_required/)});
 await test('empty and excessive reason rejected',async()=>{await fails(()=>send(P,id,'  '),/invalid_reminder_reason/);await fails(()=>send(P,id,'x'.repeat(1001)),/invalid_reminder_reason/)});
 await test('future occurrence denied',async()=>{const future=await make(1);await fails(()=>send(P,future),/future_task/)});
 await test('matching Teen list; other family cannot read or write',async()=>{const list=await as(U,()=>rpc('list_task_reminders',[F,T,today,today]));assert.equal(list.task_reminders[0].occurrence_id,id);assert.equal((await as(B,()=>q('select * from public.task_reminders'))).rows.length,0);await fails(()=>as(B,()=>rpc('list_task_reminders',[F,T,today,today])),/family_access_required/);await fails(()=>as(P,()=>q('delete from public.task_reminders')),/permission denied/);await fails(()=>as(P,()=>q("insert into public.task_reminders default values")),/permission denied/)});
 await test('authoritative notice has original date and only matching Teen',async()=>{const n=(await q("select n.* from public.family_notices n join petal_private.outbox e on e.id=n.source_event_id where e.topic='task.reminder'")).rows;assert.equal(n.length,1);assert.equal(n[0].recipient_user_id,U);assert.equal(n[0].local_date.toISOString().slice(0,10),today);assert.equal(n[0].destination,'today');assert.equal(await val("select payload::text from petal_private.outbox where topic='task.reminder'"),'{}');});
 await test('normal Teen submission works after reminder and receipt still replays',async()=>{await as(U,()=>rpc('submit_occurrence',[id,randomUUID()]));assert.equal(await val('select count(*)::int from public.submissions where occurrence_id=$1',[id]),1);assert.deepEqual(await send(P,id,'  Please finish this task  ',req),receipt);await fails(()=>send(P,id),/task_not_unsubmitted/)});
 await test('correction and sealed original day denied',async()=>{const corrected=await make(-1);await q("insert into public.occurrence_corrections(family_id,teen_id,local_date,occurrence_id,outcome,reason,parent_user_id) values($1,$2,$3::date-1,$4,'excused','fixture',$5)",[F,T,today,corrected,P]);await fails(()=>send(P,corrected),/task_not_unsubmitted/);const sealed=await make(-2);await q("insert into public.day_results values($1,$2,$3::date-2,clock_timestamp()-interval '2 days',clock_timestamp()-interval '1 day')",[F,T,today]);await fails(()=>send(P,sealed),/day_sealed/)});
 await test('forged event payload cannot choose recipient or date; wrong family source ignored',async()=>{
  const forged=randomUUID(),wrong=randomUUID();
  // Unique topic/source forbids a duplicate source, so exercise replay resolution with altered payload.
  const event=await val("select id from petal_private.outbox where topic='task.reminder'");
  await q("update petal_private.outbox set payload=$1 where id=$2",[JSON.stringify({teen_id:B,local_date:'2099-01-01',recipient_user_id:B}),event]);
  await q('select petal_private.materialize_family_notice($1)',[event]);
  assert.equal(await val('select count(*)::int from public.family_notices where source_event_id=$1',[event]),1);
  await q("insert into petal_private.outbox(id,family_id,topic,source_id,payload) values($1,$2,'task.reminder',$3,'{}')",[wrong,'20000000-0000-0000-0000-000000000000',randomUUID()]);
  assert.equal(await val('select count(*)::int from public.family_notices where source_event_id=$1',[wrong]),0);
  await db.exec('begin');
  await q('delete from public.family_notices where source_event_id=$1',[event]);
  await q('update petal_private.outbox set family_id=$1 where id=$2',['20000000-0000-0000-0000-000000000000',event]);
  await q('select petal_private.materialize_family_notice($1)',[event]);
  assert.equal(await val('select count(*)::int from public.family_notices where source_event_id=$1',[event]),0);
  await db.exec('rollback');
  await fails(()=>as(P,()=>q('select petal_private.materialize_family_notice($1)',[event])),/permission denied/);
 });
 await test('inactive subject blocks receipt replay',async()=>{await q('update public.memberships set active=false where user_id=$1',[U]);await fails(()=>send(P,id,'  Please finish this task  ',req),/active_teen_required/);await q('update public.memberships set active=true where user_id=$1',[U]);});
 await test('revocation blocks receipt replay',async()=>{await q('update public.memberships set active=false where user_id=$1',[P]);await fails(()=>send(P,id,'  Please finish this task  ',req),/parent_required/)});
 console.log(`RESULT ${count} passed; disposable PostgreSQL only; no hosted deployment or multi-connection race testing.`);
}finally{await db.close()}
