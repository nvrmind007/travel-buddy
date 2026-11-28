// Emulator flow test (no browser): needs the Firebase emulators on 8080/9099 with the REAL rules and the seed loaded:
//   cd cloud/admin/tests/tmp && npx firebase-tools@13.35.1 emulators:start --only auth,firestore --project demo-xplore --config firebase.json   (JDK 11-17 on PATH)
//   node cloud/admin/tests/seed.mjs && node cloud/admin/tests/flow.mjs
// It signs in as staff through the Auth emulator's fake Google, then does what the dashboard does:
// sign a trip, encrypt it for the seeded phone key, write the inbox item, read it back, decrypt, verify the signature.
// It also checks the role rules the dashboard relies on (STAFF cannot promote a user or write a broadcast; ADMIN can).
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { webcrypto } from 'node:crypto';
import * as S from '../js/sign.js';
import { eciesEncrypt, eciesDecrypt } from '../js/ecies.js';
import { validateTrip, inboxTitle } from '../js/trip.js';
import { b64Encode } from '../js/b64.js';

const here = dirname(fileURLToPath(import.meta.url));
const FS = 'http://127.0.0.1:8080/v1/projects/demo-xplore/databases/(default)/documents';
let failed = 0;
const ok = (n, c, x = '') => { console.log((c ? 'PASS ' : 'FAIL ') + n + (x ? '  ' + x : '')); if (!c) failed++; };

async function signIn(email) {
  const idp = JSON.stringify({ sub: 'fake-' + email, email, email_verified: true });
  const r = await fetch('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=demo-key', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ postBody: 'providerId=google.com&id_token=' + encodeURIComponent(idp), requestUri: 'http://localhost', returnIdpCredential: true, returnSecureToken: true }) });
  return (await r.json()).idToken;
}
const hdr = (t) => ({ 'Content-Type': 'application/json', Authorization: 'Bearer ' + t });
const f = (v) => typeof v === 'boolean' ? { booleanValue: v } : typeof v === 'number' ? { integerValue: String(v) } : v instanceof Date ? { timestampValue: v.toISOString() } : { stringValue: String(v) };
const fields = (o) => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, f(v)]));
async function patch(token, path, obj, mask) {
  const q = mask ? '?' + mask.map((k) => 'updateMask.fieldPaths=' + k).join('&') : '';
  return fetch(`${FS}/${path}${q}`, { method: 'PATCH', headers: hdr(token), body: JSON.stringify({ fields: fields(obj) }) });
}
const get = (token, path) => fetch(`${FS}/${path}`, { headers: hdr(token) });

const staff = await signIn('staff@example.com'), admin = await signIn('admin@example.com'), owner = await signIn('owner@example.com');

// 1. trip: sign, encrypt, write, read, decrypt, verify (as STAFF)
const kp = await webcrypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
const priv = await S.importPrivateKey(new Uint8Array(await webcrypto.subtle.exportKey('pkcs8', kp.privateKey)));
const pub = await S.importPublicKey(b64Encode(new Uint8Array(await webcrypto.subtle.exportKey('spki', kp.publicKey))));
const tripText = readFileSync(join(here, '..', '..', '..', 'docs', 'itinerary-example.json'), 'utf8');
const v = validateTrip(tripText, Math.floor(Date.parse('2027-01-01') / 86400000));
const pkg = await S.makeTripPackage(priv, tripText);
const dev = await (await get(staff, 'devices/u-rohan')).json();
const cipher = await eciesEncrypt(dev.fields.publicKey.stringValue, pkg);
const w = await patch(staff, 'inbox/u-rohan/items/flow1', { kind: 'TRIP', title: inboxTitle(v.trip), cipher, createdAt: new Date(), status: 'new', expiresAt: new Date(Date.now() + 864e5) });
ok('STAFF can write an encrypted inbox item (real rules)', w.status === 200, String(w.status));
const back = await (await get(owner, 'inbox/u-rohan/items/flow1')).json();
ok('stored document holds only ciphertext and a short title', back.fields.cipher.stringValue === cipher && !JSON.stringify(back.fields).includes('Zermatt') && !JSON.stringify(back.fields).includes('Mehta'));
const devPriv = await webcrypto.subtle.importKey('pkcs8', Buffer.from(readFileSync(join(here, 'tmp', 'device-private.b64'), 'utf8'), 'base64'), { name: 'ECDH', namedCurve: 'P-256' }, false, ['deriveBits']);
const plain = await eciesDecrypt(devPriv, back.fields.cipher.stringValue);
const vp = await S.verifyTripPackage(plain, pub);
ok('phone side decrypts and the XPT1 signature verifies', plain === pkg && vp.ok && vp.text === tripText);

// 2. audit record by STAFF; readable by OWNER only
const a = await patch(staff, 'audit/flow-a1', { actorEmail: 'staff@example.com', action: 'inbox.send', target: 'u-rohan', detail: 'TRIP: x', at: new Date() });
ok('STAFF can append an audit record', a.status === 200);
ok('STAFF cannot read the audit log', (await get(staff, 'audit/flow-a1')).status === 403);
ok('OWNER can read the audit log', (await get(owner, 'audit/flow-a1')).status === 200);
ok('audit records cannot be changed', (await patch(owner, 'audit/flow-a1', { detail: 'edited' }, ['detail'])).status === 403);

// 3. role limits the UI hides
const userFull = { name: 'Asha Mehta', email: 'asha@example.com', phone: '+9100000005', country: 'in', tier: 'MEMBER', memberUntil: 99999, revoked: false, createdAt: new Date(), lastSeenAt: new Date(), termsAcceptedAt: new Date(), privacyAcceptedAt: new Date() };
ok('STAFF cannot make a user Member', (await patch(staff, 'users/u-asha', userFull)).status === 403);
ok('ADMIN can make a user Member', (await patch(admin, 'users/u-asha', userFull)).status === 200);
const bc = { title: 't', body: 'b', audience: 'ALL', country: '', createdAt: new Date() };
ok('STAFF cannot write a broadcast', (await patch(staff, 'broadcasts/flow-b', bc)).status === 403);
ok('ADMIN can write a broadcast', (await patch(admin, 'broadcasts/flow-b', bc)).status === 200);
ok('ADMIN cannot read staff list', (await get(admin, 'admins/staff@example.com')).status === 403);
ok('OWNER can read staff list', (await get(owner, 'admins/staff@example.com')).status === 200);
ok('ADMIN cannot read key records', (await get(admin, 'keyrecords/x')).status === 403);

console.log(failed ? '\n' + failed + ' FAILED' : '\nFlow checks passed.');
process.exit(failed ? 1 : 0);
