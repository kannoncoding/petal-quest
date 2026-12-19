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
const val=async(sql,args=[])=>Object.values((await q(sql,args)).rows[0]??{})[0];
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

 await db.exec('set session_replication_role=replica');
 const original=randomUUID();
 await q("insert into public.task_occurrences(id,family_id,definition_id,teen_id,rule_version_id,local_date,points_snapshot,title_snapshot) select $1,$2,d.id,$3,r.id,(clock_timestamp() at time zone 'America/Costa_Rica')::date-40,10,'Preserved synthetic snapshot' from public.task_definitions d join public.rule_versions r on r.definition_id=d.id where d.id='13000000-0000-0000-0000-000000000001'",[original,F,T]);
 await q("insert into public.wallet_events(family_id,teen_id,source_key,coin_delta) values($1,$2,'preserved-synthetic-opening',3)",[F,T]);
 await q("insert into public.day_results values($1,$2,(clock_timestamp() at time zone 'America/Costa_Rica')::date-40,clock_timestamp(),clock_timestamp())",[F,T]);
 await db.exec('set session_replication_role=origin');
 const snapshot=()=>val("select md5(jsonb_build_array((select coalesce(jsonb_agg(to_jsonb(t)),'[]') from public.task_occurrences t),(select coalesce(jsonb_agg(to_jsonb(t)),'[]') from public.wallet_events t),(select coalesce(jsonb_agg(to_jsonb(t)),'[]') from public.day_results t))::text)");
 const before=await snapshot();
 await db.exec(await fs.readFile(path.join(root,'phase12-parent-rewards-upgrade.sql'),'utf8'));
 await db.exec(await fs.readFile(path.join(root,'phase12-teen-rewards-upgrade.sql'),'utf8'));
 await q("insert into public.parent_reward_states(family_id,teen_id,active_keys,skincare_active) values($1,$2,array['make_up_stylist','youtube'],false)",[F,T]);

 await db.exec(await fs.readFile(path.join(root,'phase12-family-trial-repairs.sql'),'utf8'));
 const latest=()=>val('select petal_private.latest_vacation_version($1)',[F]);
 const insert=async(days,enabled=true)=>{const id=randomUUID();await q("insert into public.vacation_policy_versions(id,family_id,effective_from,enabled,created_by) values($1,$2,(clock_timestamp() at time zone 'America/Costa_Rica')::date+$3::integer,$4,$5)",[id,F,days,enabled,P]);return id};
 const cancel=(user,id,version,req=randomUUID(),family=F)=>as(user,()=>rpc('cancel_vacation_change',[family,id,version,req]));
 const first=await insert(3),second=await insert(5,false),req=randomUUID();let receipt;
 await test('future transition cancellation is audited and retryable',async()=>{receipt=await cancel(P,first,second,req);assert.equal(receipt.request_id,req);assert.deepEqual(await cancel(P,first,second,req),receipt);assert.equal(await val('select count(*)::int from public.vacation_policy_cancellations'),1);assert.equal(await val('select cancelled_by from public.vacation_policy_cancellations'),P)});
 await test('Make Up stylist merges into SkinCare preserving active OR and audit',async()=>{const state=await val('select to_jsonb(s) from public.parent_reward_states s where family_id=$1 and teen_id=$2',[F,T]);assert.equal(state.skincare_active,true);assert.deepEqual(state.active_keys,['youtube']);assert.equal(state.version,1);assert.equal(await val("select count(*)::int from petal_private.parent_reward_catalogue_merges"),1)});
 await test('metadata hides only individually cancelled transition',async()=>{const m=await val('select petal_private.vacation_metadata($1)',[F]);assert.equal(m.schedule.length,1);assert.equal(m.schedule[0].id,second);assert.equal(m.latest_version,receipt.latest_version)});
 await test('stale parent version rejected',()=>fails(()=>cancel(P2,second,second),/stale_vacation_policy/));
 await test('unbound and Teen identities denied',async()=>{await fails(()=>cancel(B,second,receipt.latest_version),/parent_required/);await fails(()=>cancel(U,second,receipt.latest_version),/permanent_identity_required|parent_required/)});
 await test('cross-family transition hidden',()=>fails(()=>cancel(P,randomUUID(),receipt.latest_version),/vacation_change_not_found/));
 await test('today and past transitions cannot be cancelled',async()=>{for(const days of [0,-1]){const id=await insert(days);await fails(()=>cancel(P,id,id),/future_vacation_change_required/)}});
 await test('end vacation accepts cancellation-aware optimistic version',async()=>{const version=await latest();const future=await val("select ((clock_timestamp() at time zone 'America/Costa_Rica')::date+10)::text");await as(P,()=>rpc('end_vacation_mode',[F,future,version,randomUUID()]));const id=await latest();const r=await cancel(P,id,id);await as(P,()=>rpc('end_vacation_mode',[F,future,r.latest_version,randomUUID()]))});
 await test('automatic fallback survives cancellation',async()=>{await q('delete from public.vacation_policy_versions where family_id=$1 and id not in (select change_id from public.vacation_policy_cancellations)',[F]);assert.equal(await val("select petal_private.is_vacation($1,date '2099-01-01')",[F]),true)});
 await test('RLS and direct writes protected',async()=>{await fails(()=>as(P,()=>q('delete from public.vacation_policy_cancellations')),/permission denied/);assert.equal((await as(B,()=>q('select * from public.vacation_policy_cancellations'))).rows.length,0)});
 await test('revoked parent cannot replay a receipt',async()=>{await q('update public.memberships set active=false where user_id=$1',[P]);await fails(()=>cancel(P,first,second,req),/parent_required/)});
 await test('authoritative occurrence day and wallet snapshots unchanged',async()=>assert.equal(await snapshot(),before));

 // Additional synthetic history fixtures bypass write triggers to isolate the derived policy.
 await q('update public.memberships set active=true where user_id=$1',[P]);
 const freeze=()=>val('select petal_private.coin_freeze($1,$2)',[F,T]);
 await test('no explicit failure is unfrozen and catalogue has fourteen ordinary identities',async()=>{assert.equal((await freeze()).frozen,false);const c=(await q('select * from petal_private.parent_reward_catalogue()')).rows;assert.equal(c.length,14);assert(c.some(x=>x.key==='google_chrome'));assert(!c.some(x=>x.key==='make_up_stylist'));assert.equal((await as(U,()=>rpc('get_teen_rewards',[]))).coin_freeze.frozen,false)});
 const today=await val("select (clock_timestamp() at time zone 'America/Costa_Rica')::date::text");
 const date=days=>val("select ((clock_timestamp() at time zone 'America/Costa_Rica')::date+$1::integer)::text",[days]);
 async function attitude(days,status,published=true,omit=false){
 const dt=await date(days);const weekend=await val("select extract(dow from $1::date)::integer in (0,6)",[dt]);
 const keys=weekend?['duty-we-001','duty-we-005','duty-we-014']:['duty-wd-001','duty-wd-004','duty-wd-014'];
 await db.exec('set session_replication_role=replica');
 try{for(const key of keys.slice(0,omit?2:3)){
 let d=await val('select id from public.task_definitions where family_id=$1 and catalogue_key=$2',[F,key]);if(!d){d=randomUUID();await q("insert into public.task_definitions(id,family_id,title,enabled,catalogue_key) values($1,$2,'Synthetic attitude',true,$3)",[d,F,key]);}
 let r=await val('select id from public.rule_versions where definition_id=$1 limit 1',[d]);if(!r){r=randomUUID();await q("insert into public.rule_versions(id,family_id,definition_id,version,points,weekdays,current_version,approved_source) values($1,$2,$3,1,15,array[0,1,2,3,4,5,6],true,'synthetic')",[r,F,d]);}
 const o=randomUUID();await q("insert into public.task_occurrences(id,family_id,definition_id,teen_id,rule_version_id,local_date,points_snapshot,title_snapshot) values($1,$2,$3,$4,$5,$6,15,'Synthetic attitude')",[o,F,d,T,r,dt]);
 if(status!=='open')await q('insert into public.submissions(family_id,occurrence_id,teen_id,status) values($1,$2,$3,$4)',[F,o,T,status]);
 }if(published)await q('insert into public.day_results values($1,$2,$3,clock_timestamp(),clock_timestamp())',[F,T,dt]);
 }finally{await db.exec('set session_replication_role=origin')}
 }
 await test('published unsubmitted attitudes do not initiate freeze',async()=>{await attitude(-20,'open');assert.equal((await freeze()).frozen,false)});
 await test('explicit failure starts freeze without wallet writes',async()=>{const n=await val('select count(*)::int from public.wallet_events');await attitude(-15,'rejected',false);const f=await freeze();assert.equal(f.frozen,true);assert.equal(f.days_remaining,7);assert.equal(await val('select count(*)::int from public.wallet_events'),n)});
 await test('six clean days remain frozen; missing day resets recovery',async()=>{for(let i=-14;i<=-9;i++)await attitude(i,'approved');assert.equal((await freeze()).clean_days,0);assert.equal((await freeze()).frozen,true)});
 await test('seven consecutive published clean days unlock and later missing dates do not refreeze',async()=>{for(let i=-8;i<=-2;i++)await attitude(i,'approved');assert.equal((await freeze()).frozen,false);assert.equal((await freeze()).days_remaining,0)});
 let reward,approvedReceipt;const approveId=randomUUID();
 await test('reward approval before new failure creates a replayable receipt',async()=>{reward=randomUUID();await q("insert into public.reward_requests(id,family_id,teen_id,title_snapshot,price_snapshot) values($1,$2,$3,'synthetic',1)",[reward,F,T]);await q("insert into public.wallet_events(family_id,teen_id,source_key,coin_delta) values($1,$2,'synthetic-opening',10)",[F,T]);approvedReceipt=await as(P,()=>rpc('approve_reward_request',[reward,approveId]));});
 await test('today explicit failure resets seven-day recovery immediately',async()=>{await attitude(0,'rejected',false);const f=await freeze();assert.equal(f.frozen,true);assert.equal(f.clean_days,0);assert.equal(f.last_failed_date,today);assert.equal(f.days_remaining,7)});
 await test('frozen reward request and fresh debit blocked; approved receipt still replays',async()=>{const r=randomUUID();await q("insert into public.reward_requests(id,family_id,teen_id,title_snapshot,price_snapshot) values($1,$2,$3,'synthetic',1)",[r,F,T]);const n=await val('select count(*)::int from public.wallet_events');await fails(()=>as(P,()=>rpc('approve_reward_request',[r,randomUUID()])),/attitude_coin_freeze/);await fails(()=>as(U,()=>rpc('request_reward',['reward-test',randomUUID()])),/attitude_coin_freeze/);assert.deepEqual(await as(P,()=>rpc('approve_reward_request',[reward,approveId])),approvedReceipt);assert.equal(await val('select count(*)::int from public.wallet_events'),n)});
 await test('dashboard adds failed attitude count and narrow reads agree',async()=>{const answer=await val('select petal_private.with_family_trial_state($1::jsonb)',[JSON.stringify({family_id:F,teen_id:T,day_summaries:[{local_date:today}]})]);assert.equal(answer.day_summaries[0].failed_attitude_count,3);assert.equal((await as(U,()=>rpc('get_teen_rewards',[]))).coin_freeze.frozen,true);await fails(()=>as(U,()=>q('select petal_private.coin_freeze($1,$2)',[F,T])),/permission denied/)});

 await test('unfinished today cannot advance but seventh finalized clean day today unlocks',async()=>{
 await attitude(-1,'approved');
 await db.exec('set session_replication_role=replica');
 try{await q("update public.submissions s set status=case when o.local_date=$3::date-7 then 'rejected' else 'approved' end from public.task_occurrences o where s.occurrence_id=o.id and o.family_id=$1 and o.teen_id=$2 and o.local_date>=$3::date-7",[F,T,today]);}finally{await db.exec('set session_replication_role=origin')}
 let f=await freeze();assert.equal(f.frozen,true);assert.equal(f.clean_days,6);assert.equal(f.days_remaining,1);
 await q('insert into public.day_results values($1,$2,$3,clock_timestamp(),clock_timestamp())',[F,T,today]);
 f=await freeze();assert.equal(f.frozen,false);assert.equal(f.clean_days,7);
 });
 await test('pending work cannot qualify a recovery day',async()=>{
 await db.exec('set session_replication_role=replica');try{await q("update public.submissions s set status='pending' from public.task_occurrences o where s.occurrence_id=o.id and o.family_id=$1 and o.local_date=$2::date",[F,today]);}finally{await db.exec('set session_replication_role=origin')}
 const f=await freeze();assert.equal(f.frozen,true);assert.equal(f.days_remaining,7);
 });

 await test('fourteen-item capacity permits restoring the fourteenth privilege',async()=>{
 const keys=(await q("select key from petal_private.parent_reward_catalogue() where key<>'google_photos'")).rows.map(x=>x.key);
 await q('update public.parent_reward_states set active_keys=$3 where family_id=$1 and teen_id=$2',[F,T,keys]);
 const dt=await date(-1);await db.exec('set session_replication_role=replica');await q("insert into public.daily_accounting(family_id,teen_id,local_date,revision,actual_score,protected_score,earned_xp,rule_snapshot) values($1,$2,$3,1,90,90,90,'{}')",[F,T,dt]);await db.exec('set session_replication_role=origin');
 const before=await as(P,()=>rpc('get_parent_rewards',[F,T]));assert.equal(before.day.restore_allowance,1);
 const after=await as(P,()=>rpc('apply_parent_daily_rewards',[F,T,dt,before.state_version,1,'google_photos',[],randomUUID(),null]));
 assert.equal(after.privileges.filter(x=>x.active).length,14);assert.equal(after.day.restore_allowance,0);
 });
 console.log(`RESULT ${count} passed; disposable local PostgreSQL only; multi-connection locking not verified.`);
}finally{await db.close()}
