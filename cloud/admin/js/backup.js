// Optional encrypted backup of the private signing key, saved only as a local file.
// PBKDF2-SHA256 (210,000 iterations) -> AES-256-GCM, with a passphrase the owner types. Nothing here touches the network.
import { b64Encode, b64Decode, utf8 } from './b64.js';

const subtle = globalThis.crypto.subtle;
export const ITERATIONS = 210000;

async function aesKey(pass, salt, iterations, usages) {
  const base = await subtle.importKey('raw', utf8(pass), 'PBKDF2', false, ['deriveKey']);
  return subtle.deriveKey({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations }, base, { name: 'AES-GCM', length: 256 }, false, usages);
}

export function passphraseProblem(p) {
  if (!p || p.length < 12) return 'Use a passphrase of at least 12 characters.';
  return '';
}

/** keyBytes = raw private.pk8 bytes. Returns the JSON text to save. */
export async function encryptKeyBackup(keyBytes, pass, fingerprint = '', iterations = ITERATIONS) {
  const bad = passphraseProblem(pass); if (bad) throw new Error(bad);
  const salt = globalThis.crypto.getRandomValues(new Uint8Array(16));
  const iv = globalThis.crypto.getRandomValues(new Uint8Array(12));
  const key = await aesKey(pass, salt, iterations, ['encrypt']);
  const ct = new Uint8Array(await subtle.encrypt({ name: 'AES-GCM', iv }, key, keyBytes));
  return JSON.stringify({ format: 'xplore-key-backup', v: 1, kdf: 'PBKDF2-SHA256', iterations, cipher: 'AES-256-GCM',
    salt: b64Encode(salt), iv: b64Encode(iv), data: b64Encode(ct), fingerprint }, null, 2);
}

export async function decryptKeyBackup(text, pass) {
  const j = JSON.parse(text);
  if (j.format !== 'xplore-key-backup' || j.v !== 1) throw new Error('Not an XPLORE key backup.');
  const key = await aesKey(pass, b64Decode(j.salt), j.iterations, ['decrypt']);
  try { return new Uint8Array(await subtle.decrypt({ name: 'AES-GCM', iv: b64Decode(j.iv) }, key, b64Decode(j.data))); }
  catch { throw new Error('Wrong passphrase, or the file is damaged.'); }
}
