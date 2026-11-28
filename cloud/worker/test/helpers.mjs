import { generateKeyPairSync, createSign, sign as nodeSign } from 'node:crypto';
import { strToB64url, bytesToB64url } from '../src/util.js';

export function makeRsa() {
  const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  return {
    jwk: publicKey.export({ format: 'jwk' }),
    pem: privateKey.export({ type: 'pkcs8', format: 'pem' }),
    privateKey,
  };
}

export function signJwt(privateKey, claims, header = { alg: 'RS256', typ: 'JWT', kid: 'k1' }) {
  const input = strToB64url(JSON.stringify(header)) + '.' + strToB64url(JSON.stringify(claims));
  const sig = nodeSign('sha256', Buffer.from(input), privateKey);
  return input + '.' + bytesToB64url(new Uint8Array(sig));
}

export function idClaims(over = {}, projectId = 'demo-xplore', now = Math.floor(Date.now() / 1000)) {
  return { iss: 'https://securetoken.google.com/' + projectId, aud: projectId, sub: 'uid1', iat: now - 10, exp: now + 3000, email: 'boss@xplore.test', email_verified: true, ...over };
}

export function jwksFetch(jwk, kid = 'k1') {
  let calls = 0;
  const fn = async () => { calls++; return new Response(JSON.stringify({ keys: [{ ...jwk, kid, alg: 'RS256', use: 'sig' }] }), { status: 200 }); };
  fn.calls = () => calls;
  return fn;
}
