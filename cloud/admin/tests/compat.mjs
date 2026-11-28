// Compatibility check against the Java tool and the existing example.
//   node cloud/admin/tests/compat.mjs [pathToJava]
// (a) a code signed here verifies with `java tools/XploreCodeTool.java check <pub> <code>`; a trip package verifies with `checktrip`
// (b) docs/itinerary-example.xptrip verifies in the JS verifier; and a Java-issued code verifies in JS.
// Uses a throw-away key pair, plus the real public key for (b) if docs example was signed with it.
import { readFileSync, writeFileSync, mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { webcrypto } from 'node:crypto';
import * as S from '../js/sign.js';
import { validateTrip } from '../js/trip.js';
import { b64Encode } from '../js/b64.js';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..', '..', '..');
const javaDefault = 'C:\\Users\\HP\\.tm_tools\\jdk17.0.21_1\\bin\\java.exe';
const java = process.argv[2] || process.env.JAVA || javaDefault;
const tool = join(root, 'tools', 'XploreCodeTool.java');
const APP_PUBLIC = 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE/mBaou7ZbA5Y4zKaXKzMLU0Kl+V4xIzIo0E9hbtjotjYNrPCwGxPQ+WRjgJL++KeyPrciT691m/gnIy07TeREQ==';

let failed = 0;
const ok = (name, cond, extra = '') => { console.log((cond ? 'PASS ' : 'FAIL ') + name + (extra ? '  ' + extra : '')); if (!cond) failed++; };
const run = (args) => { try { return { code: 0, out: execFileSync(java, ['-jar'].slice(0, 0).concat([tool, ...args]), { encoding: 'utf8' }) }; } catch (e) { return { code: e.status ?? 1, out: String(e.stdout || '') + String(e.stderr || '') }; } };

// throw-away key
const kp = await webcrypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
const pkcs8 = new Uint8Array(await webcrypto.subtle.exportKey('pkcs8', kp.privateKey));
const pubB64 = b64Encode(new Uint8Array(await webcrypto.subtle.exportKey('spki', kp.publicKey)));
const priv = await S.importPrivateKey(pkcs8);
const pub = await S.importPublicKey(pubB64);

// (a1) many codes, so both short and long DER integers occur
let javaOk = 0, n = 12;
for (let i = 0; i < n; i++) {
  const code = await S.makeMemberCode(priv, { id: 'id' + i + 'abcdef', name: 'Test Client ' + i + ' "q"', exp: i % 2 ? 0 : 20700, iss: 20400 });
  const r = run(['check', pubB64, code]);
  if (r.code === 0 && r.out.includes('SIGNATURE OK')) javaOk++; else console.log(r.out);
}
ok('(a) dashboard member codes verify with Java check', javaOk === n, javaOk + '/' + n);
// damage a character in the middle of the payload (the last character can be pure base64 padding bits)
const good = await S.makeMemberCode(priv, { id: 'abcdef12', name: 'X', exp: 0, iss: 1 });
const at = 20, flip = good[at] === 'A' ? 'B' : 'A';
const bad = run(['check', pubB64, good.slice(0, at) + flip + good.slice(at + 1)]);
ok('(a) a damaged code is refused by Java', bad.code !== 0);

// (a2) trip package
const tripText = readFileSync(join(root, 'docs', 'itinerary-example.json'), 'utf8');
const pkg = await S.makeTripPackage(priv, tripText);
const dir = mkdtempSync(join(tmpdir(), 'xplore-compat-'));
const f = join(dir, 'trip.xptrip'); writeFileSync(f, pkg);
const rt = run(['checktrip', pubB64, f]);
ok('(a) dashboard trip package verifies with Java checktrip', rt.code === 0 && rt.out.includes('SIGNATURE OK'));

// (b) existing example package in the JS verifier
const example = readFileSync(join(root, 'docs', 'itinerary-example.xptrip'), 'utf8');
const appKey = await S.importPublicKey(APP_PUBLIC);
const ev = await S.verifyTripPackage(example, appKey);
ok('(b) docs/itinerary-example.xptrip verifies in JS with the app public key', ev.ok);
if (ev.ok) {
  ok('(b) its payload passes the trip validator', validateTrip(ev.text, Math.floor(Date.parse('2027-01-01') / 86400000)).ok);
  ok('(b) payload equals docs/itinerary-example.json (ignoring BOM/newlines)', ev.text.replace(/\r/g, '').trim() === tripText.replace(/\r/g, '').trim());
}

// (c) Java-issued code (throw-away private key file) verifies in JS
const pk8File = join(dir, 'private.pk8'); writeFileSync(pk8File, pkcs8);
const issued = run(['issue', pk8File, '--name', 'Java Client', '--days', '30']).out.trim().split(/\s+/).pop();
const jv = await S.verifyMemberCode(issued, pub);
ok('(c) Java-issued code verifies in JS', jv.ok && jv.payload.name === 'Java Client' && jv.payload.tier === 'MEMBER', jv.reason || '');
// copy first: the Java tool writes the .xptrip next to its input, and must not overwrite docs/itinerary-example.xptrip
const tripCopy = join(dir, 'copy.json'); writeFileSync(tripCopy, tripText);
const jt = run(['trip', pk8File, tripCopy]);
const jtPkg = jt.out.trim().split(/\s+/).find((x) => x.startsWith('XPT1-'));
ok('(c) Java-signed trip verifies in JS', jtPkg && (await S.verifyTripPackage(jtPkg, pub)).ok);

console.log(failed ? '\n' + failed + ' FAILED' : '\nAll compatibility checks passed.');
process.exit(failed ? 1 : 0);
