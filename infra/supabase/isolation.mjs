// Run only in disposable, in-memory PostgreSQL. No Supabase credentials.
import { PGlite } from '@electric-sql/pglite'
import { readFileSync } from 'node:fs'
import assert from 'node:assert/strict'
const db = new PGlite()
const a = '11111111-1111-4111-8111-111111111111'
const b = '22222222-2222-4222-8222-222222222222'
const table = 'public.user_preferences'
const rows = async () => (await db.query('select * from '+table)).rows
const denied = (sql,code='42501') => assert.rejects(db.query(sql),{code})
try {
  await db.exec(`create role anon; create role authenticated;
  create schema auth; grant usage on schema auth to authenticated;
  create table auth.users(id uuid primary key);
  insert into auth.users values ('${a}'), ('${b}');
  create function auth.uid() returns uuid language sql stable as
  $$ select nullif(current_setting('test.uid',true),'')::uuid $$;`)
  await db.exec(readFileSync(new URL('migrations/20261215140752_preferences.sql',import.meta.url),'utf8'))
  await db.exec('set role anon')
  await denied('select * from '+table)
  await db.exec(`set role authenticated; set test.uid='${a}';`)
  await denied(`insert into ${table}(user_id) values ('${b}')`)
  await db.exec(`insert into ${table}(user_id,preferences) values ('${a}', '{"theme":"dark"}')`)
  await denied(`update ${table} set user_id='${b}'`)
  for (const json of ['{"path":"test"}','{"theme":null}','{"resolution":"1080"}','[]'])
    await denied(`update ${table} set preferences='${json}'`, '23514')
  await db.exec(`set test.uid='${b}'`)
  assert.equal((await rows()).length,0)
  await db.exec(`delete from ${table}; update ${table} set preferences='{}'; insert into ${table}(user_id) values ('${b}');`)
  assert.equal((await rows()).length,1)
  await db.exec(`set test.uid='${a}'`)
  assert.equal((await rows())[0].preferences.theme,'dark')
  await db.exec(`update ${table} set preferences='{"resolution":1080}';`)
  assert.equal((await rows())[0].preferences.resolution,1080)
  await db.exec("set test.uid=''")
  assert.equal((await rows()).length,0)
  await db.exec(`reset role; delete from auth.users where id='${a}'`)
  assert.deepEqual((await rows()).map(r=>r.user_id),[b])
  console.log('PASS guest, two owners, missing identity, ID tampering, preference validation, cascade')
} finally { await db.close() }
