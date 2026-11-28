// Small pure helpers: base64url, CORS, rate limit.

export function b64urlToBytes(s) {
  const b64 = s.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (s.length % 4)) % 4);
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

export function bytesToB64url(bytes) {
  let bin = '';
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function strToB64url(str) { return bytesToB64url(new TextEncoder().encode(str)); }

export function b64urlToJson(s) { return JSON.parse(new TextDecoder().decode(b64urlToBytes(s))); }

/** CORS headers for exactly one allowed origin. Unknown origins get no Allow-Origin header. */
export function corsHeaders(requestOrigin, allowedOrigin) {
  const h = { 'Vary': 'Origin' };
  if (requestOrigin && allowedOrigin && requestOrigin === allowedOrigin) {
    h['Access-Control-Allow-Origin'] = allowedOrigin;
    h['Access-Control-Allow-Methods'] = 'POST, OPTIONS, GET';
    h['Access-Control-Allow-Headers'] = 'Authorization, Content-Type';
    h['Access-Control-Max-Age'] = '600';
  }
  return h;
}

/** Sliding-window in-memory limiter. Per Worker instance only (best effort, free plan). */
export function createRateLimiter({ max = 30, windowMs = 60_000 } = {}) {
  const hits = new Map();
  return {
    check(key, now = Date.now()) {
      const arr = (hits.get(key) || []).filter((t) => now - t < windowMs);
      if (arr.length >= max) {
        hits.set(key, arr);
        return { ok: false, retryAfterSec: Math.ceil((windowMs - (now - arr[0])) / 1000) };
      }
      arr.push(now);
      hits.set(key, arr);
      if (hits.size > 1000) for (const [k, v] of hits) if (!v.some((t) => now - t < windowMs)) hits.delete(k);
      return { ok: true };
    },
  };
}
