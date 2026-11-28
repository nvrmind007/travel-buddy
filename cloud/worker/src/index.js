// XPLORE push Worker. Routes: GET /health, POST /push. Free Workers plan, no bindings required.
import { corsHeaders, createRateLimiter } from './util.js';
import { verifyIdToken, roleOf, mayPush, GOOGLE_JWKS_URL } from './idtoken.js';
import { parsePushRequest, sendAll } from './fcm.js';

const limiter = createRateLimiter({ max: 30, windowMs: 60_000 });

function json(obj, status, extra) {
  return new Response(JSON.stringify(obj), { status, headers: { 'Content-Type': 'application/json', ...extra } });
}

/** deps lets tests inject fetch and the clock. */
export async function handle(request, env, deps = {}) {
  const fetchFn = deps.fetchFn || fetch;
  const url = new URL(request.url);
  const cors = corsHeaders(request.headers.get('Origin'), env.ADMIN_ORIGIN);

  if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
  if (url.pathname === '/health' && request.method === 'GET') return json({ ok: true, service: 'xplore-push' }, 200, cors);
  if (url.pathname !== '/push') return json({ ok: false, error: 'not found' }, 404, cors);
  if (request.method !== 'POST') return json({ ok: false, error: 'method not allowed' }, 405, cors);

  // Browsers must come from the dashboard origin. Non-browser callers (no Origin) still need a valid admin token.
  const origin = request.headers.get('Origin');
  if (origin && origin !== env.ADMIN_ORIGIN) return json({ ok: false, error: 'origin not allowed' }, 403, cors);

  const auth = request.headers.get('Authorization') || '';
  const m = /^Bearer (.+)$/.exec(auth);
  if (!m) return json({ ok: false, error: 'missing token' }, 401, cors);

  let claims;
  try {
    claims = await verifyIdToken(m[1], { projectId: env.PROJECT_ID, jwksUrl: env.JWKS_URL || GOOGLE_JWKS_URL, fetchFn, nowSec: deps.nowSec });
  } catch (e) { return json({ ok: false, error: 'invalid token' }, 401, cors); }
  const role = roleOf(claims, env.ADMIN_ROLES);
  if (!role) return json({ ok: false, error: 'Forbidden: this account is not an active XPLORE staff member' }, 403, cors);

  const rl = (deps.limiter || limiter).check(claims.sub);
  if (!rl.ok) return json({ ok: false, error: 'rate limited' }, 429, { ...cors, 'Retry-After': String(rl.retryAfterSec) });

  let body;
  try { body = await request.json(); } catch { return json({ ok: false, error: 'invalid json' }, 400, cors); }
  const p = parsePushRequest(body);
  if (p.error) return json({ ok: false, error: p.error }, 400, cors);

  if (!mayPush(role, p.targets)) return json({ ok: false, error: 'Forbidden: the STAFF role may only send a push to a single user. Ask an ADMIN or OWNER to send to groups.' }, 403, cors);

  let sa;
  try { sa = JSON.parse(env.FCM_SERVICE_ACCOUNT); } catch { return json({ ok: false, error: 'server not configured' }, 500, cors); }

  try {
    const r = await sendAll(sa, env.PROJECT_ID, p.targets, p, { fetchFn, tokenUrl: env.TOKEN_URL, fcmBase: env.FCM_BASE });
    return json({ ok: r.sent > 0 || r.failed.length === 0, sent: r.sent, failed: r.failed }, 200, cors);
  } catch (e) {
    return json({ ok: false, sent: 0, failed: [], error: 'push failed' }, 502, cors);
  }
}

export default { fetch: (request, env) => handle(request, env) };
