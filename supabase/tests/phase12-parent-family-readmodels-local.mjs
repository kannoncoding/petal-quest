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
 month=await val("select date_trunc('month',current_timestamp at time zone 'America/Costa_Rica')::date::text");
 const prior=await val('select ($1::date-1)::text',[month]);
 await test('empty current month is unavailable rather than a zero score',async()=>{const s=await stats();assert.equal(s.avg_score,null);assert.equal(s.published_days,0);assert.deepEqual(s.least_done_optional,[]);assert.deepEqual(s.least_requested_privileges,[]);assert.equal(s.has_requests,false);assert.equal(s.period_start,month)});
 await test('anonymous, permanent Teen, cross-family and anon SQL roles denied',async()=>{for(const u of [U,B]){await assert.rejects(()=>stats(u),/parent_required|identity/);await assert.rejects(()=>health(u),/parent_required|identity/)}await assert.rejects(()=>as(U,()=>rpc('get_parent_month_stats',[F,T]),false),/parent_required|identity/);assert.equal(await val("select has_function_privilege('anon','public.get_parent_month_stats(uuid,uuid)','execute')"),false);assert.equal(await val("select has_function_privilege('anon','public.get_parent_health_month(uuid,uuid,date)','execute')"),false)});
 async function day(date,score,published=true){await replica(async()=>{if(published)await q('insert into public.day_results values($1,$2,$3,$4,now()) on conflict do nothing',[F,T,date,published?new Date():null]);await q("insert into public.daily_accounting(family_id,teen_id,local_date,revision,actual_score,protected_score,earned_xp,rule_snapshot) values($1,$2,$3,(select coalesce(max(revision),0)+1 from public.daily_accounting where family_id=$1 and teen_id=$2 and local_date=$3),$4,$4,case when $4<85 then 0 when $4=100 then 200 else $4 end,'{}')",[F,T,date,score])})}
 await day(month,80);await day(month,90);await day(prior,10);
 await test('published average uses latest revision and excludes previous month and gaps',async()=>{const s=await stats();assert.equal(s.avg_score,90);assert.equal(s.published_days,1)});
 await test('exact owner script installs and both RPCs execute without optional archive tables',async()=>{
  assert.equal(await val("select to_regclass('public.tracker_import_days')::text"),null);
  assert.equal(await val("select to_regclass('public.tracker_import_batches')::text"),null);
  const s=await stats();assert.equal(s.avg_score,90);assert.equal(s.published_days,1);assert.equal(s.failed_attitude_days,0);
  assert.deepEqual((await health()).period_ranges,[]);
  assert.equal(await val("select to_regclass('public.tracker_import_days')::text"),null);
 });
 // Exercise the same read models with the actual installed archive schema too.
 // Only this disposable harness excludes hosted cron/reset preflight checks.
 await db.exec((await fs.readFile(path.join(root,'phase12-tracker-history-upgrade.sql'),'utf8')).replace(/do \$preflight\$[\s\S]*?\$preflight\$;/,''));
 const pending=await val('select ($1::date+1)::text',[month]);
 if(pending<=today){await day(pending,0,false);await test('pending forecast excluded',async()=>assert.equal((await stats()).avg_score,90))}
 const archive=randomUUID();await replica(async()=>{
  await q("insert into public.tracker_import_batches(id,family_id,teen_id,source_spreadsheet_id,source_label,source_hash,source_from,source_through,source_date_cutoff,approved_by_user_id,opening_earned_xp,opening_available_coins) values($1,$2,$3,'1GpYowblGnc-3ZOzwLs7HUgdnNQ67vT9ShnfrLAcmQ9Q','Synthetic',$4,'2026-10-01','2026-10-22','2026-10-22',$5,0,0)",[archive,F,T,'0'.repeat(64),P]);
  // Constraints retain their installed October scope; test clock-independent
  // current-month archive fixtures with a local-only constraint relaxation.
  const checks=(await q("select conname from pg_constraint where conrelid='public.tracker_import_days'::regclass and contype='c'")).rows;
  for(const {conname} of checks)if(conname.includes('local_date'))await db.exec(`alter table public.tracker_import_days drop constraint ${conname}`);
  await q("insert into public.tracker_import_days(batch_id,family_id,teen_id,local_date,recorded_score,score_source,task_details_available,tasks,source_reference) values($1,$2,$3,$4,1,'tracker',false,null,'synthetic overlap')",[archive,F,T,month]);
 });
 await test('native published score takes precedence over archive overlap',async()=>assert.equal((await stats()).avg_score,90));
 async function occurrence(key,date,points,status,correction=null){return replica(async()=>{let d=await val('select id from public.task_definitions where family_id=$1 and catalogue_key=$2',[F,key]);if(!d){d=randomUUID();await q('insert into public.task_definitions(id,family_id,title,catalogue_key) values($1,$2,$3,$4)',[d,F,'Snapshot '+key,key])}let r=await val('select id from public.rule_versions where definition_id=$1 limit 1',[d]);if(!r){r=randomUUID();await q("insert into public.rule_versions(id,family_id,definition_id,version,points,weekdays,current_version,approved_source) values($1,$2,$3,1,$4,array[0,1,2,3,4,5,6],true,'synthetic')",[r,F,d,Math.max(1,points)])}const o=randomUUID();await q('insert into public.task_occurrences(id,family_id,definition_id,teen_id,rule_version_id,local_date,points_snapshot,title_snapshot) values($1,$2,$3,$4,$5,$6,$7,$8)',[o,F,d,T,r,date,points,'Snapshot '+key]);if(status)await q('insert into public.submissions(family_id,occurrence_id,teen_id,status) values($1,$2,$3,$4)',[F,o,T,status]);if(correction)await q("insert into public.occurrence_corrections(family_id,teen_id,local_date,occurrence_id,outcome,reason,parent_user_id) values($1,$2,$3,$4,$5,'Synthetic correction',$6)",[F,T,date,o,correction,P]);return o})}
 await occurrence('duty-wd-007',month,1,'rejected','approved');await occurrence('duty-we-007',month,1,'approved');await occurrence('custom-small',month,2,null);await occurrence('not-optional',month,5,null);
 await test('optional rankings use snapshot weights, approved corrections and merged weekday/weekend identities',async()=>{const s=await stats();const x=s.least_done_optional.find(x=>x.key==='duty-007');assert.equal(x.completed,2);assert.equal(x.eligible,2);assert.equal(x.completion_rate,1);assert.equal(s.least_done_optional[0].key,'custom-small');assert(!s.least_done_optional.some(x=>x.key==='not-optional'));assert.equal(x.title,'Snapshot duty-wd-007')});
 const weekend=await val('select extract(dow from $1::date)::integer in (0,6)',[month]);await occurrence(weekend?'duty-we-001':'duty-wd-001',month,15,'rejected');await occurrence(weekend?'duty-we-005':'duty-wd-004',month,15,'rejected');
 await test('explicit failed attitudes count unique dates',async()=>assert.equal((await stats()).failed_attitude_days,1));
 if(today!==month&&today!==pending){
  await replica(()=>q("insert into public.tracker_import_days(batch_id,family_id,teen_id,local_date,recorded_score,score_source,task_details_available,tasks,source_reference) values($1,$2,$3,$4,70,'tracker',true,$5,'synthetic explicit tasks')",[archive,F,T,today,JSON.stringify([{order:7,title:'Historical optional snapshot',points:1,completed:false},{order:8,title:'Unknown weight',completed:true},{order:1,title:'1st Attitude Check',points:15,completed:false}])]));
  await test('archive scores and exact optional weights participate without inventing absent weights or explicit failures',async()=>{const s=await stats();assert.equal(s.avg_score,80);assert.equal(s.published_days,2);const a=s.least_done_optional.find(x=>x.key==='duty-007');assert.equal(a.eligible,3);assert.equal(a.completed,2);assert.equal(s.least_done_optional.length,2);assert.equal(s.failed_attitude_days,1)});
 }
 await replica(()=>q("insert into public.extra_outcome_requests(family_id,teen_id,kind,outcome_key,target_date,status,created_at) values($1,$2,'privilege','privilege-001',$3,'declined',($4::date::timestamp at time zone 'America/Costa_Rica')),($1,$2,'privilege','privilege-001',$3,'confirmed',($4::date::timestamp at time zone 'America/Costa_Rica')),($1,$2,'privilege','privilege-002',$4,'cancelled',($4::date::timestamp at time zone 'America/Costa_Rica')-interval '1 second')",[F,T,prior,month]));
 await test('actual privilege requests use Costa Rica creation month, all statuses and legacy catalogue keys',async()=>{const s=await stats();assert.equal(s.most_requested_privileges[0].key,'privilege-001');assert.equal(s.most_requested_privileges[0].count,2);assert.notEqual(s.most_requested_privileges[0].title,'privilege-001');assert(s.least_requested_privileges.every(x=>x.count===0));assert(s.least_requested_privileges.every(x=>x.key.startsWith('privilege-')))});
 await replica(()=>q("insert into public.extra_outcome_requests(family_id,teen_id,kind,outcome_key,target_date,status,created_at,catalogue_snapshot) values($1,$2,'privilege','retired-key',$3,'declined',now(),'{\"title\":\"Saved privilege title\"}'),($1,$2,'privilege','other-retired-key',$3,'declined',now(),'{}')",[F,T,today]));
 await test('historical request titles use saved snapshots and readable fallback',async()=>{const s=await stats();assert.equal(s.most_requested_privileges.find(x=>x.key==='retired-key').title,'Saved privilege title');assert.equal(s.most_requested_privileges.find(x=>x.key==='other-retired-key').title,'Previously requested privilege')});
 const I=randomUUID(),G=randomUUID();
 await q('insert into public.health_installations(installation_id,user_id,family_id,teen_id,enrollment_generation) values($1,$2,$3,$4,$5)',[I,U,F,T,G]);
 await q('insert into public.period_date_ranges values($1,$2,$3,$4,$5,$6,$7,null)',[I,U,G,randomUUID(),F,T,prior]);
 await q('insert into public.period_date_ranges values($1,$2,$3,$4,$5,$6,$7,$8)',[I,U,G,randomUUID(),F,T,prior,month]);
 await q('insert into petal_private.health_alert_recipients(installation_id,target_user_id,enrollment_generation,family_id,recipient_user_id,local_date) values($1,$2,$3,$4,$5,$6)',[I,U,G,F,P,today]);
 await test('health exposes only shared date ranges and own-recipient generic alert dates',async()=>{const h=await health();assert.equal(h.period_ranges.length,2);assert(h.period_ranges.every(x=>x.start_date===month));assert.equal(h.period_ranges.find(x=>x.ongoing).end_date,today);assert.equal(h.period_ranges.find(x=>!x.ongoing).end_date,month);assert.deepEqual(h.high_pain_dates,[today]);assert.deepEqual((await health(P2)).high_pain_dates,[]);assert.equal(h.shared_status_available,true);assert.equal(h.installations.length,1);assert.equal(h.installations[0].installation_id,I);assert(!JSON.stringify(h).includes('pain_level'));assert(!JSON.stringify(h).includes('notes'))});
 const futureMonth=await val("select ($1::date+interval '1 month')::date::text",[month]);
 await test('future month reveals no dates',async()=>{const h=await health(P,futureMonth);assert.deepEqual(h.period_ranges,[]);assert.deepEqual(h.high_pain_dates,[])});
 await test('revoked recipient cannot read formerly shared dates',async()=>{await q('update public.memberships set active=false where user_id=$1',[P]);await assert.rejects(()=>health(),/parent_required/);await q('update public.memberships set active=true where user_id=$1',[P])});
 await test('month must start on first day',async()=>await assert.rejects(()=>health(P,prior),/invalid_month_start/));
 await test('stale generation dates are hidden',async()=>{await replica(()=>q('update public.health_installations set enrollment_generation=$1 where installation_id=$2',[randomUUID(),I]));const h=await health();assert.deepEqual(h.period_ranges,[]);assert.deepEqual(h.high_pain_dates,[])});
 await test('revoked Teen removes scoped access',async()=>{await q('update public.memberships set active=false where user_id=$1',[U]);await assert.rejects(()=>stats(),/active_teen_required/);await assert.rejects(()=>health(),/active_teen_required/);await q('update public.memberships set active=true where user_id=$1',[U])});
 const snapshot=()=>val("select md5(jsonb_build_array((select coalesce(jsonb_agg(to_jsonb(x)),'[]') from public.task_occurrences x),(select coalesce(jsonb_agg(to_jsonb(x)),'[]') from public.daily_accounting x),(select coalesce(jsonb_agg(to_jsonb(x)),'[]') from public.wallet_events x),(select coalesce(jsonb_agg(to_jsonb(x)),'[]') from public.extra_outcome_requests x))::text)");
 await test('repeated reads leave historical facts and wallets unchanged',async()=>{const before=await snapshot();await stats();await health();await stats();assert.equal(await snapshot(),before)});
 await test('revoked Parent cannot read either model',async()=>{await q('update public.memberships set active=false where user_id=$1',[P]);await assert.rejects(()=>stats(),/parent_required/);await assert.rejects(()=>health(),/parent_required/)});
 console.log(`RESULT ${count} passed; disposable synthetic local PostgreSQL only.`);
}finally{await db.close()}
