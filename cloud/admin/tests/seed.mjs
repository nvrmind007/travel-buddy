// Seeds the Firestore emulator (demo-xplore) with staff, users, a device, leads, a broadcast and appconfig.
//   node cloud/admin/tests/seed.mjs
// Uses the emulator's admin bypass ("Authorization: Bearer owner"), so it works with any rules.
import { webcrypto } from 'node:crypto';
import { writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const HOST = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080';
const base = `http://${HOST}/v1/projects/demo-xplore/databases/(default)/documents`;

function val(v) {
  if (v === null) return { nullValue: null };
  if (typeof v === 'boolean') return { booleanValue: v };
  if (typeof v === 'number') return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  if (v instanceof Date) return { timestampValue: v.toISOString() };
  return { stringValue: String(v) };
}
async function put(path, obj) {
  const fields = {}; for (const [k, v] of Object.entries(obj)) fields[k] = val(v);
  const r = await fetch(`${base}/${path}`, { method: 'PATCH', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer owner' }, body: JSON.stringify({ fields }) });
  if (!r.ok) throw new Error(path + ' ' + r.status + ' ' + await r.text());
}

const now = new Date(), day = Math.floor(Date.now() / 86400000);
for (const [email, role, name] of [['owner@example.com', 'OWNER', 'Olivia Owner'], ['admin@example.com', 'ADMIN', 'Adam Admin'], ['staff@example.com', 'STAFF', 'Sam Staff']])
  await put('admins/' + email, { role, name, active: true, createdAt: now, createdBy: 'seed' });

// a fake phone with a real P-256 key so Send trip can really encrypt
const kp = await webcrypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, true, ['deriveBits']);
const spki = Buffer.from(await webcrypto.subtle.exportKey('spki', kp.publicKey)).toString('base64');
const pkcs8 = Buffer.from(await webcrypto.subtle.exportKey('pkcs8', kp.privateKey)).toString('base64');
writeFileSync(join(dirname(fileURLToPath(import.meta.url)), 'tmp', 'device-private.b64'), pkcs8); // throw-away test key, git-ignored

const users = [['u-asha', 'Asha Mehta', 'asha@example.com', 'EXPLORER', 0, false, 'in'], ['u-rohan', 'Rohan Mehta', 'rohan@example.com', 'MEMBER', day + 200, false, 'in'],
  ['u-lena', 'Lena Keller', 'lena@example.com', 'MEMBER', day - 5, false, 'ch'], ['u-bad', 'Bad Actor', 'bad@example.com', 'EXPLORER', 0, true, 'ae']];
for (const [id, name, email, tier, memberUntil, revoked, country] of users)
  await put('users/' + id, { name, email, phone: '+910000000' + id.length, country, tier, memberUntil, revoked, createdAt: now, lastSeenAt: now, termsAcceptedAt: now, privacyAcceptedAt: now });
await put('devices/u-rohan', { publicKey: spki, fcmToken: 'fake-token-rohan', platform: 'android', appVersion: 31, updatedAt: now });
await put('leads/l1', { name: 'Priya Shah', phone: '+91 98200 11223', destination: 'Maldives', message: 'Honeymoon in March, 6 nights.', consent: true, createdAt: now, source: 'app' });
await put('leads/l2', { name: 'Tom Baker', phone: '+44 7700 900123', destination: 'Kerala', message: 'Family of 5.', consent: true, createdAt: new Date(Date.now() - 86400000), source: 'app' });
await put('broadcasts/b1', { title: 'Monsoon travel tips', body: 'Pack light rain jackets and keep documents dry.', audience: 'ALL', country: '', createdAt: now });
await put('appconfig/current', { latestVersionCode: 31, latestVersionName: '0.12.0', minVersionCode: 25, apkUrl: 'https://github.com/example/releases/download/v0.12.0/app.apk', notes: 'Rebrand and fixes.', updatedAt: now, contentVersion: 1, contentUrl: '' });
console.log('seeded');
