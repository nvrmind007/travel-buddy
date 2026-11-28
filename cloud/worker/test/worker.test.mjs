import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { createVerify } from 'node:crypto';
import { makeRsa, signJwt, idClaims, jwksFetch } from './helpers.mjs';
import { verifyIdToken, roleOf, mayPush, resetJwksCache } from '../src/idtoken.js';
import { buildFcmMessage, parsePushRequest, signServiceAccountJwt, resetTokenCache } from '../src/fcm.js';
import { corsHeaders, createRateLimiter, b64urlToBytes } from '../src/util.js';
import { handle } from '../src/index.js';

const idKeys = makeRsa();
const saKeys = makeRsa();
const SA = JSON.stringify({ client_email: 'fcm@demo-xplore.iam.gserviceaccount.com', private_key: saKeys.pem });
const ENV = { PROJECT_ID: 'demo-xplore', ADMIN_ORIGIN: 'https://admin.xplore.test', ADMIN_ROLES: JSON.stringify({ 'Owner@xplore.test': 'OWNER', 'boss@xplore.test': 'ADMIN', 'staff@xplore.test': 'STAFF', 'bad@xplore.test': 'KING' }), FCM_SERVICE_ACCOUNT: SA, JWKS_URL: 'https://jwks.test/k', TOKEN_URL: 'https://oauth.test/token', FCM_BASE: 'https://fcm.test' };

beforeEach(() => { resetJwksCache(); resetTokenCache(); });

// ---- ID token
test('verifyIdToken accepts a valid token', async () => {
  const t = signJwt(idKeys.privateKey, idClaims());
  const c = await verifyIdToken(t, { projectId: 'demo-xplore', jwksUrl: 'u', fetchFn: jwksFetch(idKeys.jwk) });
  assert.equal(c.email, 'boss@xplore.test');
});
test('verifyIdToken rejects bad signature, expiry, audience, issuer, alg, unknown kid, garbage', async () => {
  const other = makeRsa();
  const f = jwksFetch(idKeys.jwk);
  const o = { projectId: 'demo-xplore', jwksUrl: 'u', fetchFn: f };
  await assert.rejects(verifyIdToken(signJwt(other.privateKey, idClaims()), o), /bad signature/);
  await assert.rejects(verifyIdToken(signJwt(idKeys.privateKey, idClaims({ exp: 1000 })), o), /expired/);
  await assert.rejects(verifyIdToken(signJwt(idKeys.privateKey, idClaims({ aud: 'other' })), o), /audience/);
  await assert.rejects(verifyIdToken(signJwt(idKeys.privateKey, idClaims({ iss: 'https://evil' })), o), /issuer/);
  await assert.rejects(verifyIdToken(signJwt(idKeys.privateKey, idClaims(), { alg: 'none', kid: 'k1' }), o), /alg/);
  await assert.rejects(verifyIdToken(signJwt(idKeys.privateKey, idClaims(), { alg: 'RS256', kid: 'zzz' }), o), /unknown key/);
  await assert.rejects(verifyIdToken(signJwt(idKeys.privateKey, idClaims({ sub: '' })), o), /subject/);
  await assert.rejects(verifyIdToken('a.b', o), /malformed/);
  await assert.rejects(verifyIdToken(undefined, o), /no token/);
});
test('JWKS is cached between calls', async () => {
  const f = jwksFetch(idKeys.jwk);
  const o = { projectId: 'demo-xplore', jwksUrl: 'u', fetchFn: f };
  await verifyIdToken(signJwt(idKeys.privateKey, idClaims()), o);
  await verifyIdToken(signJwt(idKeys.privateKey, idClaims()), o);
  assert.equal(f.calls(), 1);
});
test('roleOf requires verified email in the role map (case-insensitive) and a valid role', () => {
  assert.equal(roleOf({ email: 'owner@xplore.test', email_verified: true }, ENV.ADMIN_ROLES), 'OWNER');
  assert.equal(roleOf({ email: 'BOSS@xplore.test', email_verified: true }, ENV.ADMIN_ROLES), 'ADMIN');
  assert.equal(roleOf({ email: 'boss@xplore.test', email_verified: false }, ENV.ADMIN_ROLES), null);
  assert.equal(roleOf({ email: 'bad@xplore.test', email_verified: true }, ENV.ADMIN_ROLES), null);
  assert.equal(roleOf({ email: 'e@x', email_verified: true }, ENV.ADMIN_ROLES), null);
  assert.equal(roleOf({ email_verified: true }, ENV.ADMIN_ROLES), null);
  assert.equal(roleOf({ email: 'a@b', email_verified: true }, 'not json'), null);
  assert.equal(roleOf({ email: 'a@b', email_verified: true }, undefined), null);
});
test('mayPush: STAFF single token only, ADMIN/OWNER anything', () => {
  assert.equal(mayPush('STAFF', [{ token: 'a' }]), true);
  assert.equal(mayPush('STAFF', [{ topic: 'all' }]), false);
  assert.equal(mayPush('STAFF', [{ token: 'a' }, { token: 'b' }]), false);
  assert.equal(mayPush('ADMIN', [{ topic: 'all' }]), true);
  assert.equal(mayPush('OWNER', [{ token: 'a' }, { token: 'b' }]), true);
  assert.equal(mayPush(null, [{ token: 'a' }]), false);
});

// ---- FCM payload
test('buildFcmMessage shapes topic and token messages', () => {
  const m = buildFcmMessage({ topic: 'members' }, { title: 'T', body: 'B', data: { a: '1' } });
  assert.deepEqual(m.message.topic, 'members');
  assert.deepEqual(m.message.notification, { title: 'T', body: 'B' });
  assert.deepEqual(m.message.data, { a: '1' });
  const n = buildFcmMessage({ token: 'x' }, { title: 'T', body: '', data: {} });
  assert.equal(n.message.token, 'x');
  assert.equal(n.message.data, undefined);
});
test('parsePushRequest validates input', () => {
  assert.equal(parsePushRequest({ target: { topic: 'all' }, title: 'a' }).targets[0].topic, 'all');
  assert.equal(parsePushRequest({ target: { tokens: ['a', 'b'] }, title: 'a' }).targets.length, 2);
  assert.ok(parsePushRequest({ target: { topic: 'a b' }, title: 'a' }).error);
  assert.ok(parsePushRequest({ target: { topic: 'all' } }).error);
  assert.ok(parsePushRequest({ target: {}, title: 'a' }).error);
  assert.ok(parsePushRequest({ target: { tokens: [] }, title: 'a' }).error);
  assert.ok(parsePushRequest({ target: { topic: 'all' }, title: 'a', data: { k: 1 } }).error);
  assert.ok(parsePushRequest({ target: { topic: 'all' }, title: 'a', data: { google_x: '1' } }).error);
  assert.ok(parsePushRequest(null).error);
});

// ---- service account JWT
test('signServiceAccountJwt produces a verifiable RS256 JWT', async () => {
  const sa = JSON.parse(SA);
  const jwt = await signServiceAccountJwt(sa, { nowSec: 1_700_000_000 });
  const [h, p, s] = jwt.split('.');
  const v = createVerify('sha256'); v.update(h + '.' + p);
  assert.equal(v.verify(saKeys.jwk ? { key: saKeys.privateKey } : '', Buffer.from(b64urlToBytes(s))), true);
  const claims = JSON.parse(Buffer.from(p, 'base64url').toString());
  assert.equal(claims.iss, sa.client_email);
  assert.equal(claims.scope, 'https://www.googleapis.com/auth/firebase.messaging');
  assert.equal(claims.exp - claims.iat, 3600);
  assert.equal(JSON.parse(Buffer.from(h, 'base64url').toString()).alg, 'RS256');
});

// ---- CORS and rate limit
test('corsHeaders only allows the configured origin', () => {
  assert.equal(corsHeaders('https://a', 'https://a')['Access-Control-Allow-Origin'], 'https://a');
  assert.equal(corsHeaders('https://evil', 'https://a')['Access-Control-Allow-Origin'], undefined);
  assert.equal(corsHeaders(null, 'https://a')['Access-Control-Allow-Origin'], undefined);
});
test('rate limiter blocks after max and recovers after the window', () => {
  const l = createRateLimiter({ max: 2, windowMs: 1000 });
  assert.equal(l.check('a', 0).ok, true);
  assert.equal(l.check('a', 10).ok, true);
  assert.equal(l.check('a', 20).ok, false);
  assert.equal(l.check('b', 20).ok, true);
  assert.equal(l.check('a', 1500).ok, true);
});

// ---- full handler with mocked fetch
function mockFetch(log, { fcmStatus = 200 } = {}) {
  const jwks = jwksFetch(idKeys.jwk);
  return async (url, init) => {
    url = String(url);
    if (url === ENV.JWKS_URL) return jwks();
    if (url === ENV.TOKEN_URL) { log.push('oauth'); return new Response(JSON.stringify({ access_token: 'AT', expires_in: 3600 }), { status: 200 }); }
    if (url.startsWith(ENV.FCM_BASE)) {
      const body = JSON.parse(init.body);
      log.push({ url, auth: init.headers.Authorization, body });
      if (body.message.token === 'bad') return new Response(JSON.stringify({ error: { status: 'NOT_FOUND', details: [{ errorCode: 'UNREGISTERED' }] } }), { status: 404 });
      return new Response('{"name":"projects/p/messages/1"}', { status: fcmStatus });
    }
    throw new Error('unexpected fetch ' + url);
  };
}
const req = (body, { token, origin = ENV.ADMIN_ORIGIN, method = 'POST', path = '/push' } = {}) => new Request('https://w.test' + path, {
  method, headers: { 'Content-Type': 'application/json', ...(origin ? { Origin: origin } : {}), ...(token ? { Authorization: 'Bearer ' + token } : {}) },
  body: method === 'POST' ? JSON.stringify(body) : undefined,
});
const adminToken = (over) => signJwt(idKeys.privateKey, idClaims(over));

test('GET /health and CORS preflight', async () => {
  const r = await handle(req(null, { method: 'GET', path: '/health' }), ENV);
  assert.equal(r.status, 200);
  assert.equal(r.headers.get('Access-Control-Allow-Origin'), ENV.ADMIN_ORIGIN);
  const o = await handle(new Request('https://w.test/push', { method: 'OPTIONS', headers: { Origin: ENV.ADMIN_ORIGIN } }), ENV);
  assert.equal(o.status, 204);
});
test('POST /push sends to a topic for an admin', async () => {
  const log = [];
  const r = await handle(req({ target: { topic: 'members' }, title: 'Hi', body: 'There', data: { x: '1' } }, { token: adminToken() }), ENV, { fetchFn: mockFetch(log) });
  const j = await r.json();
  assert.equal(r.status, 200);
  assert.equal(j.ok, true); assert.equal(j.sent, 1); assert.deepEqual(j.failed, []);
  const sent = log.find((l) => l.body);
  assert.equal(sent.auth, 'Bearer AT');
  assert.equal(sent.body.message.topic, 'members');
  assert.ok(sent.url.endsWith('/v1/projects/demo-xplore/messages:send'));
});
test('POST /push with tokens reports failures', async () => {
  const log = [];
  const r = await handle(req({ target: { tokens: ['good1', 'bad'] }, title: 'Hi' }, { token: adminToken() }), ENV, { fetchFn: mockFetch(log) });
  const j = await r.json();
  assert.equal(j.sent, 1);
  assert.equal(j.failed.length, 1);
  assert.equal(j.failed[0].error, 'UNREGISTERED');
});
test('POST /push rejects: no token, bad token, non-admin, unverified, wrong origin, bad body', async () => {
  const f = mockFetch([]);
  const body = { target: { topic: 'all' }, title: 'x' };
  assert.equal((await handle(req(body), ENV, { fetchFn: f })).status, 401);
  assert.equal((await handle(req(body, { token: 'abc.def.ghi' }), ENV, { fetchFn: f })).status, 401);
  assert.equal((await handle(req(body, { token: adminToken({ email: 'evil@x.com' }) }), ENV, { fetchFn: f })).status, 403);
  assert.equal((await handle(req(body, { token: adminToken({ email_verified: false }) }), ENV, { fetchFn: f })).status, 403);
  const anon = adminToken({ email: undefined, email_verified: undefined });
  assert.equal((await handle(req(body, { token: anon }), ENV, { fetchFn: f })).status, 403);
  assert.equal((await handle(req(body, { token: adminToken(), origin: 'https://evil.test' }), ENV, { fetchFn: f })).status, 403);
  assert.equal((await handle(req({ target: { topic: 'all' } }, { token: adminToken() }), ENV, { fetchFn: f })).status, 400);
  assert.equal((await handle(req(body, { path: '/nope', token: adminToken() }), ENV, { fetchFn: f })).status, 404);
});
test('STAFF role: single token ok, topic and multi-token get 403 with a clear message', async () => {
  const f = mockFetch([]);
  const t = adminToken({ email: 'staff@xplore.test', sub: 'st1' });
  assert.equal((await handle(req({ target: { token: 'abc' }, title: 'x' }, { token: t }), ENV, { fetchFn: f })).status, 200);
  const r = await handle(req({ target: { topic: 'all' }, title: 'x' }, { token: t }), ENV, { fetchFn: f });
  assert.equal(r.status, 403);
  assert.match((await r.json()).error, /STAFF/);
  assert.equal((await handle(req({ target: { tokens: ['a', 'b'] }, title: 'x' }, { token: t }), ENV, { fetchFn: f })).status, 403);
  assert.equal((await handle(req({ target: { topic: 'members' }, title: 'x' }, { token: adminToken({ email: 'owner@xplore.test' }) }), ENV, { fetchFn: f })).status, 200);
});
test('POST /push is rate limited per admin', async () => {
  const limiter = createRateLimiter({ max: 2, windowMs: 60000 });
  const f = mockFetch([]);
  const go = () => handle(req({ target: { topic: 'all' }, title: 'x' }, { token: adminToken() }), ENV, { fetchFn: f, limiter });
  assert.equal((await go()).status, 200);
  assert.equal((await go()).status, 200);
  const r = await go();
  assert.equal(r.status, 429);
  assert.ok(r.headers.get('Retry-After'));
});
