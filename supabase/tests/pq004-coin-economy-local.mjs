import { PGlite } from '@electric-sql/pglite';
import { pgcrypto } from '@electric-sql/pglite/contrib/pgcrypto';
import fs from 'node:fs/promises';

const db = new PGlite({ extensions: { pgcrypto } });
const sql = async path => db.exec(await fs.readFile(new URL(path, import.meta.url), 'utf8'));

try {
  await db.exec(`
    create role anon nologin;
    create role authenticated nologin;
    create role service_role nologin;
    create schema auth;
    create table auth.users(id uuid primary key,aud text,role text,is_anonymous boolean not null default false);
    create function auth.jwt() returns jsonb language sql stable as
      $$select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb$$;
    create function auth.uid() returns uuid language sql stable as $$select (auth.jwt()->>'sub')::uuid$$;
    grant usage on schema public,auth to anon,authenticated;
  `);

  const migrations = await fs.readdir(new URL('../migrations/', import.meta.url));
  for (const migration of migrations.filter(name => name.endsWith('.sql')).sort()) {
    await sql('../migrations/' + migration);
  }
  for (const upgrade of [
    'phase12-parent-rewards-upgrade.sql',
    'phase12-teen-rewards-upgrade.sql',
    'phase12-family-trial-repairs.sql',
    'phase12-repeatable-privileges.sql',
    'phase12-warrior-girl-achievement.sql',
    'phase12-v2-coin-economy.sql',
  ]) {
    await sql('../' + upgrade);
  }

  await sql('./pq004-coin-economy-rollback.local.sql');
  console.log('PQ004 coin economy checks passed.');
} catch (error) {
  console.error(error.message, error.detail ?? '', error.where ?? '');
  process.exitCode = 1;
} finally {
  await db.close();
}
