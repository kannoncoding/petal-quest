import { PGlite } from '@electric-sql/pglite';
import { pgcrypto } from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import { randomUUID } from 'node:crypto';

// Disposable PostgreSQL only. No remote database or credentials.
const root = new URL('../', import.meta.url);
const db = new PGlite({ extensions: { pgcrypto } });
const q = (sql, args = []) => db.query(sql, args);
const value = async (sql, args = []) => Object.values((await q(sql, args)).rows[0])[0];
const apply = async name => db.exec(await fs.readFile(new URL(name, root), 'utf8'));
const family = '10000000-0000-0000-0000-000000000000';
const parent = '10000000-0000-0000-0000-000000000001';
const otherParent = '10000000-0000-0000-0000-000000000002';
const teenUser = '10000000-0000-0000-0000-000000000003';
const teen = '11000000-0000-0000-0000-000000000003';
const parentDevice = randomUUID();
const teenDevice = randomUUID();

async function asUser(user, fn) {
  await db.exec('begin; set local role authenticated');
  try {
    await q("select set_config('request.jwt.claims',$1,true)", [JSON.stringify({ sub: user })]);
    const result = await fn();
    await db.exec('commit');
    return result;
  } catch (error) {
    await db.exec('rollback');
    throw error;
  }
}

// Explicit notice insertion isolates the delivery policy from the independent source materializers.
async function event(topic, sourceId = randomUUID()) {
  return value(
    "insert into petal_private.outbox(family_id,topic,source_id,payload) values($1,$2,$3,'{}') returning id",
    [family, topic, sourceId],
  );
}
async function notice(source, recipient = parent, role = 'parent', destination = 'review') {
  const result = await q(
    `insert into public.family_notices(source_event_id,recipient_user_id,family_id,recipient_role,teen_id,destination,expires_at)
     values($1,$2,$3,$4,$5,$6,clock_timestamp()+interval '1 day') returning event_id`,
    [source, recipient, family, role, teen, destination],
  );
  return result.rows[0]?.event_id;
}
async function register(id, user, app) {
  await q(
    'insert into petal_private.family_devices(installation_id,user_id,family_id,app,token) values($1,$2,$3,$4,$5)',
    [id, user, family, app, randomUUID()],
  );
}

try {
  await db.exec(`create role anon nologin; create role authenticated nologin; create role service_role nologin; create schema auth;
  create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);
  create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
  create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
  grant usage on schema public,auth to anon,authenticated;`);
  const migrations = (await fs.readdir(new URL('migrations/', root))).filter(name => name.endsWith('.sql')).sort();
  for (const name of migrations) await apply('migrations/' + name);
  await apply('review/fixture.sql');
  await apply('phase12-task-reminder-upgrade.sql');
  await apply('phase12-reminder-review-upgrade.sql');
  await register(parentDevice, parent, 'parent');
  await register(teenDevice, teenUser, 'teen');

  const oldBlocked = await notice(await event('bonus.submitted'));
  const oldAllowed = await notice(await event('submission.pending'));
  const oldTeen = await notice(await event('reminder.reviewed'), teenUser, 'teen', 'routines');
  const oldDone = await notice(await event('day_appeal.requested'));
  const initial = (await value('select public.claim_family_event_push(20)')).deliveries;
  const oldLease = initial.find(row => row.event_id === oldBlocked);
  const doneLease = initial.find(row => row.event_id === oldDone);
  assert.equal((await value('select public.authorize_family_event_push($1,$2)', [oldLease.delivery_id, oldLease.lease_id])).authorized, true);
  await value('select public.complete_family_event_push($1,$2,true)', [doneLease.delivery_id, doneLease.lease_id]);

  await apply('phase12-parent-notification-policy.sql');
  assert.equal((await value('select public.authorize_family_event_push($1,$2)', [oldLease.delivery_id, oldLease.lease_id])).authorized, false);
  assert.equal(await value('select state from petal_private.family_notice_deliveries where id=$1', [oldLease.delivery_id]), 'dead');
  assert.equal(await value('select state from petal_private.family_notice_deliveries where id=$1', [doneLease.delivery_id]), 'done');
  assert.equal(await value('select count(*)::int from public.family_notices where event_id in ($1,$2)', [oldBlocked, oldDone]), 2);
  const parentRecovery = await asUser(parent, () => value('select public.list_family_notices()'));
  assert.deepEqual(parentRecovery.notices.map(row => row.event_id), [oldAllowed]);
  assert.equal(Object.hasOwn(parentRecovery.notices[0], 'parent_alert_suppressed'), false);
  const teenRecovery = await asUser(teenUser, () => value('select public.list_family_notices()'));
  assert.deepEqual(teenRecovery.notices.map(row => row.event_id), [oldTeen]);
  const display = (user, id) => asUser(user, async () => (
    await value('select public.authorize_parent_family_notice_display($1)', [id])
  ).authorized);
  assert.equal(await display(parent, oldAllowed), true);
  assert.equal(await display(parent, oldBlocked), false);
  assert.equal(await display(otherParent, oldAllowed), false);
  assert.equal(await display(teenUser, oldTeen), false);
  assert.equal(await value("select has_function_privilege('anon','public.authorize_parent_family_notice_display(uuid)','execute')"), false);
  console.log('PASS past leases, receipt/history retention, recipient-specific recovery');

  for (const topic of ['submission.pending', 'submission.resubmitted', 'reward.requested', 'personal_reminder.created']) {
    assert.ok(await notice(await event(topic)), topic);
  }
  for (const topic of ['reminder.submitted', 'school.change_requested', 'bonus.submitted', 'day_appeal.requested', 'task.assigned']) {
    assert.equal(await notice(await event(topic)), undefined, topic);
  }
  for (const kind of ['achievement', 'privilege', 'cash']) {
    const source = await value(
      `insert into public.extra_outcome_requests(family_id,teen_id,kind,outcome_key,target_date,reason)
       values($1,$2,$3,'test',current_date,'test') returning id`,
      [family, teen, kind],
    );
    if (kind === 'cash') {
      const e = await event('extra_outcome.requested', source);
      assert.equal(await notice(e), undefined);
    } else {
      // The installed worker materializes legitimate extra-outcome sources on outbox insertion.
      const e = await event('extra_outcome.requested', source);
      assert.ok(await value('select event_id from public.family_notices where source_event_id=$1 and recipient_user_id=$2', [e, parent]));
    }
  }
  console.log('PASS request allowlist and exclusions');

  const item = randomUUID();
  await q('insert into public.school_items(id,family_id,teen_id,title,created_by) values($1,$2,$3,$4,$5)', [item, family, teen, 'Synthetic school reminder', teenUser]);
  for (const [actor, action, allowed] of [[teenUser, 'create', true], [teenUser, 'complete', false], [parent, 'create', false]]) {
    const history = await value(
      'insert into public.school_item_history(family_id,teen_id,item_id,actor_id,action,request_id) values($1,$2,$3,$4,$5,$6) returning id',
      [family, teen, item, actor, action, randomUUID()],
    );
    const e = await event('school.item_saved', history);
    // Within the school term the original recipient resolver may already have created this notice.
    const existing = await value('select exists(select 1 from public.family_notices where source_event_id=$1 and recipient_user_id=$2)', [e, parent]);
    assert.equal(existing || Boolean(await notice(e, parent, 'parent', 'school')), allowed);
  }
  const pending = (await value('select public.claim_family_event_push(20)')).deliveries;
  assert.ok(pending.length > 0);
  assert.ok(!pending.some(row => [oldBlocked, oldDone].includes(row.event_id)));
  for (const row of pending) {
    assert.equal((await value('select public.authorize_family_event_push($1,$2)', [row.delivery_id, row.lease_id])).authorized, true);
  }
  console.log('PASS Teen school creation and worker claims');
} finally {
  await db.close();
}
