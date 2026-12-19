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
 await test('parent cannot impersonate Teen completion',()=>fails(()=>act(P,'routine',version,'submit',0),/teen_owner_required/));
 await test('other-family identity denied',()=>fails(()=>act(B,'routine',version,'submit',0),/family_access_required/));
 await test('Teen cannot review own completion',()=>fails(()=>act(U,'routine',version,'approved',0),/parent_required/));
 await test('past and future submissions cannot rewrite history',async()=>{await fails(()=>act(U,'routine',version,'submit',0,randomUUID(),old),/reminder_today_required/);await fails(()=>act(U,'routine',version,'submit',0,randomUUID(),next),/reminder_today_required/)});
 let submitted;const request=randomUUID();
 await test('routine submission captures immutable source and date with idempotent receipt',async()=>{submitted=await act(U,'routine',version,'submit',0,request);assert.equal(submitted.review.status,'submitted');assert.equal(submitted.review.source_version,1);assert.equal(submitted.review.local_date,today);assert.deepEqual(await act(U,'routine',version,'submit',0,request),submitted)});
 await test('same key different payload denied',()=>fails(()=>act(U,'routine',version,'submit',0,request,today,'changed'),/idempotency_payload_conflict/));
 await test('list exposes review and cross-family reads denied',async()=>{assert.equal((await as(P,()=>rpc('list_reminder_reviews',[F,T,old,today]))).reviews.length,1);await fails(()=>as(B,()=>rpc('list_reminder_reviews',[F,T,old,today])),/family_access_required/)});
 await test('stale revisions block second parent and duplicate submissions',async()=>{await fails(()=>act(P,'routine',version,'approved',0),/stale_reminder/);await fails(()=>act(U,'routine',version,'submit',1),/reminder_not_submittable/)});
 await test('return then Teen resubmission then approval advances revisions',async()=>{assert.equal((await act(P,'routine',version,'returned',1)).review.version,2);assert.equal((await act(U,'routine',version,'submit',2)).review.version,3);assert.equal((await act(P,'routine',version,'approved',3)).review.version,4);await fails(()=>act(P2,'routine',version,'rejected',3),/stale_reminder/);await fails(()=>act(U,'routine',version,'submit',4),/reminder_not_submittable/)});
 await test('school legacy completion submits, suppresses reminders and retries exactly',async()=>{const req=randomUUID();const args=[F,T,school,'complete',null,1,req,null];const receipt=await as(U,()=>rpc('school_item_action',args));assert.equal(receipt.review.status,'submitted');assert.equal(receipt.item.completed,true);assert.deepEqual(await as(U,()=>rpc('school_item_action',args)),receipt)});
 await test('school Return resumes reminder; Excuse suppresses without XP',async()=>{await act(P,'school',school,'returned',1);assert.equal(await val('select completed from public.school_items where id=$1',[school]),false);await act(U,'school',school,'submit',2);await act(P,'school',school,'excused',3);assert.equal(await val('select completed from public.school_items where id=$1',[school]),true)});
 await test('new status tables are RLS protected and directly immutable',async()=>{await fails(()=>as(U,()=>q("update public.reminder_reviews set status='approved'")),/permission denied/);await fails(()=>as(P,()=>q('delete from public.reminder_review_history')),/permission denied/);assert.equal((await as(B,()=>q('select * from public.reminder_reviews'))).rows.length,0);await fails(()=>as(U,()=>rpc('school_item_action_before_reminder_review',[F,T,school,'complete',null,1,randomUUID(),null])),/permission denied/)});
 await test('immutable audit sources create correctly routed notices once',async()=>{const history=await val('select count(*)::int from public.reminder_review_history');assert.equal(await val("select count(*)::int from petal_private.outbox where topic in ('reminder.submitted','reminder.reviewed')"),history);assert.equal(await val("select count(*)::int from public.family_notices n join petal_private.outbox e on n.source_event_id=e.id where e.topic='reminder.submitted' and n.recipient_role<>'parent'"),0);assert.equal(await val("select count(*)::int from public.family_notices n join petal_private.outbox e on n.source_event_id=e.id where e.topic='reminder.reviewed' and n.recipient_role<>'teen'"),0);assert.ok(await val("select count(*)::int from public.family_notices n join petal_private.outbox e on n.source_event_id=e.id where e.topic='reminder.submitted'")>0)});
 await test('no score, task, wallet or day facts created',async()=>{for(const table of ['xp_events','wallet_events','day_results','task_occurrences','submissions','decisions'])assert.equal(await val(`select count(*)::int from public.${table}`),0)});
 await test('revoked Teen and inactive subject denied',async()=>{await q('update public.memberships set active=false where user_id=$1',[U]);await fails(()=>as(U,()=>rpc('list_reminder_reviews',[F,T,old,today])),/family_access_required/);await fails(()=>act(P,'routine',version,'rejected',4),/active_teen_required/)});
 console.log(`RESULT ${count} passed; local disposable PostgreSQL only. Multi-connection locking and hosted deployment not verified.`);
}finally{await db.close()}
