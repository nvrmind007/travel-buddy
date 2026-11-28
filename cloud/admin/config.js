// Loads the ONE shared config (cloud/config.json, copied from cloud/config.example.json).
// With ?emulator=1 in the URL it ignores config.json and uses the Firebase Emulator Suite demo project `demo-xplore`.
// config.json holds only public identifiers (Firebase web config, Worker URL, the signing PUBLIC key). Never secrets.

/** XPLORE signing public key (X.509, base64), same value as Entitlement.PUBLIC_KEY_B64 in the Android app. Safe to publish. */
export const APP_PUBLIC_KEY_B64 = 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE/mBaou7ZbA5Y4zKaXKzMLU0Kl+V4xIzIo0E9hbtjotjYNrPCwGxPQ+WRjgJL++KeyPrciT691m/gnIy07TeREQ==';

export const DEMO_PROJECT_ID = 'demo-xplore';

function pick(o, ...paths) {
  for (const p of paths) {
    let v = o;
    for (const k of p.split('.')) v = v && typeof v === 'object' ? v[k] : undefined;
    if (typeof v === 'string' && v.trim()) return v.trim();
  }
  return '';
}

export function demoConfig(params) {
  const host = params.get('host') || '127.0.0.1';
  return {
    emulator: true,
    firebase: { apiKey: 'demo-key', authDomain: DEMO_PROJECT_ID + '.firebaseapp.com', projectId: DEMO_PROJECT_ID, appId: 'demo-app' },
    projectId: DEMO_PROJECT_ID,
    workerUrl: params.get('worker') || 'http://127.0.0.1:8787',
    signingPublicKey: params.get('pub') || APP_PUBLIC_KEY_B64,
    emulatorHosts: { host, authPort: Number(params.get('authPort') || 9099), firestorePort: Number(params.get('fsPort') || 8080) },
    source: 'demo emulator (?emulator=1)',
  };
}

/** Accepts the flat shape ({projectId, apiKey, workerUrl, ...}) or a nested one ({firebase:{...}, worker:{url}}). */
export function normalizeConfig(raw, source) {
  const projectId = pick(raw, 'firebase.projectId', 'projectId', 'firebaseProjectId');
  const apiKey = pick(raw, 'firebase.apiKey', 'apiKey', 'firebaseApiKey', 'webApiKey');
  if (!projectId || !apiKey) throw new Error('config.json needs a Firebase projectId and apiKey (see cloud/config.example.json).');
  const authDomain = pick(raw, 'firebase.authDomain', 'authDomain') || projectId + '.firebaseapp.com';
  return {
    emulator: false,
    firebase: { apiKey, authDomain, projectId, appId: pick(raw, 'firebase.appId', 'appId') || undefined },
    projectId,
    workerUrl: pick(raw, 'workerUrl', 'worker.url', 'pushWorkerUrl').replace(/\/+$/, ''),
    signingPublicKey: pick(raw, 'signingPublicKey', 'signing.publicKey', 'publicKey') || APP_PUBLIC_KEY_B64,
    source,
  };
}

export async function loadConfig(search = globalThis.location ? globalThis.location.search : '') {
  const params = new URLSearchParams(search);
  if (params.get('emulator') === '1') return demoConfig(params);
  for (const url of ['./config.json', '../config.json']) {
    try {
      const r = await fetch(url, { cache: 'no-store' });
      if (r.ok) return normalizeConfig(await r.json(), url);
    } catch { /* try next */ }
  }
  throw new Error('Could not find config.json. Copy cloud/config.example.json to cloud/config.json and fill it in, or add ?emulator=1 to the address to try the demo.');
}
