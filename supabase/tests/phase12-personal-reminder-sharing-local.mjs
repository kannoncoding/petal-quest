import { PGlite } from '@electric-sql/pglite';
import { pgcrypto } from '@electric-sql/pglite/contrib/pgcrypto';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import { randomUUID } from 'node:crypto';

const root = new URL('../', import.meta.url);
const db = new PGlite({ extensions: { pgcrypto } });
const apply = async name => db.exec(await fs.readFile(new URL(name, root), 'utf8'));
const value = async (sql, args = []) => Object.values((await db.query(sql, args)).rows[0])[0];
const family = '10000000-0000-0000-0000-000000000000';
const parent = '10000000-0000-0000-0000-000000000001';
const secondParent = '10000000-0000-0000-0000-000000000002';
const teenUser = '10000000-0000-0000-0000-000000000003';
const teen = '11000000-0000-0000-0000-000000000003';
const outsideParent = '20000000-0000-0000-0000-000000000001';

async function asUser(user, fn) {
  await db.exec('begin; set local role authenticated');
  try {
    await db.query("select set_config('request.jwt.claims',$1,true)", [
      JSON.stringify({ sub: user, role: 'authenticated', is_anonymous: user === teenUser }),
    ]);
    const result = await fn();
    await db.exec('commit');
    return result;
  } catch (error) {
    await db.exec('rollback');
    throw error;
  }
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
  await apply('phase12-parent-notification-policy.sql');
  await apply('phase12-personal-reminder-sharing.sql');

  const list = user => asUser(user, async () => (
    await value('select public.list_personal_reminder_shares($1,$2)', [family, teen])
  ).reminders);
  const id = randomUUID();
  const save = (user, action, title, date, weekdays, request = randomUUID(), reminderId = id) => asUser(user, () => value(
    'select public.save_personal_reminder_share($1,$2,$3,$4,$5,$6,$7,$8,$9,$10)',
    [family, teen, reminderId, action, title, title === null ? null : '14:30', date, weekdays,
      title === null ? null : 'America/Costa_Rica', request],
  ));
  const creation = randomUUID();
  await db.query("insert into petal_private.family_devices(installation_id,user_id,family_id,app,token) values($1,$2,$3,'parent',$4)",
    [randomUUID(), parent, family, randomUUID()]);
  assert.deepEqual(await list(parent), []);
  await assert.rejects(list(outsideParent), /parent_access_required/);
  await assert.rejects(list(teenUser), /permanent_identity_required/);
  await assert.rejects(save(parent, 'create', 'Draft', '2026-12-09', []), /teen_owner_required/);
  await assert.rejects(save(teenUser, 'create', 'Draft', '2026-12-09', [3]), /invalid_personal_reminder_schedule/);
  await assert.rejects(save(teenUser, 'create', 'Draft', null, []), /invalid_personal_reminder_schedule/);
  for (let attempt = 0; attempt < 2; ++attempt) {
    assert.equal((await save(teenUser, 'create', 'One-off reminder', '2026-12-09', [], creation)).request_id, creation);
  }
  assert.deepEqual(await list(parent), [{
    id, title: 'One-off reminder', local_time: '14:30:00', local_date: '2026-12-09',
    weekdays: [], time_zone: 'America/Costa_Rica',
  }]);
  await save(teenUser, 'update', 'Recurring reminder', null, [1, 3]);
  assert.deepEqual(await list(secondParent), [{
    id, title: 'Recurring reminder', local_time: '14:30:00', local_date: null,
    weekdays: [1, 3], time_zone: 'America/Costa_Rica',
  }]);
  const [lease] = (await value('select public.claim_family_event_push()')).deliveries;
  const authorizeLease = () => value('select public.authorize_family_event_push($1,$2)', [lease.delivery_id, lease.lease_id]);
  const authorizeDisplay = () => asUser(parent, () =>
    value('select public.authorize_parent_family_notice_display($1)', [lease.event_id]));
  assert.equal((await authorizeLease()).authorized, true);
  assert.equal((await authorizeDisplay()).authorized, true);
  await save(teenUser, 'delete', null, null, []);
  assert.deepEqual(await list(parent), []);
  assert.equal((await authorizeLease()).authorized, false);
  assert.equal((await authorizeDisplay()).authorized, false);
  assert.deepEqual((await asUser(parent, () => value('select public.list_family_notices()'))).notices, []);
  assert.deepEqual((await value('select public.claim_family_event_push()')).deliveries, []);
  assert.equal(await value('select parent_alert_suppressed and expires_at<=clock_timestamp() from public.family_notices where event_id=$1',
    [lease.event_id]), true);
  assert.equal((await save(teenUser, 'create', 'One-off reminder', '2026-12-09', [], creation)).request_id, creation);
  assert.deepEqual(await list(parent), []);
  const delayedId = randomUUID();
  await save(teenUser, 'delete', null, null, [], randomUUID(), delayedId);
  await save(teenUser, 'create', 'Delayed create', '2026-12-09', [], randomUUID(), delayedId);
  assert.deepEqual(await list(parent), []);
  assert.equal(await value("select count(*)::int from petal_private.outbox where topic='personal_reminder.created'"), 1);
  const notices = await db.query(`select n.recipient_user_id,n.destination from public.family_notices n
    join petal_private.outbox e on e.id=n.source_event_id where e.topic='personal_reminder.created'
    order by n.recipient_user_id`);
  assert.deepEqual(notices.rows, [
    { recipient_user_id: parent, destination: 'routines' },
    { recipient_user_id: secondParent, destination: 'routines' },
  ]);
  await db.query('update public.memberships set active=false where user_id=$1', [parent]);
  await assert.rejects(list(parent), /parent_access_required/);
  console.log('PASS scoped listing, Teen-only writes, one-off/weekly schedules, one notice per Parent, and deletion with stale-request and pending-notice suppression.');
} finally {
  await db.close();
}
