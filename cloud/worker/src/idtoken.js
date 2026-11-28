// Firebase ID token verification (RS256) against a JWKS. No network here except the injected fetch.
import { b64urlToBytes, b64urlToJson } from './util.js';

export const GOOGLE_JWKS_URL = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';

let jwksCache = { url: null, keys: null, at: 0 };

export async function getJwks(url, fetchFn = fetch, now = Date.now()) {
  if (jwksCache.url === url && jwksCache.keys && now - jwksCache.at < 3600_000) return jwksCache.keys;
  const res = await fetchFn(url);
  if (!res.ok) throw new Error('jwks fetch failed');
  const body = await res.json();
  jwksCache = { url, keys: body.keys || [], at: now };
  return jwksCache.keys;
}
export function resetJwksCache() { jwksCache = { url: null, keys: null, at: 0 }; }

/**
 * Verifies a Firebase ID token. Returns the claims or throws Error with a short reason.
 * opts: { projectId, jwksUrl, fetchFn, nowSec }
 */
export async function verifyIdToken(token, opts) {
  const { projectId, jwksUrl = GOOGLE_JWKS_URL, fetchFn = fetch, nowSec = Math.floor(Date.now() / 1000) } = opts;
  if (typeof token !== 'string') throw new Error('no token');
  const parts = token.split('.');
  if (parts.length !== 3) throw new Error('malformed token');
  let header, claims;
  try { header = b64urlToJson(parts[0]); claims = b64urlToJson(parts[1]); } catch { throw new Error('malformed token'); }
  if (header.alg !== 'RS256') throw new Error('bad alg');
  if (!header.kid) throw new Error('no kid');

  let keys = await getJwks(jwksUrl, fetchFn);
  let jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) { // keys may have rotated: refetch once
    resetJwksCache();
    keys = await getJwks(jwksUrl, fetchFn);
    jwk = keys.find((k) => k.kid === header.kid);
  }
  if (!jwk) throw new Error('unknown key');

  const key = await crypto.subtle.importKey('jwk', { ...jwk, alg: 'RS256', ext: true }, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
  const ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, b64urlToBytes(parts[2]), new TextEncoder().encode(parts[0] + '.' + parts[1]));
  if (!ok) throw new Error('bad signature');

  const skew = 60;
  if (claims.aud !== projectId) throw new Error('bad audience');
  if (claims.iss !== 'https://securetoken.google.com/' + projectId) throw new Error('bad issuer');
  if (typeof claims.exp !== 'number' || claims.exp + skew < nowSec) throw new Error('expired');
  if (typeof claims.iat !== 'number' || claims.iat - skew > nowSec) throw new Error('issued in future');
  if (!claims.sub || typeof claims.sub !== 'string') throw new Error('no subject');
  return claims;
}

/** Role lookup from the ADMIN_ROLES secret (JSON {"email":"OWNER|ADMIN|STAFF"}). Needs a verified email. Returns role or null. */
export function roleOf(claims, adminRolesJson) {
  if (!claims || claims.email_verified !== true || typeof claims.email !== 'string') return null;
  let map;
  try { map = typeof adminRolesJson === 'string' ? JSON.parse(adminRolesJson) : adminRolesJson; } catch { return null; }
  if (!map || typeof map !== 'object') return null;
  const email = claims.email.toLowerCase();
  for (const [k, v] of Object.entries(map)) {
    if (k.trim().toLowerCase() === email) return ['OWNER', 'ADMIN', 'STAFF'].includes(v) ? v : null;
  }
  return null;
}

/** STAFF may push only to one device token. OWNER and ADMIN may push to topics and many tokens. */
export function mayPush(role, targets) {
  if (role === 'OWNER' || role === 'ADMIN') return true;
  if (role === 'STAFF') return targets.length === 1 && !!targets[0].token;
  return false;
}
