// XPLORE signing: ECDSA P-256 / SHA-256 with ASN.1 DER signatures, byte-compatible with
// the Android app (Entitlement.kt, Itinerary.kt) and tools/XploreCodeTool.java.
// WebCrypto gives IEEE-P1363 (r||s); the app and the Java tool use DER, so we convert both ways.
import { b64Decode, b64Encode, b64uEncode, b64uDecode, utf8, fromUtf8, toBytes } from './b64.js';

const subtle = globalThis.crypto.subtle;
export const MEMBER_PREFIX = 'XB1-';
export const TRIP_PREFIX = 'XPT1-';
export const MAX_CODE_CHARS = 2000;
export const MAX_TRIP_PAYLOAD_BYTES = 200 * 1024;
export const MAX_TRIP_PACKAGE_CHARS = 300 * 1024;

// ---- DER <-> P1363 ----

function trimInt(b) {
  let i = 0;
  while (i < b.length - 1 && b[i] === 0) i++;
  let out = b.subarray(i);
  if (out[0] & 0x80) { const t = new Uint8Array(out.length + 1); t.set(out, 1); out = t; }
  return out;
}

function derLen(n) {
  if (n < 128) return [n];
  if (n < 256) return [0x81, n];
  return [0x82, n >> 8, n & 255];
}

/** r||s (64 bytes) -> DER SEQUENCE { INTEGER r, INTEGER s } */
export function p1363ToDer(sig) {
  const b = toBytes(sig);
  if (b.length !== 64) throw new Error('P1363 signature must be 64 bytes');
  const r = trimInt(b.subarray(0, 32)), s = trimInt(b.subarray(32));
  const body = [0x02, ...derLen(r.length), ...r, 0x02, ...derLen(s.length), ...s];
  return new Uint8Array([0x30, ...derLen(body.length), ...body]);
}

/** DER -> r||s (64 bytes). Throws on anything that is not a well-formed P-256 ECDSA signature. */
export function derToP1363(der) {
  const b = toBytes(der);
  let i = 0;
  const readLen = () => {
    const f = b[i++];
    if (f === undefined) throw new Error('bad DER');
    if (f < 128) return f;
    const n = f & 0x7f;
    if (n < 1 || n > 2) throw new Error('bad DER length');
    let v = 0;
    for (let k = 0; k < n; k++) { const x = b[i++]; if (x === undefined) throw new Error('bad DER'); v = (v << 8) | x; }
    return v;
  };
  if (b[i++] !== 0x30) throw new Error('bad DER');
  const total = readLen();
  if (i + total !== b.length) throw new Error('bad DER length');
  const out = new Uint8Array(64);
  for (let part = 0; part < 2; part++) {
    if (b[i++] !== 0x02) throw new Error('bad DER integer');
    const len = readLen();
    if (len < 1 || i + len > b.length) throw new Error('bad DER integer');
    let v = b.subarray(i, i + len);
    i += len;
    while (v.length > 1 && v[0] === 0) v = v.subarray(1);
    if (v.length > 32) throw new Error('integer too large');
    out.set(v, part * 32 + (32 - v.length));
  }
  if (i !== b.length) throw new Error('bad DER trailing bytes');
  return out;
}

// ---- keys ----

const ECDSA = { name: 'ECDSA', namedCurve: 'P-256' };

/** Accepts raw PKCS#8 bytes (private.pk8), or text containing base64 / PEM of it. */
export async function importPrivateKey(input) {
  let bytes = toBytes(input);
  const asText = bytes.length < 4000 ? new TextDecoder().decode(bytes) : '';
  if (/^[\x20-\x7e\s]+$/.test(asText) && asText.trim().length > 0) {
    const body = asText.replace(/-----[^-]+-----/g, '').replace(/\s+/g, '');
    bytes = b64Decode(body);
  }
  return subtle.importKey('pkcs8', bytes, ECDSA, false, ['sign']);
}

export async function importPublicKey(b64X509) {
  return subtle.importKey('spki', b64Decode(b64X509), ECDSA, true, ['verify']);
}

export async function fingerprint(b64X509) {
  const h = new Uint8Array(await subtle.digest('SHA-256', b64Decode(b64X509)));
  return Array.from(h, (x) => x.toString(16).padStart(2, '0')).join('').match(/.{2}/g).join(':');
}

/** Sign bytes, return DER signature bytes. */
export async function signBytes(privateKey, bytes) {
  const p1363 = new Uint8Array(await subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, privateKey, toBytes(bytes)));
  return p1363ToDer(p1363);
}

export async function verifyBytes(publicKey, bytes, derSig) {
  try {
    return await subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, publicKey, derToP1363(derSig), toBytes(bytes));
  } catch { return false; }
}

// ---- member code (XB1) ----

/** Same field order as XploreCodeTool.java: {"v":1,"id","name","tier":"MEMBER","exp","iss"} */
export function memberPayloadJson({ id, name, exp, iss }) {
  if (!id || !/^[A-Za-z0-9_-]{4,64}$/.test(id)) throw new Error('bad id');
  if (!Number.isInteger(exp) || exp < 0) throw new Error('bad exp');
  if (!Number.isInteger(iss) || iss < 0) throw new Error('bad iss');
  const n = String(name || '').trim();
  if (!n) throw new Error('name required');
  return '{"v":1,"id":' + JSON.stringify(id) + ',"name":' + JSON.stringify(n) + ',"tier":"MEMBER","exp":' + exp + ',"iss":' + iss + '}';
}

export async function makeMemberCode(privateKey, fields) {
  const payload = utf8(memberPayloadJson(fields));
  const sig = await signBytes(privateKey, payload);
  return MEMBER_PREFIX + b64uEncode(payload) + '.' + b64uEncode(sig);
}

function splitCode(raw, prefix) {
  const code = String(raw).replace(/\s+/g, '').replace(/^﻿/, '');
  if (!code.startsWith(prefix)) return null;
  const parts = code.slice(prefix.length).split('.');
  if (parts.length !== 2 || !parts[0] || !parts[1]) return null;
  try { return { code, payload: b64uDecode(parts[0]), sig: b64uDecode(parts[1]) }; } catch { return null; }
}

/** -> {ok:boolean, reason?:string, payload?:{v,id,name,tier,exp,iss}} (never throws). */
export async function verifyMemberCode(raw, publicKey) {
  const p = splitCode(raw, MEMBER_PREFIX);
  if (!p || p.code.length > MAX_CODE_CHARS) return { ok: false, reason: 'malformed' };
  if (!(await verifyBytes(publicKey, p.payload, p.sig))) return { ok: false, reason: 'bad signature' };
  try {
    const j = JSON.parse(fromUtf8(p.payload));
    if (j.v !== 1 || typeof j.id !== 'string' || typeof j.name !== 'string' || j.tier !== 'MEMBER' ||
        !Number.isInteger(j.exp) || !Number.isInteger(j.iss)) return { ok: false, reason: 'malformed payload' };
    return { ok: true, payload: j };
  } catch { return { ok: false, reason: 'malformed payload' }; }
}

// ---- trip package (XPT1) ----

/** Signs the trip text exactly as given (minus a leading BOM), like the Java tool signs file bytes. */
export async function makeTripPackage(privateKey, tripText) {
  let payload = utf8(String(tripText).replace(/^﻿/, ''));
  if (payload.length > MAX_TRIP_PAYLOAD_BYTES) throw new Error('Trip is bigger than 200 KB.');
  const sig = await signBytes(privateKey, payload);
  return TRIP_PREFIX + b64uEncode(payload) + '.' + b64uEncode(sig);
}

/** -> {ok, reason?, text?} (never throws). Signature only; use trip.js to check the content. */
export async function verifyTripPackage(raw, publicKey) {
  const p = splitCode(raw, TRIP_PREFIX);
  if (!p || p.code.length > MAX_TRIP_PACKAGE_CHARS || p.payload.length > MAX_TRIP_PAYLOAD_BYTES) return { ok: false, reason: 'malformed' };
  if (!(await verifyBytes(publicKey, p.payload, p.sig))) return { ok: false, reason: 'bad signature' };
  return { ok: true, text: fromUtf8(p.payload), code: p.code };
}

export { b64Encode };
