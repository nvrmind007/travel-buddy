// Seeds the first OWNER (and, in emulator mode, demo data). Uses only Node 18+ fetch, no packages.
//
// Emulator:  node scripts/seed.mjs --emulator --email owner@xplore.test --name "Demo Owner" [--demo-data]
// Real:      node scripts/seed.mjs --service-account C:\path\key.json --email owner@company.com --name "Owner"
//   (the service-account key is downloaded once from Firebase console > Project settings > Service accounts,
//    used only on this computer for this script, then deleted. It is never committed or sent anywhere else.)
import { readFileSync } from 'node:fs';
import { signServiceAccountJwt } from '../worker/src/fcm.js';

const args = process.argv.slice(2);
const flag = (n) => args.includes('--' + n);
const opt = (n, d) => { const i = args.indexOf('--' + n); return i >= 0 ? args[i + 1] : d; };

const email = (opt('email') || '').trim().toLowerCase();
const name = opt('name', 'Owner');
const emulator = flag('emulator');
if (!email || !email.includes('@')) { console.error('--email is required'); process.exit(2); }

let projectId, base, headers, authBase;
if (emulator) {
  projectId = opt('project', 'demo-xplore');
  base = `http://${process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8080'}/v1/projects/${projectId}/databases/(default)/documents`;
  authBase = `http://${process.env.FIREBASE_AUTH_EMULATOR_HOST || '127.0.0.1:9099'}`;
  headers = { Authorization: 'Bearer owner', 'Content-Type': 'application/json' }; // emulator admin bypass
} else {
  const saPath = opt('service-account');
  if (!saPath) { console.error('--service-account <file> is required (or use --emulator)'); process.exit(2); }
  const sa = JSON.parse(readFileSync(saPath, 'utf8'));
  projectId = sa.project_id;
  if (projectId.startsWith('demo-')) { console.error('Refusing: demo project id in a real seed.'); process.exit(2); }
  const jwt = await signServiceAccountJwt(sa, { scope: 'https://www.googleapis.com/auth/datastore' });
  const t = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=' + encodeURIComponent('urn:ietf:params:oauth:grant-type:jwt-bearer') + '&assertion=' + encodeURIComponent(jwt),
  });
  if (!t.ok) { console.error('Could not get an access token: ' + t.status); process.exit(1); }
  headers = { Authorization: 'Bearer ' + (await t.json()).access_token, 'Content-Type': 'application/json' };
  base = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents`;
}

const nowIso = new Date().toISOString();
const v = (x) => {
  if (x instanceof Date) return { timestampValue: x.toISOString() };
  if (typeof x === 'string') return { stringValue: x };
  if (typeof x === 'boolean') return { booleanValue: x };
  if (Number.isInteger(x)) return { integerValue: String(x) };
  throw new Error('unsupported');
};
async function put(path, obj) {
  const fields = Object.fromEntries(Object.entries(obj).map(([k, x]) => [k, v(x)]));
  const r = await fetch(`${base}/${path}`, { method: 'PATCH', headers, body: JSON.stringify({ fields }) });
  if (!r.ok) throw new Error(`PATCH ${path} failed ${r.status}: ${await r.text()}`);
}

await put(`admins/${encodeURIComponent(email)}`, { role: 'OWNER', name, active: true, createdAt: new Date(), createdBy: 'seed-script' });
console.log(`Seeded OWNER ${email} in project ${projectId}`);

if (emulator) {
  // Auth emulator: create a verified email+password account so the demo owner can sign in.
  const pw = opt('password', 'demo-password-123');
  const r = await fetch(`${authBase}/identitytoolkit.googleapis.com/v1/projects/${projectId}/accounts`, {
    method: 'POST', headers: { Authorization: 'Bearer owner', 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password: pw, emailVerified: true, displayName: name }),
  });
  console.log(r.ok ? `Auth emulator user created: ${email} / ${pw}` : `Auth emulator user not created (${r.status}), maybe it exists`);

  if (flag('demo-data')) {
    const today = Math.floor(Date.now() / 86400000);
    await put('appconfig/current', { latestVersionCode: 1, latestVersionName: '0.0.1', minVersionCode: 1, apkUrl: 'https://example.invalid/app.apk', notes: 'Demo release', updatedAt: new Date(), contentVersion: 1, contentUrl: '' });
    await put('broadcasts/demo1', { title: 'Welcome to XPLORE', body: 'This is a demo broadcast.', audience: 'ALL', country: '', createdAt: new Date() });
    await put('users/demo-user-1', { name: 'Demo Traveller', email: 'traveller@example.com', tier: 'EXPLORER', memberUntil: 0, revoked: false, createdAt: new Date(), termsAcceptedAt: new Date(), privacyAcceptedAt: new Date() });
    await put('leads/demo1', { name: 'Demo Lead', phone: '+910000000000', destination: 'Kerala', message: 'Demo enquiry', consent: true, createdAt: new Date(), source: 'app' });
    await put('members/demo-member-1', { name: 'Demo Member', tier: 'MEMBER', issuedDay: today, expDay: today + 365, revoked: false, note: 'demo', createdAt: new Date() });
    await put(`admins/${encodeURIComponent('staff@xplore.test')}`, { role: 'STAFF', name: 'Demo Staff', active: true, createdAt: new Date(), createdBy: email });
    await put(`admins/${encodeURIComponent('admin@xplore.test')}`, { role: 'ADMIN', name: 'Demo Admin', active: true, createdAt: new Date(), createdBy: email });
    console.log('Demo data seeded (appconfig, broadcast, user, lead, member, demo staff and admin entries).');
  }
}
console.log('Remember: also add this email to the Worker secret ADMIN_ROLES.');
