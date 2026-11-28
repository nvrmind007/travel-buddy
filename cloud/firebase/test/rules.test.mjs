// Run with: npm run test:rules (starts the Firestore emulator and runs this file). Contract v2.
import { test, before, after, beforeEach } from 'node:test';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, Timestamp } from 'firebase/firestore';

const here = path.dirname(fileURLToPath(import.meta.url));
const rules = readFileSync(path.join(here, '..', 'firestore.rules'), 'utf8');
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080').split(':');

let env;
before(async () => { env = await initializeTestEnvironment({ projectId: 'demo-xplore', firestore: { rules, host, port: Number(port) } }); });
after(async () => { await env.cleanup(); });

const now = () => Timestamp.now();
const adminDoc = (role, o = {}) => ({ role, name: role, active: true, createdAt: now(), createdBy: 'seed', ...o });
const user = (o = {}) => ({ name: 'Asha', email: 'asha@example.com', tier: 'EXPLORER', memberUntil: 0, revoked: false, createdAt: now(), termsAcceptedAt: now(), privacyAcceptedAt: now(), ...o });
const device = (o = {}) => ({ publicKey: 'M'.repeat(91), fcmToken: 'tok', platform: 'android', appVersion: 12, updatedAt: now(), ...o });
const inboxItem = (o = {}) => ({ kind: 'TRIP', title: 'Your Kerala trip', cipher: 'aaa.bbb.ccc', createdAt: now(), status: 'new', ...o });
const member = (o = {}) => ({ name: 'Asha', tier: 'MEMBER', issuedDay: 20000, expDay: 20365, revoked: false, note: '', createdAt: now(), ...o });
const broadcast = (o = {}) => ({ title: 'Hi', body: 'Hello', audience: 'ALL', country: '', createdAt: now(), ...o });
const appconfig = (o = {}) => ({ latestVersionCode: 13, latestVersionName: '0.13.0', minVersionCode: 10, apkUrl: 'https://x/y.apk', notes: 'n', updatedAt: now(), contentVersion: 1, contentUrl: 'https://x/c.json', ...o });
const lead = (o = {}) => ({ name: 'Ravi', phone: '+911234567890', destination: 'Goa', message: 'hi', consent: true, createdAt: now(), source: 'app', ...o });
const keyrec = (o = {}) => ({ label: 'Main signing key', fingerprint: 'a'.repeat(64), algo: 'ECDSA-P256', createdAt: now(), status: 'ACTIVE', holder: 'Owner', note: '', backupHint: 'USB in safe', ...o });
const audit = (email, o = {}) => ({ actorEmail: email, action: 'TIER_CHANGE', target: 'u1', detail: 'to MEMBER', at: now(), ...o });

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'admins/owner@xplore.test'), adminDoc('OWNER'));
    await setDoc(doc(db, 'admins/admin@xplore.test'), adminDoc('ADMIN'));
    await setDoc(doc(db, 'admins/staff@xplore.test'), adminDoc('STAFF'));
    await setDoc(doc(db, 'admins/gone@xplore.test'), adminDoc('ADMIN', { active: false }));
    await setDoc(doc(db, 'users/u1'), user({ email: 'asha@example.com' }));
    await setDoc(doc(db, 'users/u2'), user({ name: 'Ben', email: 'ben@example.com' }));
    await setDoc(doc(db, 'devices/u1'), device());
    await setDoc(doc(db, 'inbox/u1/items/i1'), inboxItem());
    await setDoc(doc(db, 'members/m1234567'), member());
    await setDoc(doc(db, 'broadcasts/b1'), broadcast());
    await setDoc(doc(db, 'revocations/m1234567'), { revokedAt: now(), reason: 'x' });
    await setDoc(doc(db, 'appconfig/current'), appconfig());
    await setDoc(doc(db, 'leads/l1'), lead());
    await setDoc(doc(db, 'keyrecords/k1'), keyrec());
    await setDoc(doc(db, 'audit/a1'), audit('owner@xplore.test'));
  });
});

const ctxOf = (uid, email, verified, provider) => env.authenticatedContext(uid, { ...(email ? { email, email_verified: verified } : {}), firebase: { sign_in_provider: provider } }).firestore();
const anon = () => ctxOf('anon1', null, false, 'anonymous');
const noauth = () => env.unauthenticatedContext().firestore();
const u1 = () => ctxOf('u1', 'asha@example.com', true, 'password');
const u2 = () => ctxOf('u2', 'ben@example.com', true, 'google.com');
const owner = () => ctxOf('o1', 'owner@xplore.test', true, 'password');
const adminR = () => ctxOf('a1', 'admin@xplore.test', true, 'google.com');
const staff = () => ctxOf('s1', 'staff@xplore.test', true, 'password');
const inactive = () => ctxOf('g1', 'gone@xplore.test', true, 'password');
const unverifiedOwner = () => ctxOf('o2', 'owner@xplore.test', false, 'password');
const stranger = () => ctxOf('x1', 'evil@example.com', true, 'password');

test('anonymous users get nothing private, unauthenticated too', async () => {
  for (const p of ['users/u1', 'devices/u1', 'inbox/u1/items/i1', 'members/m1234567', 'leads/l1', 'keyrecords/k1', 'audit/a1', 'admins/owner@xplore.test'])
    await assertFails(getDoc(doc(anon(), p)));
  await assertFails(setDoc(doc(anon(), 'leads/l9'), lead()));
  await assertFails(setDoc(doc(anon(), 'users/anon1'), user()));
  await assertFails(setDoc(doc(anon(), 'devices/anon1'), device()));
  await assertFails(getDoc(doc(noauth(), 'users/u1')));
  await assertSucceeds(getDoc(doc(anon(), 'broadcasts/b1'))); // public data stays public
});

test('staff identity: non-admin email, unverified email and inactive admin denied', async () => {
  await assertFails(getDoc(doc(stranger(), 'members/m1234567')));
  await assertFails(getDoc(doc(unverifiedOwner(), 'members/m1234567')));
  await assertFails(getDoc(doc(inactive(), 'members/m1234567')));
  await assertFails(setDoc(doc(stranger(), 'broadcasts/b2'), broadcast()));
  await assertFails(setDoc(doc(unverifiedOwner(), 'broadcasts/b2'), broadcast()));
  await assertFails(setDoc(doc(inactive(), 'broadcasts/b2'), broadcast()));
  await assertFails(getDoc(doc(unverifiedOwner(), 'keyrecords/k1')));
});

// ---------- admins
test('admins: OWNER manages; others read only their own entry; no self-escalation', async () => {
  await assertSucceeds(getDoc(doc(owner(), 'admins/staff@xplore.test')));
  await assertSucceeds(getDoc(doc(staff(), 'admins/staff@xplore.test')));
  await assertFails(getDoc(doc(staff(), 'admins/owner@xplore.test')));
  await assertFails(getDoc(doc(u1(), 'admins/owner@xplore.test')));
  await assertSucceeds(setDoc(doc(owner(), 'admins/new@xplore.test'), adminDoc('STAFF', { createdBy: 'owner@xplore.test' })));
  await assertSucceeds(updateDoc(doc(owner(), 'admins/staff@xplore.test'), { active: false }));
  await assertFails(setDoc(doc(owner(), 'admins/new2@xplore.test'), adminDoc('SUPER')));
  await assertFails(setDoc(doc(owner(), 'admins/new2@xplore.test'), adminDoc('STAFF', { extra: 1 })));
  await assertFails(setDoc(doc(adminR(), 'admins/new@xplore.test'), adminDoc('STAFF')));
  await assertFails(updateDoc(doc(staff(), 'admins/staff@xplore.test'), { role: 'OWNER' }));
  await assertFails(setDoc(doc(stranger(), 'admins/evil@example.com'), adminDoc('OWNER')));
  await assertSucceeds(deleteDoc(doc(owner(), 'admins/staff@xplore.test')));
  await assertFails(deleteDoc(doc(owner(), 'admins/owner@xplore.test'))); // cannot remove self
  await assertFails(deleteDoc(doc(adminR(), 'admins/staff@xplore.test')));
});

// ---------- users
test('users: own doc only; create must be EXPLORER/0/false', async () => {
  await assertSucceeds(getDoc(doc(u1(), 'users/u1')));
  await assertFails(getDoc(doc(u1(), 'users/u2')));
  await assertSucceeds(setDoc(doc(ctxOf('u3', 'cy@example.com', true, 'password'), 'users/u3'), user({ email: 'cy@example.com', phone: '+91999', country: 'in' })));
  const u3 = () => ctxOf('u3', 'cy@example.com', true, 'password');
  await assertFails(setDoc(doc(u3(), 'users/u3'), user({ email: 'cy@example.com', tier: 'MEMBER' })));
  await assertFails(setDoc(doc(u3(), 'users/u3'), user({ email: 'cy@example.com', memberUntil: 99999 })));
  await assertFails(setDoc(doc(u3(), 'users/u3'), user({ email: 'cy@example.com', revoked: true })));
  await assertFails(setDoc(doc(u3(), 'users/u3'), user({ email: 'other@example.com' })));
  await assertFails(setDoc(doc(u3(), 'users/u3'), user({ email: 'cy@example.com', isAdmin: true })));
  await assertFails(setDoc(doc(u3(), 'users/u3'), user({ email: 'cy@example.com', name: 'x'.repeat(121) })));
  await assertFails(setDoc(doc(u3(), 'users/u2'), user({ email: 'cy@example.com' }))); // someone else's uid
});
test('users: update cannot touch tier/memberUntil/revoked/email; may touch profile', async () => {
  await assertSucceeds(updateDoc(doc(u1(), 'users/u1'), { name: 'Asha K', phone: '+91123', lastSeenAt: now() }));
  await assertFails(updateDoc(doc(u1(), 'users/u1'), { tier: 'MEMBER' }));
  await assertFails(updateDoc(doc(u1(), 'users/u1'), { memberUntil: 30000 }));
  await assertFails(updateDoc(doc(u1(), 'users/u1'), { revoked: true }));
  await assertFails(updateDoc(doc(u1(), 'users/u1'), { email: 'new@example.com' }));
  await assertFails(updateDoc(doc(u1(), 'users/u2'), { name: 'hacked' }));
});
test('users: staff read all; only ADMIN/OWNER change tier; STAFF cannot', async () => {
  await assertSucceeds(getDoc(doc(staff(), 'users/u1')));
  await assertSucceeds(getDoc(doc(adminR(), 'users/u1')));
  await assertFails(getDoc(doc(stranger(), 'users/u1')));
  await assertFails(updateDoc(doc(staff(), 'users/u1'), { tier: 'MEMBER' }));
  await assertSucceeds(updateDoc(doc(adminR(), 'users/u1'), { tier: 'MEMBER', memberUntil: 30000 }));
  await assertSucceeds(updateDoc(doc(owner(), 'users/u2'), { revoked: true }));
  await assertFails(updateDoc(doc(adminR(), 'users/u1'), { tier: 'GOLD' }));
  await assertFails(deleteDoc(doc(adminR(), 'users/u1')));
  await assertSucceeds(deleteDoc(doc(owner(), 'users/u1')));
  await assertSucceeds(deleteDoc(doc(u2(), 'users/u2')));
});

// ---------- devices
test('devices: only own uid writes/reads; staff read; shapes enforced', async () => {
  await assertSucceeds(getDoc(doc(u1(), 'devices/u1')));
  await assertFails(getDoc(doc(u2(), 'devices/u1')));
  await assertSucceeds(getDoc(doc(staff(), 'devices/u1')));
  await assertSucceeds(setDoc(doc(u1(), 'devices/u1'), device({ appVersion: 13 })));
  await assertSucceeds(setDoc(doc(u2(), 'devices/u2'), device({ platform: 'ios', code: 'XB1-abc_DEF.xyz-123' })));
  await assertFails(setDoc(doc(u2(), 'devices/u1'), device()));
  await assertFails(setDoc(doc(staff(), 'devices/u1'), device()));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ extra: 'x' })));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ code: 'NOTXB1' })));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ publicKey: 'short' })));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ publicKey: 'M'.repeat(201) })));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ platform: 'web' })));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ fcmToken: 't'.repeat(401) })));
  await assertFails(setDoc(doc(u1(), 'devices/u1'), device({ appVersion: 'x' })));
  await assertSucceeds(deleteDoc(doc(u1(), 'devices/u1')));
});

// ---------- inbox
test('inbox: readable only by that uid and staff; staff write; user status only', async () => {
  const p = 'inbox/u1/items/i1';
  await assertSucceeds(getDoc(doc(u1(), p)));
  await assertFails(getDoc(doc(u2(), p)));
  await assertFails(getDoc(doc(stranger(), p)));
  await assertSucceeds(getDoc(doc(staff(), p)));
  await assertSucceeds(setDoc(doc(staff(), 'inbox/u1/items/i2'), inboxItem()));
  await assertSucceeds(setDoc(doc(owner(), 'inbox/u1/items/i3'), inboxItem({ kind: 'MESSAGE', expiresAt: now() })));
  await assertFails(setDoc(doc(u1(), 'inbox/u1/items/i4'), inboxItem())); // user cannot write own inbox
  await assertFails(setDoc(doc(staff(), 'inbox/u1/items/i5'), inboxItem({ kind: 'OTHER' })));
  await assertFails(setDoc(doc(staff(), 'inbox/u1/items/i5'), inboxItem({ status: 'accepted' })));
  await assertFails(setDoc(doc(staff(), 'inbox/u1/items/i5'), inboxItem({ title: 'x'.repeat(141) })));
  await assertSucceeds(updateDoc(doc(u1(), p), { status: 'accepted' }));
  await assertSucceeds(updateDoc(doc(u1(), p), { status: 'dismissed' }));
  await assertFails(updateDoc(doc(u1(), p), { status: 'deleted' }));
  await assertFails(updateDoc(doc(u1(), p), { title: 'hacked' }));
  await assertFails(updateDoc(doc(u1(), p), { status: 'accepted', cipher: 'zzz' }));
  await assertFails(updateDoc(doc(u2(), p), { status: 'accepted' })); // not the owner uid
  await assertFails(deleteDoc(doc(u1(), p)));
  await assertFails(deleteDoc(doc(staff(), p)));
  await assertSucceeds(deleteDoc(doc(adminR(), p)));
});

// ---------- members / revocations
test('members and revocations (offline-code path)', async () => {
  await assertSucceeds(getDoc(doc(staff(), 'members/m1234567')));
  await assertFails(getDoc(doc(u1(), 'members/m1234567')));
  await assertSucceeds(setDoc(doc(adminR(), 'members/m7654321'), member()));
  await assertFails(setDoc(doc(staff(), 'members/m7654321'), member()));
  await assertFails(setDoc(doc(adminR(), 'members/m7654321'), member({ tier: 'GOLD' })));
  await assertFails(setDoc(doc(adminR(), 'members/m7654321'), member({ expDay: -1 })));
  await assertFails(setDoc(doc(adminR(), 'members/bad id!'), member()));
  await assertSucceeds(getDoc(doc(noauth(), 'revocations/m1234567')));
  await assertSucceeds(setDoc(doc(adminR(), 'revocations/mabcdefg'), { revokedAt: now(), reason: 'r' }));
  await assertFails(setDoc(doc(staff(), 'revocations/mabcdefg'), { revokedAt: now(), reason: 'r' }));
  await assertFails(setDoc(doc(u1(), 'revocations/mabcdefg'), { revokedAt: now(), reason: 'r' }));
  await assertFails(setDoc(doc(adminR(), 'revocations/mabcdefg'), { revokedAt: now(), reason: 'r', name: 'Asha' }));
  await assertSucceeds(deleteDoc(doc(owner(), 'revocations/m1234567')));
});

// ---------- broadcasts / appconfig
test('broadcasts: public read; ADMIN/OWNER write; STAFF and users denied', async () => {
  await assertSucceeds(getDoc(doc(noauth(), 'broadcasts/b1')));
  await assertFails(setDoc(doc(u1(), 'broadcasts/b2'), broadcast()));
  await assertFails(setDoc(doc(staff(), 'broadcasts/b2'), broadcast()));
  await assertSucceeds(setDoc(doc(adminR(), 'broadcasts/b2'), broadcast({ audience: 'MEMBERS', country: 'in', expiresAt: now() })));
  await assertSucceeds(setDoc(doc(owner(), 'broadcasts/b3'), broadcast()));
  await assertFails(setDoc(doc(adminR(), 'broadcasts/b4'), broadcast({ audience: 'EVERYONE' })));
  await assertFails(setDoc(doc(adminR(), 'broadcasts/b4'), broadcast({ country: 'IN' })));
  await assertFails(setDoc(doc(adminR(), 'broadcasts/b4'), broadcast({ body: 'x'.repeat(4001) })));
  await assertFails(deleteDoc(doc(staff(), 'broadcasts/b1')));
  await assertSucceeds(deleteDoc(doc(adminR(), 'broadcasts/b1')));
});
test('appconfig: public read; ADMIN/OWNER write current only; STAFF denied', async () => {
  await assertSucceeds(getDoc(doc(noauth(), 'appconfig/current')));
  await assertFails(setDoc(doc(u1(), 'appconfig/current'), appconfig()));
  await assertFails(setDoc(doc(staff(), 'appconfig/current'), appconfig()));
  await assertSucceeds(setDoc(doc(adminR(), 'appconfig/current'), appconfig({ latestVersionCode: 14 })));
  await assertFails(setDoc(doc(adminR(), 'appconfig/other'), appconfig()));
  await assertFails(setDoc(doc(adminR(), 'appconfig/current'), appconfig({ latestVersionCode: '14' })));
  await assertFails(setDoc(doc(adminR(), 'appconfig/current'), appconfig({ extra: 1 })));
});

// ---------- leads
test('leads: real (non-anonymous) user creates with consent; staff read and handle', async () => {
  await assertSucceeds(setDoc(doc(u1(), 'leads/l2'), lead()));
  await assertFails(setDoc(doc(anon(), 'leads/l3'), lead()));
  await assertFails(setDoc(doc(noauth(), 'leads/l3'), lead()));
  await assertFails(setDoc(doc(u1(), 'leads/l3'), lead({ consent: false })));
  await assertFails(setDoc(doc(u1(), 'leads/l3'), lead({ consent: 'true' })));
  const nc = lead(); delete nc.consent;
  await assertFails(setDoc(doc(u1(), 'leads/l3'), nc));
  await assertFails(setDoc(doc(u1(), 'leads/l3'), lead({ message: 'x'.repeat(2001) })));
  await assertFails(setDoc(doc(u1(), 'leads/l3'), lead({ phone: '1'.repeat(31) })));
  await assertFails(setDoc(doc(u1(), 'leads/l3'), lead({ source: 'web' })));
  await assertFails(setDoc(doc(u1(), 'leads/l3'), lead({ status: 'closed' })));
  await assertFails(getDoc(doc(u1(), 'leads/l1')));
  await assertFails(updateDoc(doc(u1(), 'leads/l1'), { name: 'x' }));
  await assertFails(deleteDoc(doc(u1(), 'leads/l1')));
  await assertSucceeds(getDoc(doc(staff(), 'leads/l1')));
  await assertSucceeds(updateDoc(doc(staff(), 'leads/l1'), { status: 'contacted', handledBy: 'staff@xplore.test', handledAt: now() }));
  await assertFails(updateDoc(doc(staff(), 'leads/l1'), { phone: '000' }));
  await assertFails(updateDoc(doc(staff(), 'leads/l1'), { status: 'weird' }));
  await assertFails(deleteDoc(doc(staff(), 'leads/l1')));
  await assertSucceeds(deleteDoc(doc(adminR(), 'leads/l1')));
});

// ---------- keyrecords
test('keyrecords: OWNER only; never private key material', async () => {
  await assertSucceeds(getDoc(doc(owner(), 'keyrecords/k1')));
  await assertFails(getDoc(doc(adminR(), 'keyrecords/k1')));
  await assertFails(getDoc(doc(staff(), 'keyrecords/k1')));
  await assertFails(getDoc(doc(u1(), 'keyrecords/k1')));
  await assertSucceeds(setDoc(doc(owner(), 'keyrecords/k2'), keyrec({ status: 'RETIRED' })));
  await assertFails(setDoc(doc(adminR(), 'keyrecords/k2'), keyrec()));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ privateKey: 'MIGH...' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ pk8: 'abc' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ secret: 'abc' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ note: '-----BEGIN PRIVATE KEY-----\nMIG' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ backupHint: 'file private.pk8 here' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ fingerprint: 'nothex' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ status: 'LOST' })));
  await assertFails(setDoc(doc(owner(), 'keyrecords/k3'), keyrec({ note: 'x'.repeat(1001) })));
  await assertSucceeds(deleteDoc(doc(owner(), 'keyrecords/k1')));
});

// ---------- audit
test('audit: any active admin appends as themselves; immutable; OWNER reads', async () => {
  await assertSucceeds(setDoc(doc(staff(), 'audit/a2'), audit('staff@xplore.test')));
  await assertSucceeds(setDoc(doc(adminR(), 'audit/a3'), audit('admin@xplore.test')));
  await assertFails(setDoc(doc(staff(), 'audit/a4'), audit('owner@xplore.test'))); // impersonation
  await assertFails(setDoc(doc(inactive(), 'audit/a5'), audit('gone@xplore.test')));
  await assertFails(setDoc(doc(u1(), 'audit/a6'), audit('asha@example.com')));
  await assertFails(setDoc(doc(staff(), 'audit/a7'), audit('staff@xplore.test', { detail: 'x'.repeat(301) })));
  await assertFails(setDoc(doc(staff(), 'audit/a7'), audit('staff@xplore.test', { extra: 1 })));
  await assertFails(updateDoc(doc(owner(), 'audit/a1'), { detail: 'edited' }));
  await assertFails(deleteDoc(doc(owner(), 'audit/a1')));
  await assertSucceeds(getDoc(doc(owner(), 'audit/a1')));
  await assertFails(getDoc(doc(adminR(), 'audit/a1')));
  await assertFails(getDoc(doc(staff(), 'audit/a1')));
});

test('unknown collections denied for everyone including OWNER', async () => {
  await assertFails(getDoc(doc(owner(), 'secrets/s1')));
  await assertFails(setDoc(doc(owner(), 'secrets/s1'), { a: 1 }));
  await assertFails(getDoc(doc(u1(), 'secrets/s1')));
});
