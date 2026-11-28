// ECIES used for inbox items. Must be identical on every side:
//   ephemeral ECDH P-256 per message; Z = shared secret X coordinate (32 bytes);
//   key = HKDF-SHA256(ikm=Z, salt=empty, info="xplore-inbox-v1", 32 bytes); AES-256-GCM, random 12-byte IV, no AAD;
//   cipher = b64url(ephemeralPublicKeyX509DER) + "." + b64url(iv) + "." + b64url(ciphertext||tag)
import { b64Decode, b64uEncode, b64uDecode, utf8, fromUtf8 } from './b64.js';

const subtle = globalThis.crypto.subtle;
const ECDH = { name: 'ECDH', namedCurve: 'P-256' };
const INFO = utf8('xplore-inbox-v1');

async function deriveAesKey(privateKey, publicKey, usages) {
  const z = await subtle.deriveBits({ name: 'ECDH', public: publicKey }, privateKey, 256);
  const ikm = await subtle.importKey('raw', z, 'HKDF', false, ['deriveKey']);
  return subtle.deriveKey({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: INFO }, ikm,
    { name: 'AES-GCM', length: 256 }, false, usages);
}

export async function importDevicePublicKey(b64X509) {
  return subtle.importKey('spki', b64Decode(b64X509), ECDH, false, []);
}

/** Encrypt plaintext text for a device (public key = base64 X.509). Returns the cipher string. */
export async function eciesEncrypt(devicePublicKeyB64, plaintext) {
  const devPub = await importDevicePublicKey(devicePublicKeyB64);
  const eph = await subtle.generateKey(ECDH, true, ['deriveBits']);
  const key = await deriveAesKey(eph.privateKey, devPub, ['encrypt']);
  const iv = globalThis.crypto.getRandomValues(new Uint8Array(12));
  const ct = new Uint8Array(await subtle.encrypt({ name: 'AES-GCM', iv }, key, utf8(plaintext)));
  const ephPub = new Uint8Array(await subtle.exportKey('spki', eph.publicKey));
  return b64uEncode(ephPub) + '.' + b64uEncode(iv) + '.' + b64uEncode(ct);
}

/** Decrypt (used by tests and the self test; the real receiver is the phone). privateKey = ECDH CryptoKey. */
export async function eciesDecrypt(privateKey, cipher) {
  const parts = String(cipher).split('.');
  if (parts.length !== 3) throw new Error('bad cipher');
  const ephPub = await subtle.importKey('spki', b64uDecode(parts[0]), ECDH, false, []);
  const key = await deriveAesKey(privateKey, ephPub, ['decrypt']);
  const pt = await subtle.decrypt({ name: 'AES-GCM', iv: b64uDecode(parts[1]) }, key, b64uDecode(parts[2]));
  return fromUtf8(new Uint8Array(pt));
}

/** Test helper: a fake phone key pair. publicKey is the base64 X.509 the app would upload. */
export async function makeDeviceKeyPair() {
  const kp = await subtle.generateKey(ECDH, true, ['deriveBits']);
  const spki = new Uint8Array(await subtle.exportKey('spki', kp.publicKey));
  const { b64Encode } = await import('./b64.js');
  return { privateKey: kp.privateKey, publicKeyB64: b64Encode(spki) };
}
