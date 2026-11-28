import test from 'node:test';
import assert from 'node:assert/strict';
import { webcrypto } from 'node:crypto';
import { can, visibleNav, promotionFields, NEVER_DAY, userMembership } from '../js/perms.js';
import { encryptKeyBackup, decryptKeyBackup } from '../js/backup.js';
import { normalizeConfig, demoConfig } from '../config.js';

test('role permissions match the contract', () => {
  for (const a of ['users.tier', 'broadcast', 'appupdate', 'staff', 'keyrecords', 'audit', 'trips.send', 'leads']) assert.equal(can('OWNER', a), true, a);
  for (const a of ['users.tier', 'users.revoke', 'trips.send', 'broadcast', 'appupdate', 'leads']) assert.equal(can('ADMIN', a), true, a);
  for (const a of ['staff', 'keyrecords', 'audit']) assert.equal(can('ADMIN', a), false, a);
  for (const a of ['users.view', 'trips.send', 'leads']) assert.equal(can('STAFF', a), true, a);
  for (const a of ['users.tier', 'users.revoke', 'broadcast', 'appupdate', 'staff', 'keyrecords', 'audit', 'offline.codes']) assert.equal(can('STAFF', a), false, a);
  assert.equal(can('NOBODY', 'users.view'), false);
  assert.deepEqual(visibleNav('STAFF').map((x) => x[0]), ['home', 'users', 'trips', 'leads', 'settings', 'help']);
  assert.ok(visibleNav('OWNER').some((x) => x[0] === 'audit'));
  assert.ok(!visibleNav('ADMIN').some((x) => x[0] === 'staff'));
});

test('promotion fields and membership state', () => {
  assert.deepEqual(promotionFields('365', 20000), { tier: 'MEMBER', memberUntil: 20365, revoked: false });
  assert.equal(promotionFields('never', 20000).memberUntil, NEVER_DAY);
  assert.throws(() => promotionFields('0', 1)); assert.throws(() => promotionFields('abc', 1)); assert.throws(() => promotionFields('5000', 1));
  assert.equal(userMembership({ tier: 'EXPLORER' }, 5), 'explorer');
  assert.equal(userMembership({ tier: 'MEMBER', memberUntil: 4 }, 5), 'expired');
  assert.equal(userMembership({ tier: 'MEMBER', memberUntil: 5 }, 5), 'member');
  assert.equal(userMembership({ tier: 'MEMBER', memberUntil: NEVER_DAY }, 50000), 'member');
  assert.equal(userMembership({ tier: 'MEMBER', memberUntil: 9, revoked: true }, 5), 'revoked');
});

test('encrypted key backup round trip (PBKDF2 + AES-GCM)', async () => {
  const bytes = webcrypto.getRandomValues(new Uint8Array(138));
  const text = await encryptKeyBackup(bytes, 'correct horse battery', 'ab'.repeat(32), 1000);
  const j = JSON.parse(text);
  assert.equal(j.kdf, 'PBKDF2-SHA256');
  assert.ok(!text.includes(Buffer.from(bytes).toString('base64')));
  assert.deepEqual(await decryptKeyBackup(text, 'correct horse battery'), bytes);
  await assert.rejects(decryptKeyBackup(text, 'wrong passphrase!!'));
  await assert.rejects(encryptKeyBackup(bytes, 'short'));
  assert.ok((await encryptKeyBackup(bytes, 'correct horse battery')).includes('"iterations": 210000'));
});

test('config normalising accepts flat and nested shapes; demo uses demo-xplore', () => {
  const a = normalizeConfig({ projectId: 'p', apiKey: 'k', workerUrl: 'https://w.example/' }, 't');
  assert.equal(a.workerUrl, 'https://w.example');
  assert.equal(a.firebase.authDomain, 'p.firebaseapp.com');
  const b = normalizeConfig({ firebase: { projectId: 'q', apiKey: 'k2', authDomain: 'x.y' }, worker: { url: 'https://z' } }, 't');
  assert.equal(b.projectId, 'q'); assert.equal(b.workerUrl, 'https://z');
  assert.throws(() => normalizeConfig({}, 't'));
  assert.equal(demoConfig(new URLSearchParams('emulator=1')).projectId, 'demo-xplore');
});
