// FCM HTTP v1: payload builder, service-account JWT signing, OAuth token, send.
import { b64urlToBytes, bytesToB64url, strToB64url } from './util.js';

export const FCM_SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';
export const DEFAULT_TOKEN_URL = 'https://oauth2.googleapis.com/token';

const TOPIC_RE = /^[a-zA-Z0-9-_.~%]{1,900}$/;
const MAX_TOKENS = 500;

/** Validates the request body and returns { error } or { targets:[{topic}|{token}], title, body, data }. */
export function parsePushRequest(body) {
  if (!body || typeof body !== 'object') return { error: 'invalid body' };
  const { target, title, body: text, data } = body;
  if (typeof title !== 'string' || !title || title.length > 200) return { error: 'title required (max 200)' };
  if (text !== undefined && (typeof text !== 'string' || text.length > 2000)) return { error: 'body max 2000' };
  if (!target || typeof target !== 'object') return { error: 'target required' };
  const clean = {};
  if (data !== undefined) {
    if (typeof data !== 'object' || data === null || Array.isArray(data)) return { error: 'data must be object' };
    for (const [k, v] of Object.entries(data)) {
      if (typeof v !== 'string') return { error: 'data values must be strings' };
      if (/^(google|gcm|from)/i.test(k) || k.length > 60 || v.length > 1000) return { error: 'bad data key or size' };
      clean[k] = v;
    }
  }
  let targets;
  if (typeof target.topic === 'string') {
    if (!TOPIC_RE.test(target.topic)) return { error: 'bad topic' };
    targets = [{ topic: target.topic }];
  } else if (typeof target.token === 'string' && target.token) {
    targets = [{ token: target.token }];
  } else if (Array.isArray(target.tokens)) {
    if (target.tokens.length === 0 || target.tokens.length > MAX_TOKENS) return { error: 'tokens 1..' + MAX_TOKENS };
    if (!target.tokens.every((t) => typeof t === 'string' && t.length > 0 && t.length < 500)) return { error: 'bad token' };
    targets = target.tokens.map((token) => ({ token }));
  } else return { error: 'target needs topic, token or tokens' };
  return { targets, title, body: text || '', data: clean };
}

/** Builds one FCM v1 send body. */
export function buildFcmMessage(target, { title, body, data }) {
  const message = {
    ...target,
    notification: { title, body },
    android: { priority: 'HIGH', notification: { channel_id: 'xplore_updates' } },
  };
  if (data && Object.keys(data).length) message.data = data;
  return { message };
}

function pemToDer(pem) {
  const b64 = pem.replace(/-----[^-]+-----/g, '').replace(/\s+/g, '');
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

/** Signs the RS256 JWT-bearer assertion for a service account. Never logs the key. */
export async function signServiceAccountJwt(sa, { nowSec = Math.floor(Date.now() / 1000), scope = FCM_SCOPE, tokenUrl = DEFAULT_TOKEN_URL } = {}) {
  const header = { alg: 'RS256', typ: 'JWT' };
  const claims = { iss: sa.client_email, scope, aud: tokenUrl, iat: nowSec, exp: nowSec + 3600 };
  const signingInput = strToB64url(JSON.stringify(header)) + '.' + strToB64url(JSON.stringify(claims));
  const key = await crypto.subtle.importKey('pkcs8', pemToDer(sa.private_key), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(signingInput));
  return signingInput + '.' + bytesToB64url(new Uint8Array(sig));
}

let tokenCache = { token: null, exp: 0, email: null };
export function resetTokenCache() { tokenCache = { token: null, exp: 0, email: null }; }

export async function getAccessToken(sa, { fetchFn = fetch, tokenUrl = DEFAULT_TOKEN_URL, nowSec = Math.floor(Date.now() / 1000) } = {}) {
  if (tokenCache.token && tokenCache.email === sa.client_email && tokenCache.exp - 120 > nowSec) return tokenCache.token;
  const assertion = await signServiceAccountJwt(sa, { nowSec, tokenUrl });
  const res = await fetchFn(tokenUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=' + encodeURIComponent('urn:ietf:params:oauth:grant-type:jwt-bearer') + '&assertion=' + encodeURIComponent(assertion),
  });
  if (!res.ok) throw new Error('oauth token request failed: ' + res.status);
  const j = await res.json();
  tokenCache = { token: j.access_token, exp: nowSec + (j.expires_in || 3600), email: sa.client_email };
  return j.access_token;
}

/** Sends to all targets. Returns { sent, failed:[{target, error}] }. */
export async function sendAll(sa, projectId, targets, content, { fetchFn = fetch, tokenUrl, fcmBase = 'https://fcm.googleapis.com' } = {}) {
  const accessToken = await getAccessToken(sa, { fetchFn, tokenUrl });
  const url = `${fcmBase}/v1/projects/${encodeURIComponent(projectId)}/messages:send`;
  let sent = 0;
  const failed = [];
  for (let i = 0; i < targets.length; i += 10) {
    const batch = targets.slice(i, i + 10);
    const results = await Promise.all(batch.map(async (t) => {
      try {
        const res = await fetchFn(url, {
          method: 'POST',
          headers: { Authorization: 'Bearer ' + accessToken, 'Content-Type': 'application/json' },
          body: JSON.stringify(buildFcmMessage(t, content)),
        });
        if (res.ok) return null;
        let code = 'HTTP_' + res.status;
        try { const e = await res.json(); code = e?.error?.details?.[0]?.errorCode || e?.error?.status || code; } catch { /* ignore */ }
        return { target: t.token ? t.token.slice(0, 12) + '...' : t.topic, error: code };
      } catch (e) { return { target: t.token ? t.token.slice(0, 12) + '...' : t.topic, error: 'NETWORK' }; }
    }));
    for (const r of results) { if (r) failed.push(r); else sent++; }
  }
  return { sent, failed };
}
