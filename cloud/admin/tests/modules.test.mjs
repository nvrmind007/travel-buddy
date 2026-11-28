// node --test cloud/admin/tests
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { webcrypto } from 'node:crypto';
import * as S from '../js/sign.js';
import { eciesEncrypt, eciesDecrypt, makeDeviceKeyPair } from '../js/ecies.js';
import { validateTrip, tripFromForm, inboxTitle } from '../js/trip.js';
import { audienceTopic, qrInfo, activationLink, membersCsv, csvCell, whatsappMessage, memberStatus } from '../js/util.js';
import { b64Encode } from '../js/b64.js';
import qrcode from '../vendor/qrcode.js';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..', '..', '..');
const subtle = webcrypto.subtle;

async function newSigner() {
  const kp = await subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
  const pkcs8 = new Uint8Array(await subtle.exportKey('pkcs8', kp.privateKey));
  const spki = b64Encode(new Uint8Array(await subtle.exportKey('spki', kp.publicKey)));
  return { priv: await S.importPrivateKey(pkcs8), pub: await S.importPublicKey(spki), pkcs8, spki };
}

test('DER <-> P1363 round trip, including short and high-bit integers', () => {
  for (let n = 0; n < 300; n++) {
    const raw = webcrypto.getRandomValues(new Uint8Array(64));
    if (n % 3 === 0) raw.fill(0, 0, 5);          // short r
    if (n % 5 === 0) raw[32] = 0x80 | raw[32];   // high bit s
    if (n % 7 === 0) raw.fill(0, 32, 40);        // short s
    const der = S.p1363ToDer(raw);
    assert.equal(der[0], 0x30);
    assert.deepEqual(S.derToP1363(der), raw);
  }
  assert.throws(() => S.derToP1363(new Uint8Array([1, 2, 3])));
  assert.throws(() => S.p1363ToDer(new Uint8Array(10)));
});

test('member code: sign, verify, tamper, wrong key, format', async () => {
  const a = await newSigner(), b = await newSigner();
  const code = await S.makeMemberCode(a.priv, { id: 'AbC123xyz_-', name: 'Asha "Mehta" Ünï', exp: 20500, iss: 20400 });
  assert.match(code, /^XB1-[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/);
  const r = await S.verifyMemberCode(code, a.pub);
  assert.equal(r.ok, true);
  assert.deepEqual(r.payload, { v: 1, id: 'AbC123xyz_-', name: 'Asha "Mehta" Ünï', tier: 'MEMBER', exp: 20500, iss: 20400 });
  assert.equal((await S.verifyMemberCode(code, b.pub)).ok, false);
  const [head, sig] = code.split('.');
  const tampered = head.slice(0, -2) + (head.endsWith('AA') ? 'BB' : 'AA') + '.' + sig;
  assert.equal((await S.verifyMemberCode(tampered, a.pub)).ok, false);
  assert.equal((await S.verifyMemberCode('hello', a.pub)).ok, false);
  assert.equal((await S.verifyMemberCode(code.replace('.', ' \n.'), a.pub)).ok, true, 'whitespace tolerated like the app');
  // exact field order, same as the Java tool
  assert.equal(S.memberPayloadJson({ id: 'abcd', name: 'X', exp: 0, iss: 5 }), '{"v":1,"id":"abcd","name":"X","tier":"MEMBER","exp":0,"iss":5}');
});

test('trip package: sign and verify', async () => {
  const a = await newSigner();
  const text = readFileSync(join(root, 'docs', 'itinerary-example.json'), 'utf8');
  const pkg = await S.makeTripPackage(a.priv, text);
  assert.ok(pkg.startsWith('XPT1-'));
  const v = await S.verifyTripPackage(pkg, a.pub);
  assert.equal(v.ok, true);
  assert.equal(v.text, text);
  assert.equal((await S.verifyTripPackage(pkg.slice(0, -4) + 'AAAA', a.pub)).ok, false);
});

test('ECIES round trip, tamper and wrong key fail, cipher format', async () => {
  const dev = await makeDeviceKeyPair(), other = await makeDeviceKeyPair();
  const msg = 'XPT1-' + 'é'.repeat(50) + ' plain';
  const c = await eciesEncrypt(dev.publicKeyB64, msg);
  const parts = c.split('.');
  assert.equal(parts.length, 3);
  assert.ok(parts.every((p) => /^[A-Za-z0-9_-]+$/.test(p)));
  assert.equal(Buffer.from(parts[1], 'base64url').length, 12);
  assert.equal(Buffer.from(parts[0], 'base64url').length, 91, 'X.509 DER of a P-256 public key');
  assert.equal(await eciesDecrypt(dev.privateKey, c), msg);
  assert.notEqual(await eciesEncrypt(dev.publicKeyB64, msg), c, 'fresh ephemeral key and IV each time');
  await assert.rejects(eciesDecrypt(other.privateKey, c));
  const bad = parts[0] + '.' + parts[1] + '.' + (parts[2].slice(0, -3) + (parts[2].endsWith('AAA') ? 'BBB' : 'AAA'));
  await assert.rejects(eciesDecrypt(dev.privateKey, bad));
});

test('ECIES independent implementation using node:crypto matches the spec', async () => {
  const { createECDH, hkdfSync, createDecipheriv, createPublicKey } = await import('node:crypto');
  const { generateKeyPairSync } = await import('node:crypto');
  const kp = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  const spki = kp.publicKey.export({ type: 'spki', format: 'der' });
  const c = await eciesEncrypt(Buffer.from(spki).toString('base64'), 'hello from admin');
  const [e, iv, ct] = c.split('.').map((x) => Buffer.from(x, 'base64url'));
  const { diffieHellman } = await import('node:crypto');
  const z = diffieHellman({ privateKey: kp.privateKey, publicKey: createPublicKey({ key: e, format: 'der', type: 'spki' }) });
  assert.equal(z.length, 32);
  const key = Buffer.from(hkdfSync('sha256', z, Buffer.alloc(0), Buffer.from('xplore-inbox-v1'), 32));
  const d = createDecipheriv('aes-256-gcm', key, iv);
  d.setAuthTag(ct.subarray(ct.length - 16));
  const pt = Buffer.concat([d.update(ct.subarray(0, ct.length - 16)), d.final()]).toString('utf8');
  assert.equal(pt, 'hello from admin');
});

test('trip validation: the shipped example is valid; bad ones are explained', () => {
  const ex = readFileSync(join(root, 'docs', 'itinerary-example.json'), 'utf8');
  const day = Math.floor(Date.parse('2027-01-01') / 86400000);
  const r = validateTrip(ex, day);
  assert.equal(r.ok, true, r.errors.join(';'));
  assert.equal(r.trip.days.length, 3);
  assert.equal(r.trip.contacts.length, 3);
  assert.ok(inboxTitle(r.trip).length <= 80);
  assert.equal(validateTrip('{nope', day).ok, false);
  assert.equal(validateTrip('{"v":2}', day).ok, false);
  const bad = JSON.parse(ex); bad.endDay = '2027-02-01'; bad.days[0].date = '2027-13-40'; bad.tz = 'Mars/Base';
  const rb = validateTrip(bad, day);
  assert.equal(rb.ok, false);
  assert.ok(rb.errors.length >= 3);
  const old = validateTrip(ex, day + 2000);
  assert.equal(old.ok, false);
  assert.match(old.errors.join(' '), /30 days/);
  const odd = JSON.parse(ex); odd.days[0].items[0].kind = 'SPACESHIP'; odd.days[0].items[1].contactIndex = 9;
  const ro = validateTrip(odd, day);
  assert.equal(ro.ok, true);
  assert.ok(ro.warnings.length >= 2);
  const big = JSON.stringify({ v: 1, id: 'x', title: 't', startDay: '2027-01-01', endDay: '2027-01-01', days: [], notes: 'a'.repeat(210 * 1024) });
  assert.equal(validateTrip(big, day).ok, false);
});

test('trip form builder produces something that validates', () => {
  const json = tripFromForm({ id: 'T1', title: 'Goa', startDay: '2027-03-01', endDay: '2027-03-02', tz: 'Asia/Kolkata', travellers: 'A, B',
    days: [{ date: '2027-03-01', title: 'Beach', items: [{ time: '10:00', kind: 'ACTIVITY', title: 'Swim' }, { title: '' }] }] });
  const r = validateTrip(json, Math.floor(Date.parse('2027-02-01') / 86400000));
  assert.equal(r.ok, true, r.errors.join(';'));
  assert.equal(r.trip.days[0].items.length, 1);
});

test('audience -> topic mapping', () => {
  assert.equal(audienceTopic('ALL'), 'all');
  assert.equal(audienceTopic('MEMBERS'), 'members');
  assert.equal(audienceTopic('EXPLORERS', ''), 'explorers');
  assert.equal(audienceTopic('ALL', 'CH'), 'country-ch');
  assert.throws(() => audienceTopic('ALL', 'switzerland'));
  assert.throws(() => audienceTopic('NOBODY'));
});

test('QR payload sizes: an activation link fits a scannable QR and the library encodes it', async () => {
  const a = await newSigner();
  const code = await S.makeMemberCode(a.priv, { id: 'AbC123xyz_-', name: 'A Long Client Name Here', exp: 0, iss: 20400 });
  const link = activationLink(code);
  const info = qrInfo(link);
  assert.ok(info.scannable, JSON.stringify(info));
  assert.ok(info.bytes < 500);
  const q = qrcode(0, 'M'); q.addData(link); q.make();
  assert.ok(q.getModuleCount() >= 21);
  assert.match(q.createDataURL(2), /^data:image\/gif;base64,/);
  assert.equal(qrInfo('x'.repeat(5000)).version, null);
});

test('CSV escaping and formula injection guard; member status; whatsapp text', () => {
  assert.equal(csvCell('a,b'), '"a,b"');
  assert.equal(csvCell('say "hi"'), '"say ""hi"""');
  assert.equal(csvCell('=SUM(A1)'), "'=SUM(A1)");
  const csv = membersCsv([{ id: 'x', name: 'N, N', tier: 'MEMBER', issuedDay: 20000, expDay: 0, revoked: false, note: '' }]);
  assert.match(csv, /^id,name,tier,issued,expires,status,note\r\nx,"N, N",MEMBER,2024-10-04,never,active,\r\n$/);
  assert.equal(memberStatus({ revoked: true, expDay: 0 }, 5), 'revoked');
  assert.equal(memberStatus({ revoked: false, expDay: 4 }, 5), 'expired');
  assert.equal(memberStatus({ revoked: false, expDay: 5 }, 5), 'active');
  const m = whatsappMessage('Asha', 'XB1-abc.def', 0);
  assert.ok(m.includes('travelbuddy://activate?code=XB1-abc.def') && m.includes('Hello Asha'));
});
