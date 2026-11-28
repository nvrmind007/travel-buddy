// Firebase wiring (Auth + Firestore), Worker push, audit log. Everything goes through this one object.
import { initializeApp } from '../vendor/firebase-app.js';
import { getAuth, connectAuthEmulator, GoogleAuthProvider, signInWithPopup, signInWithCredential, onAuthStateChanged, signOut } from '../vendor/firebase-auth.js';
import { getFirestore, connectFirestoreEmulator, collection, doc, getDoc, getDocs, setDoc, deleteDoc, onSnapshot, query, orderBy, limit, writeBatch, Timestamp, serverTimestamp } from '../vendor/firebase-firestore.js';

export class Cloud {
  constructor(cfg) {
    this.cfg = cfg;
    this.app = initializeApp(cfg.firebase);
    this.auth = getAuth(this.app);
    this.db = getFirestore(this.app);
    if (cfg.emulator) {
      const e = cfg.emulatorHosts;
      connectAuthEmulator(this.auth, `http://${e.host}:${e.authPort}`, { disableWarnings: true });
      connectFirestoreEmulator(this.db, e.host, e.firestorePort);
    }
    this.email = ''; this.role = ''; this.staffName = '';
  }

  onAuth(cb) { return onAuthStateChanged(this.auth, cb); }
  signInGoogle() { return signInWithPopup(this.auth, new GoogleAuthProvider()); }
  /** Emulator only: the Auth emulator's fake Google credential, no popup. */
  signInFake(email, name = 'Test Admin') {
    const token = JSON.stringify({ sub: 'fake-' + email, email, email_verified: true, name });
    return signInWithCredential(this.auth, GoogleAuthProvider.credential(token));
  }
  signOut() { return signOut(this.auth); }
  get user() { return this.auth.currentUser; }

  /** admins/{email} -> {role, name, active} or null. */
  async loadStaff(email) {
    const s = await getDoc(doc(this.db, 'admins', email.toLowerCase()));
    if (!s.exists()) return null;
    const d = s.data();
    const role = ['OWNER', 'ADMIN', 'STAFF'].includes(d.role) ? d.role : '';
    if (!role || d.active === false) return null;
    return { role, name: d.name || '', active: true };
  }

  col(...p) { return collection(this.db, ...p); }
  ref(...p) { return doc(this.db, ...p); }
  async get(...p) { const s = await getDoc(this.ref(...p)); return s.exists() ? { id: s.id, ...conv(s.data()) } : null; }
  async list(path, order, n = 200) {
    const q = order ? query(this.col(...path), orderBy(order, 'desc'), limit(n)) : query(this.col(...path), limit(n));
    return (await getDocs(q)).docs.map((d) => ({ id: d.id, ...conv(d.data()) }));
  }
  set(path, data, merge = false) { return setDoc(this.ref(...path), data, { merge }); }
  del(...p) { return deleteDoc(this.ref(...p)); }
  batch() { return writeBatch(this.db); }
  /** Live list. onError is called once if the rules refuse (e.g. role cannot read it). */
  watch(path, cb, { order, n = 500, onError } = {}) {
    const q = order ? query(this.col(...path), orderBy(order, 'desc'), limit(n)) : query(this.col(...path), limit(n));
    return onSnapshot(q, (s) => cb(s.docs.map((d) => ({ id: d.id, ...conv(d.data()) }))), (e) => { if (onError) onError(e); });
  }
  watchDoc(path, cb, onError) {
    return onSnapshot(this.ref(...path), (s) => cb(s.exists() ? { id: s.id, ...conv(s.data()) } : null), (e) => { if (onError) onError(e); });
  }
  static now() { return serverTimestamp(); }
  static ts(ms) { return Timestamp.fromMillis(ms); }

  /** One audit record per admin action. `detail` must stay short and free of private trip content. */
  async audit(action, target = '', detail = '') {
    const id = Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
    await setDoc(this.ref('audit', id), { actorEmail: this.email, action, target: String(target).slice(0, 120), detail: String(detail).slice(0, 300), at: serverTimestamp() });
  }

  /** Calls the Cloudflare Worker. target = {topic}|{token}|{tokens}. Resolves to {ok,sent,failed} or throws a plain Error. */
  async push({ target, title, body, data = {} }) {
    if (!this.cfg.workerUrl) throw new Error('No Worker URL in config, so no push was sent.');
    const idToken = await this.user.getIdToken();
    const strData = {}; for (const [k, v] of Object.entries(data)) strData[k] = String(v);
    let r;
    try {
      r = await fetch(this.cfg.workerUrl + '/push', {
        method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + idToken },
        body: JSON.stringify({ target, title, body, data: strData }),
      });
    } catch { throw new Error('Could not reach the push Worker at ' + this.cfg.workerUrl + '.'); }
    let j = {}; try { j = await r.json(); } catch { /* not json */ }
    if (!r.ok || j.ok === false) throw new Error('Push refused (' + r.status + ')' + (j.error ? ': ' + j.error : '') + '.');
    return j;
  }
}

function conv(d) {
  const o = {};
  for (const [k, v] of Object.entries(d)) o[k] = v && typeof v.toMillis === 'function' ? v.toMillis() : v;
  return o;
}
