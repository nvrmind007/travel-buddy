// XPLORE Admin: boot, sign-in, role gate, router, shared context.
import { loadConfig } from '../config.js';
import { Cloud } from './cloud.js';
import { KeyStore } from './keystore.js';
import { importPublicKey, fingerprint } from './sign.js';
import { can, visibleNav } from './perms.js';
import { todayDay } from './util.js';
import { h, fill, clear, ago } from './dom.js';

const root = document.getElementById('root');
const VIEWS = {
  home: () => import('./views/home.js'),
  users: () => import('./views/users.js'),
  trips: () => import('./views/trips.js'),
  broadcasts: () => import('./views/broadcasts.js'),
  updates: () => import('./views/updates.js'),
  leads: () => import('./views/leads.js'),
  offline: () => import('./views/offline.js'),
  staff: () => import('./views/staff.js'),
  keys: () => import('./views/keys.js'),
  audit: () => import('./views/audit.js'),
  settings: () => import('./views/settings.js'),
  help: () => import('./views/help.js'),
};

function bigMessage(title, text, ...extra) {
  fill(root, h('div', { class: 'center' }, h('img', { src: 'assets/xplore_wordmark.png', alt: 'XPLORE' }), h('h1', { text: title }), h('p', { text }), ...extra));
}

function toastHost() {
  let t = document.querySelector('.toasts');
  if (!t) { t = h('div', { class: 'toasts', role: 'status', 'aria-live': 'polite' }); document.body.append(t); }
  return t;
}
export function toast(text, kind = '') {
  const el = h('div', { class: 'toast ' + kind, text });
  toastHost().append(el);
  setTimeout(() => el.remove(), kind === 'bad' ? 9000 : 4500);
}

/** Promise<boolean>. `inputs` optional extra elements shown in the dialog (e.g. a reason field). */
export function confirmDialog(title, text, { ok = 'Confirm', danger = false, extra = null } = {}) {
  return new Promise((resolve) => {
    const done = (v) => { overlay.remove(); resolve(v); };
    const okBtn = h('button', { class: danger ? 'danger' : 'primary', text: ok, onclick: () => done(true) });
    const overlay = h('div', { class: 'overlay', role: 'dialog', 'aria-modal': 'true' },
      h('div', { class: 'dialog' }, h('h2', { text: title }), h('p', { text }), extra,
        h('div', { class: 'row' }, okBtn, h('button', { text: 'Cancel', onclick: () => done(false) }))));
    overlay.addEventListener('keydown', (e) => { if (e.key === 'Escape') done(false); });
    document.body.append(overlay);
    (extra && extra.querySelector && extra.querySelector('input,select,textarea')) ? extra.querySelector('input,select,textarea').focus() : okBtn.focus();
  });
}

async function main() {
  let cfg;
  try { cfg = await loadConfig(); } catch (e) { bigMessage('Set-up needed', e.message); return; }
  document.title = 'XPLORE Admin' + (cfg.emulator ? ' (demo emulator)' : '');
  let cloud;
  try { cloud = new Cloud(cfg); } catch (e) { bigMessage('Could not start', 'The Firebase settings in config.json look wrong.'); return; }
  const pubKey = await importPublicKey(cfg.signingPublicKey).catch(() => null);
  if (!pubKey) { bigMessage('Set-up needed', 'The signing public key in config.json is not valid.'); return; }
  const keys = new KeyStore(cfg.signingPublicKey);
  const fp = await fingerprint(cfg.signingPublicKey);

  cloud.onAuth(async (user) => {
    if (!user) return showLogin(cloud, cfg);
    bigMessage('Checking access...', 'One moment.');
    let staff = null;
    try { staff = user.email ? await cloud.loadStaff(user.email) : null; } catch { staff = null; }
    if (!staff) return showNotAdmin(cloud, user);
    cloud.email = user.email.toLowerCase(); cloud.role = staff.role; cloud.staffName = staff.name || user.displayName || '';
    start({ cfg, cloud, keys, pubKey, fp });
  });
}

function showLogin(cloud, cfg) {
  const msg = h('p', { class: 'hint', text: 'Only people added by the owner can use this dashboard.' });
  const email = h('input', { type: 'email', id: 'fake-email', placeholder: 'owner@example.com', value: 'owner@example.com', autocomplete: 'off' });
  fill(root, h('div', { class: 'center' },
    h('img', { src: 'assets/xplore_wordmark.png', alt: 'XPLORE' }),
    h('h1', { text: 'XPLORE Admin' }), msg,
    h('button', { class: 'primary', id: 'btn-google', text: 'Sign in with Google', onclick: async () => {
      try { await cloud.signInGoogle(); } catch (e) { toast('Sign-in did not finish. ' + (e.code === 'auth/popup-blocked' ? 'Allow pop-ups for this page.' : 'Please try again.'), 'bad'); }
    } }),
    cfg.emulator ? h('div', { class: 'card' }, h('h3', { text: 'Demo emulator' }),
      h('p', { class: 'hint', text: 'The Auth emulator can pretend to be Google. Type any email; it must be in the admins collection to get in.' }), email,
      h('p', {}, h('button', { id: 'btn-fake', text: 'Sign in as this email (fake Google)', onclick: async () => {
        try { await cloud.signInFake(email.value.trim().toLowerCase()); } catch (e) { toast('Emulator sign-in failed. Is the Auth emulator running?', 'bad'); }
      } }))) : null));
}

function showNotAdmin(cloud, user) {
  bigMessage('You are not an admin', (user.email || 'This account') + ' is not on the staff list, or has been switched off. Ask the owner to add you, then sign in again.',
    h('p', {}, h('button', { id: 'btn-signout', class: 'primary', text: 'Sign out', onclick: () => cloud.signOut() })));
}

function start({ cfg, cloud, keys, pubKey, fp }) {
  const role = cloud.role;
  const store = { users: [], devices: new Map(), members: [], leads: [], broadcasts: [], appconfig: null, ready: {} };
  const subs = new Set(); // views subscribe to store changes
  const unsubs = [];
  const notify = () => { for (const f of [...subs]) { try { f(); } catch (e) { /* a view error must not stop others */ } } };
  const denied = new Set();
  const watch = (name, path, set, opts) => unsubs.push(cloud.watch(path, (rows) => { set(rows); store.ready[name] = true; notify(); },
    { ...opts, onError: () => { if (!denied.has(name)) { denied.add(name); store.ready[name] = true; notify(); } } }));
  if (can(role, 'users.view')) {
    watch('users', ['users'], (r) => { store.users = r; });
    watch('devices', ['devices'], (r) => { store.devices = new Map(r.map((d) => [d.id, d])); });
  }
  if (can(role, 'leads')) watch('leads', ['leads'], (r) => { store.leads = r.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0)); });
  watch('broadcasts', ['broadcasts'], (r) => { store.broadcasts = r.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0)); });
  unsubs.push(cloud.watchDoc(['appconfig', 'current'], (d) => { store.appconfig = d; store.ready.appconfig = true; notify(); }, () => { store.ready.appconfig = true; }));
  if (can(role, 'offline.codes')) watch('members', ['members'], (r) => { store.members = r; });

  const ctx = {
    cfg, cloud, keys, pubKey, pubB64: cfg.signingPublicKey, fingerprint: fp, role, store,
    can: (a) => can(role, a), today: () => todayDay(),
    subscribe: (f) => { subs.add(f); return () => subs.delete(f); },
    toast, confirm: confirmDialog,
    denied,
    /** Safe wrapper: push never throws; returns {ok, sent, failed, error}. */
    async push(p) { try { const r = await cloud.push(p); return { ok: true, ...r }; } catch (e) { return { ok: false, error: e.message }; } },
    /** Audit record; shows a warning if it could not be written. */
    async audit(action, target, detail) { try { await cloud.audit(action, target, detail); } catch { toast('The action worked but the activity log entry could not be saved.', 'bad'); } },
    userName(uid) { const u = store.users.find((x) => x.id === uid); return u ? (u.name || u.email || uid) : uid; },
  };
  keys.onChange(() => { renderKeybar(); if (!keys.loaded && keys.reason) toast(keys.reason); });
  for (const ev of ['pointerdown', 'keydown']) document.addEventListener(ev, () => keys.touch(), { passive: true });

  const nav = h('nav');
  const main = h('main', { class: 'main' });
  const keybar = h('div', { class: 'keybar' });
  const fileInput = h('input', { type: 'file', id: 'key-file', class: 'sr', 'aria-label': 'Choose private.pk8', onchange: async () => {
    const f = fileInput.files[0]; fileInput.value = '';
    if (!f) return;
    try { await keys.load(new Uint8Array(await f.arrayBuffer())); toast('Signing key loaded. It stays in this tab only.', 'ok'); } catch (e) { toast(e.message, 'bad'); }
  } });
  ctx.pickKey = () => fileInput.click();
  const renderKeybar = () => fill(keybar,
    keys.loaded ? h('span', { class: 'pill ok', id: 'key-status', text: 'Signing key loaded' }) : h('span', { class: 'pill warn', id: 'key-status', text: 'Signing key not loaded' }),
    keys.loaded ? h('button', { class: 'small', id: 'btn-forget', text: 'Forget key', onclick: () => keys.forget('Signing key forgotten.') })
      : h('button', { class: 'small', id: 'btn-load-key', text: 'Load key...', onclick: () => fileInput.click() }));
  renderKeybar();

  fill(root, h('div', { class: 'shell' },
    h('aside', { class: 'side' }, h('img', { src: 'assets/xplore_wordmark.png', alt: 'XPLORE' }), nav),
    h('div', {}, h('div', { class: 'top', style: null },
      h('div', { class: 'who' }, 'Signed in as ', h('b', { text: cloud.staffName || cloud.email }), ' ', h('span', { class: 'pill gold', id: 'role-pill', text: role }), cfg.emulator ? h('span', { class: 'pill warn', text: 'demo emulator' }) : null),
      h('div', { class: 'row' }, keybar, fileInput, h('button', { class: 'small', id: 'btn-signout', text: 'Sign out', onclick: () => { keys.forget(); cloud.signOut(); location.hash = ''; } }))),
      main)));

  let cleanup = null, token = 0;
  async function route() {
    const id = (location.hash.replace(/^#\/?/, '').split('?')[0]) || 'home';
    const allowed = visibleNav(role).map((x) => x[0]);
    const view = allowed.includes(id) ? id : 'home';
    const my = ++token;
    if (cleanup) { try { cleanup(); } catch { /* ignore */ } cleanup = null; }
    for (const s of [...subs]) subs.delete(s);
    fill(nav, ...visibleNav(role).map(([k, label]) => h('a', { href: '#/' + k, class: k === view ? 'on' : '', 'data-nav': k, text: label })));
    clear(main);
    if (id !== view) main.append(h('div', { class: 'notice', text: 'Your role (' + role + ') cannot open that page.' }));
    try {
      const mod = await VIEWS[view]();
      if (my !== token) return;
      const c = await mod.mount(main, ctx);
      if (my !== token) { if (c) c(); return; }
      cleanup = c || null;
    } catch (e) {
      console.warn('view failed', view, e && e.message);
      main.append(h('div', { class: 'notice bad', text: 'This page could not load. Try again.' }));
    }
  }
  window.addEventListener('hashchange', route);
  route();
}

main();
export { ago };
