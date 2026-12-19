import {PGlite} from '@electric-sql/pglite';
import {pgcrypto} from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import {randomUUID} from 'node:crypto';

const db=new PGlite({extensions:{pgcrypto}});
const query=(sql,args=[])=>db.query(sql,args);
const value=async(sql,args=[])=>Object.values((await query(sql,args)).rows[0])[0];
const sql=async file=>db.exec(await fs.readFile(new URL('../'+file,import.meta.url),'utf8'));
const parent='10000000-0000-0000-0000-000000000001';
const otherParent='10000000-0000-0000-0000-000000000002';
const teenUser='10000000-0000-0000-0000-000000000003';
const family='10000000-0000-0000-0000-000000000000';
const teen='11000000-0000-0000-0000-000000000003';
const minutes={whatsapp:15,tv_30mins:30,youtube_music:30,youtube:15};

async function rpc(user,name,args=[]) {
 await db.exec('begin;set local role authenticated');
 try {
  await query("select set_config('request.jwt.claims',$1,true)",[JSON.stringify({sub:user,role:'authenticated',is_anonymous:user===teenUser})]);
  const result=await value('select public.'+name+'('+args.map((_,index)=>'$'+(index+1)).join(',')+')',args);
  await db.exec('commit');
  return result;
 } catch(error) {
  await db.exec('rollback');
  throw error;
 }
}

try {
 await db.exec(`create role anon nologin;create role authenticated nologin;create role service_role nologin;create schema auth;
 create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);
 create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
 create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
 grant usage on schema public,auth to anon,authenticated;`);
 const migrations=await fs.readdir(new URL('../migrations',import.meta.url));
 for(const file of migrations.filter(name=>name.endsWith('.sql')).sort()) await sql('migrations/'+file);
 await sql('review/fixture.sql');
 await sql('phase12-parent-rewards-upgrade.sql');
 await sql('phase12-teen-rewards-upgrade.sql');
 await sql('phase12-family-trial-repairs.sql');
 const activeKeys=(await query('select key from petal_private.parent_reward_catalogue() order by sort_order')).rows.map(row=>row.key);
 await query('insert into public.parent_reward_states (family_id,teen_id,active_keys) values($1,$2,$3)',[family,teen,activeKeys]);
 const day=await value("select ((clock_timestamp() at time zone 'America/Costa_Rica')::date-1)::text");
 const prior=await value('select ($1::date-1)::text',[day]);
 const older=await value('select ($1::date-2)::text',[day]);
 await query(`insert into public.parent_reward_applications (family_id,teen_id,local_date,revision,protected_score,restore_key,loss_keys,cash_colones,actor_id,request_id)
 values($1,$2,$3,1,90,'youtube','{}',0,$4,$5)`,[family,teen,older,parent,randomUUID()]);
 await sql('phase12-repeatable-privileges.sql');

 const parentRewards=()=>rpc(parent,'get_parent_rewards',[family,teen]);
 const teenRewards=()=>rpc(teenUser,'get_teen_rewards');
 const apply=(user,version,revision,choice,request=randomUUID())=>rpc(user,'apply_parent_daily_rewards',[family,teen,day,version,revision,choice,[],request,null]);
 assert.equal((await parentRewards()).applications[0].grant_minutes,null);
 assert.equal((await teenRewards()).privileges.find(row=>row.key==='youtube').last_granted_for,null);
 await query(`insert into public.parent_reward_applications (family_id,teen_id,local_date,revision,protected_score,restore_key,loss_keys,cash_colones,actor_id,request_id,grant_minutes)
 values($1,$2,$3,1,90,'youtube','{}',0,$4,$5,15)`,[family,teen,prior,parent,randomUUID()]);
 assert.equal((await teenRewards()).privileges.find(row=>row.key==='youtube').last_granted_for,prior);

 await query("insert into public.day_results values($1,$2,$3,now(),now()+interval '1 day')",[family,teen,day]);
 async function result(revision,score) {
  await query(`insert into public.daily_accounting(family_id,teen_id,local_date,revision,actual_score,protected_score,earned_xp,conversion_history,rule_snapshot)
  values($1,$2,$3,$4,$5,$5,$6,false,'{}')`,[family,teen,day,revision,score,score===100?200:score]);
 }
 await result(1,89);
 assert.equal((await parentRewards()).day.restore_allowance,0);
 await assert.rejects(()=>apply(parent,0,1,'youtube'),/reward_restore_not_available/);
 await result(2,96);
 const available=await parentRewards();
 assert.equal(available.day.restore_allowance,1);
 assert.equal(available.coin_freeze.frozen,false);
 assert.deepEqual(Object.fromEntries(available.privileges.filter(row=>row.repeatable_minutes).map(row=>[row.key,row.repeatable_minutes])),minutes);
 assert(available.privileges.every(row=>row.active));
 await assert.rejects(()=>apply(parent,0,2,'walkman'),/reward_restore_selection_required/);
 await assert.rejects(()=>apply(parent,0,2,null),/reward_restore_selection_required/);
 await assert.rejects(()=>apply(teenUser,0,2,'youtube'),/parent_required|identity/);

 const request=randomUUID();
 const receipt=await apply(parent,0,2,'youtube',request);
 assert.equal(receipt.day.application.restore_key,'youtube');
 assert.equal(receipt.day.application.grant_minutes,15);
 assert.equal(receipt.day.application.cash_colones,500);
 assert.equal(receipt.skincare_active,true);
 assert.equal(receipt.history[0].grant_key,'youtube');
 assert.equal(receipt.history[0].grant_minutes,15);
 assert.equal(receipt.history[0].local_date,day);
 assert.deepEqual(receipt.history[0].before_state.active_keys,receipt.history[0].after_state.active_keys);
 assert.deepEqual(await apply(parent,0,2,'youtube',request),receipt);
 assert.equal((await apply(otherParent,0,2,'whatsapp')).day.application.restore_key,'youtube');
 assert.equal(await value('select count(*)::int from public.parent_reward_history'),1);
 assert.equal(await value('select count(*)::int from public.parent_reward_applications'),3);

 const self=await teenRewards();
 assert.equal(self.privileges.find(row=>row.key==='youtube').last_granted_for,day);
 assert.equal(self.coin_freeze.frozen,false);
 assert.equal(self.history,undefined);
 assert.equal(await value('select count(*)::int from public.wallet_events'),0);
 const manual=await rpc(parent,'set_parent_privilege',[family,teen,'youtube',false,1,'Synthetic loss',randomUUID()]);
 assert.equal(manual.history[0].grant_minutes,null);
 assert.equal(manual.privileges.find(row=>row.key==='youtube').active,false);
 assert.equal(manual.privileges.find(row=>row.key==='youtube').last_granted_for,day);
 await result(3,100);
 assert.equal((await parentRewards()).day.application_state,'needs_review');
 assert.equal((await apply(parent,2,3,'whatsapp')).day.application.restore_key,'youtube');
 console.log('PASS repeatable privileges, legacy history, authorization, replays, and cumulative outcomes');
} finally {
 await db.close();
}
