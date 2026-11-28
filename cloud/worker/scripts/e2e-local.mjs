// Local end-to-end check with NO network and NO real accounts.
// Starts: (1) a mock Google (JWKS + OAuth + FCM), (2) the real Worker handler behind a real HTTP server.
// Then calls /health and /push over HTTP like the dashboard would. Run: npm run e2e
import http from 'node:http';
import { makeRsa, signJwt, idClaims } from '../test/helpers.mjs';
import { handle } from '../src/index.js';

const idKeys = makeRsa();
const saKeys = makeRsa();
const received = [];

function listen(handler) {
  return new Promise((resolve) => {
    const s = http.createServer(handler);
    s.listen(0, '127.0.0.1', () => resolve({ s, url: 'http://127.0.0.1:' + s.address().port }));
  });
}
const readBody = (req) => new Promise((r) => { let b = ''; req.on('data', (c) => (b += c)); req.on('end', () => r(b)); });

const mock = await listen(async (req, res) => {
  const body = await readBody(req);
  res.setHeader('Content-Type', 'application/json');
  if (req.url === '/jwks') return res.end(JSON.stringify({ keys: [{ ...idKeys.jwk, kid: 'k1', alg: 'RS256' }] }));
  if (req.url === '/token') return res.end(JSON.stringify({ access_token: 'MOCK_AT', expires_in: 3600 }));
  if (req.url.startsWith('/v1/projects/')) { received.push(JSON.parse(body)); return res.end('{"name":"mock"}'); }
  res.statusCode = 404; res.end('{}');
});

const env = {
  PROJECT_ID: 'demo-xplore', ADMIN_ORIGIN: 'http://localhost:5000',
  ADMIN_ROLES: JSON.stringify({ 'owner@xplore.test': 'OWNER', 'staff@xplore.test': 'STAFF' }),
  FCM_SERVICE_ACCOUNT: JSON.stringify({ client_email: 'mock@demo-xplore.iam.gserviceaccount.com', private_key: saKeys.pem }),
  JWKS_URL: mock.url + '/jwks', TOKEN_URL: mock.url + '/token', FCM_BASE: mock.url,
};
const worker = await listen(async (req, res) => {
  const body = await readBody(req);
  const r = await handle(new Request('http://x' + req.url, { method: req.method, headers: req.headers, body: req.method === 'POST' ? body : undefined }), env);
  res.statusCode = r.status; r.headers.forEach((v, k) => res.setHeader(k, v)); res.end(await r.text());
});

let failures = 0;
const check = (name, ok, extra = '') => { console.log((ok ? 'PASS ' : 'FAIL ') + name + (ok ? '' : ' ' + extra)); if (!ok) failures++; };
const tok = (email) => signJwt(idKeys.privateKey, idClaims({ email, sub: email }));
const post = (token, payload) => fetch(worker.url + '/push', { method: 'POST', headers: { 'Content-Type': 'application/json', Origin: env.ADMIN_ORIGIN, ...(token ? { Authorization: 'Bearer ' + token } : {}) }, body: JSON.stringify(payload) });

let r = await fetch(worker.url + '/health');
check('GET /health', r.status === 200 && (await r.json()).ok === true);
r = await post(tok('owner@xplore.test'), { target: { topic: 'members' }, title: 'Hello', body: 'World' });
let j = await r.json();
check('OWNER topic push', r.status === 200 && j.ok && j.sent === 1, JSON.stringify(j));
check('FCM mock received topic message', received.at(-1)?.message?.topic === 'members');
r = await post(tok('staff@xplore.test'), { target: { topic: 'all' }, title: 'x' });
check('STAFF topic push is 403', r.status === 403);
r = await post(tok('staff@xplore.test'), { target: { token: 'devicetoken' }, title: 'x' });
check('STAFF single token push ok', r.status === 200);
r = await post(tok('nobody@xplore.test'), { target: { topic: 'all' }, title: 'x' });
check('unknown account is 403', r.status === 403);
r = await post(null, { target: { topic: 'all' }, title: 'x' });
check('no token is 401', r.status === 401);

mock.s.close(); worker.s.close();
console.log(failures === 0 ? 'E2E OK' : 'E2E FAILED');
process.exitCode = failures === 0 ? 0 : 1;
