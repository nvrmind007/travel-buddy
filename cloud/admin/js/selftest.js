import { h, fill } from './dom.js';
import { APP_PUBLIC_KEY_B64 } from '../config.js';
import * as S from './sign.js';
import { eciesEncrypt, eciesDecrypt, makeDeviceKeyPair } from './ecies.js';
import { validateTrip } from './trip.js';
import { b64Encode } from './b64.js';
import { KeyStore } from './keystore.js';

const out = document.getElementById('out');
const SAMPLE_TRIP = JSON.stringify({ v: 1, id: 'SELFTEST-1', title: 'Self test trip', startDay: '2099-01-01', endDay: '2099-01-02', tz: 'Asia/Kolkata', days: [{ date: '2099-01-01', items: [{ time: '09:00', kind: 'NOTE', title: 'Hello' }] }] });

async function suite(priv, pub, label) {
  const res = [];
  const t = async (name, fn) => { try { const r = await fn(); res.push([name, r === true, r === true ? '' : String(r)]); } catch (e) { res.push([name, false, e.message]); } };
  await t('Member code signs and verifies', async () => { const c = await S.makeMemberCode(priv, { id: 'selftest01', name: 'Self Test', exp: 0, iss: 1 }); const r = await S.verifyMemberCode(c, pub); return r.ok && r.payload.name === 'Self Test'; });
  await t('A changed member code is refused', async () => { const c = await S.makeMemberCode(priv, { id: 'selftest01', name: 'Self Test', exp: 0, iss: 1 }); const i = 20; return !(await S.verifyMemberCode(c.slice(0, i) + (c[i] === 'A' ? 'B' : 'A') + c.slice(i + 1), pub)).ok; });
  await t('Trip package signs and verifies', async () => { const p = await S.makeTripPackage(priv, SAMPLE_TRIP); const r = await S.verifyTripPackage(p, pub); return r.ok && r.text === SAMPLE_TRIP; });
  await t('Trip content passes the app rules', async () => validateTrip(SAMPLE_TRIP, 0).ok);
  if (label !== 'real') {
    await t('Encrypt then decrypt for a phone key', async () => { const d = await makeDeviceKeyPair(); const c = await eciesEncrypt(d.publicKeyB64, 'secret trip'); return (await eciesDecrypt(d.privateKey, c)) === 'secret trip'; });
  }
  return res;
}

function show(title, res) {
  const ok = res.every((r) => r[2] === '' && r[1]);
  return h('div', { class: 'card' }, h('h3', { text: title }), h('div', { class: 'notice ' + (ok ? 'ok' : 'bad'), id: 'sum-' + title.split(' ')[0].toLowerCase(), text: ok ? 'ALL PASSED' : 'FAILED' }),
    h('ul', {}, ...res.map(([n, p, e]) => h('li', { text: (p ? 'PASS  ' : 'FAIL  ') + n + (e ? ' (' + e + ')' : '') }))));
}

document.getElementById('run').addEventListener('click', async () => {
  const kp = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
  const pub = await S.importPublicKey(b64Encode(new Uint8Array(await crypto.subtle.exportKey('spki', kp.publicKey))));
  fill(out, show('Throw-away key', await suite(kp.privateKey, pub, 'temp')));
});

document.getElementById('pk').addEventListener('change', async (e) => {
  const f = e.target.files[0]; e.target.value = '';
  if (!f) return;
  try {
    const ks = new KeyStore(APP_PUBLIC_KEY_B64);
    await ks.load(new Uint8Array(await f.arrayBuffer()));
    const pub = await S.importPublicKey(APP_PUBLIC_KEY_B64);
    const res = await suite(ks.use(), pub, 'real');
    ks.forget();
    out.append(show('Real key against the XPLORE public key', res));
  } catch (err) { out.append(h('div', { class: 'notice bad', text: err.message })); }
});
