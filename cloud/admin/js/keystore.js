// Holds the XPLORE PRIVATE signing key in memory only: never uploaded, never put in localStorage/IndexedDB.
// It is imported as a non-extractable WebCrypto key, so even this page's own code cannot read the raw bytes back.
import { importPrivateKey, importPublicKey, signBytes, verifyBytes } from './sign.js';

export const IDLE_MS = 30 * 60 * 1000;

export class KeyStore {
  constructor(publicKeyB64, idleMs = IDLE_MS) {
    this.publicKeyB64 = publicKeyB64;
    this.idleMs = idleMs;
    this.key = null;
    this.loadedAt = 0;
    this.expiresAt = 0;
    this.timer = null;
    this.listeners = new Set();
    this.reason = '';
  }
  get loaded() { return !!this.key; }
  onChange(fn) { this.listeners.add(fn); return () => this.listeners.delete(fn); }
  emit() { for (const f of this.listeners) { try { f(); } catch { /* ignore */ } } }

  /** bytes of private.pk8 (or base64/PEM text). Throws a plain-English Error if it is not the XPLORE key. */
  async load(bytes) {
    let key;
    try { key = await importPrivateKey(bytes); } catch { throw new Error('That file is not a valid private key (expected private.pk8).'); }
    const probe = new Uint8Array([1, 2, 3, 4]);
    const sig = await signBytes(key, probe);
    const pub = await importPublicKey(this.publicKeyB64);
    if (!(await verifyBytes(pub, probe, sig))) throw new Error('This key does not match the XPLORE public key in the app, so the codes it makes would not work. Wrong file?');
    this.key = key; this.loadedAt = Date.now();
    this.touch(); this.emit();
  }

  touch() {
    if (!this.key) return;
    this.expiresAt = Date.now() + this.idleMs;
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.forget('Signing key forgotten after 30 minutes without use.'), this.idleMs);
  }

  forget(reason = '') {
    clearTimeout(this.timer); this.timer = null;
    const had = !!this.key;
    this.key = null; this.expiresAt = 0; this.reason = reason;
    if (had) this.emit();
  }

  /** Use the key: resets the idle timer. Throws if not loaded. */
  use() {
    if (!this.key) throw new Error('Load your signing key first (top right of the page).');
    this.touch();
    return this.key;
  }
}
