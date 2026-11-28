import { h, fill, field, fmtDate, download } from '../dom.js';
import { Cloud } from '../cloud.js';
import { encryptKeyBackup, passphraseProblem } from '../backup.js';
import { randomId } from '../util.js';

const STATUSES = ['ACTIVE', 'RETIRED', 'COMPROMISED'];

export function mount(root, ctx) {
  const hex = ctx.fingerprint.replace(/:/g, '');
  const f = { label: h('input', { id: 'kr-label', placeholder: 'e.g. XPLORE signing key 2026' }), fp: h('input', { id: 'kr-fp', value: hex, class: 'mono' }),
    holder: h('input', { id: 'kr-holder', placeholder: 'Who keeps the private key' }), note: h('input', { id: 'kr-note' }), hint: h('input', { id: 'kr-hint', placeholder: 'Where the backup is (not the key itself)' }),
    status: h('select', { id: 'kr-status' }, ...STATUSES.map((s) => h('option', { value: s, text: s }))) };
  const msg = h('div'), list = h('div');
  let rows = [];
  const fail = (e) => ctx.toast(e.message && e.message.includes('permission') ? 'Your role is not allowed to do that.' : (e.message || 'That did not work.'), 'bad');

  const add = h('button', { class: 'primary', id: 'kr-add', text: 'Save key record', onclick: async () => {
    fill(msg);
    const fp = f.fp.value.trim().toLowerCase();
    if (!f.label.value.trim()) return fill(msg, h('div', { class: 'notice bad', text: 'Add a label.' }));
    if (!/^[0-9a-f]{64}$/.test(fp)) return fill(msg, h('div', { class: 'notice bad', text: 'The fingerprint must be 64 hex characters (SHA-256 of the public key).' }));
    if (!f.holder.value.trim()) return fill(msg, h('div', { class: 'notice bad', text: 'Say who holds the key.' }));
    try {
      const id = randomId(8);
      await ctx.cloud.set(['keyrecords', id], { label: f.label.value.trim(), fingerprint: fp, algo: 'ECDSA-P256-SHA256', createdAt: Cloud.now(), status: f.status.value, holder: f.holder.value.trim(), note: f.note.value.trim(), backupHint: f.hint.value.trim() });
      await ctx.audit('keyrecord.add', id, f.label.value.trim() + ' ' + fp.slice(0, 12));
      ctx.toast('Saved.', 'ok');
    } catch (e) { fail(e); }
  } });

  // encrypted local backup
  const pkFile = h('input', { type: 'file', id: 'bk-file', 'aria-label': 'private.pk8' });
  const p1 = h('input', { type: 'password', id: 'bk-pass', autocomplete: 'new-password' }), p2 = h('input', { type: 'password', id: 'bk-pass2', autocomplete: 'new-password' });
  const bkMsg = h('div');
  const backup = h('button', { id: 'bk-go', text: 'Download encrypted key backup', onclick: async () => {
    fill(bkMsg);
    try {
      const file = pkFile.files[0]; if (!file) throw new Error('Choose private.pk8 first.');
      const bad = passphraseProblem(p1.value); if (bad) throw new Error(bad);
      if (p1.value !== p2.value) throw new Error('The two passphrases are different.');
      const bytes = new Uint8Array(await file.arrayBuffer());
      const probe = ctx.keys;
      // Check it really is the XPLORE key before wrapping it, using a throw-away KeyStore so the loaded key is untouched.
      const { KeyStore } = await import('../keystore.js');
      await new KeyStore(ctx.pubB64).load(bytes);
      const text = await encryptKeyBackup(bytes, p1.value, hex);
      download('xplore-key-backup-' + hex.slice(0, 8) + '.json', 'application/json', text);
      await ctx.audit('keyrecord.backup', hex.slice(0, 12), 'encrypted backup downloaded');
      p1.value = ''; p2.value = ''; pkFile.value = '';
      fill(bkMsg, h('div', { class: 'notice ok', text: 'Saved to your Downloads folder. Move it to a safe place. Without the passphrase it cannot be opened, and the passphrase cannot be recovered.' }));
      void probe;
    } catch (e) { fill(bkMsg, h('div', { class: 'notice bad', text: e.message })); }
  } });

  const render = () => {
    if (!rows.length) return fill(list, h('p', { class: 'hint', text: 'No key records yet.' }));
    fill(list, h('div', { class: 'tablewrap' }, h('table', { id: 'kr-table' }, h('thead', {}, h('tr', {}, ...['Label', 'Fingerprint', 'Holder', 'Status', 'Backup', 'Added'].map((x) => h('th', { text: x })))),
      h('tbody', {}, ...rows.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0)).map((r) => {
        const sel = h('select', { 'aria-label': 'Status of ' + r.label, onchange: async () => {
          if (!(await ctx.confirm('Change key status', r.label + ' becomes ' + sel.value + '.', { ok: 'Change', danger: sel.value === 'COMPROMISED' }))) { sel.value = r.status; return; }
          try { await ctx.cloud.set(['keyrecords', r.id], { status: sel.value }, true); await ctx.audit('keyrecord.status', r.id, r.status + ' -> ' + sel.value); } catch (e) { sel.value = r.status; fail(e); }
        } }, ...STATUSES.map((s) => h('option', { value: s, text: s, selected: s === r.status })));
        return h('tr', { 'data-id': r.id }, h('td', {}, h('b', { text: r.label }), r.note ? h('div', { class: 'hint', text: r.note }) : null),
          h('td', { class: 'mono', text: r.fingerprint + (r.fingerprint === hex ? '  (this app)' : '') }), h('td', { text: r.holder }), h('td', {}, sel), h('td', { text: r.backupHint || '' }), h('td', { text: fmtDate(r.createdAt) }));
      })))));
  };
  root.append(h('h1', { text: 'Key records' }),
    h('div', { class: 'notice ok', text: 'The private key itself is NEVER stored in the cloud. These records only note which key exists, its fingerprint and who holds it.' }),
    h('div', { class: 'card' }, h('h3', { text: 'Key in this browser' }),
      h('p', {}, ctx.keys.loaded ? h('span', { class: 'pill ok', text: 'Loaded and matches the app' }) : h('span', { class: 'pill warn', text: 'Not loaded' })),
      h('p', {}, 'Public key fingerprint (SHA-256): ', h('span', { class: 'mono', id: 'kr-loaded-fp', text: ctx.keys.loaded ? hex : '(load the key to confirm)' })),
      h('p', { class: 'hint', text: 'The page checks that your loaded private key matches the public key in the app by signing and verifying a test message. A private key cannot be turned into a fingerprint without that match, so the fingerprint shown is the app public key it matched.' })),
    h('div', { class: 'card' }, h('h2', { text: 'Add a record' }), h('div', { class: 'row' }, field('Label', f.label), field('Status', f.status)), field('Fingerprint', f.fp),
      h('div', { class: 'row' }, field('Holder', f.holder), field('Backup hint', f.hint)), field('Note', f.note), add, msg),
    list,
    h('div', { class: 'card' }, h('h2', { text: 'Encrypted key backup (optional)' }),
      h('p', { class: 'hint', text: 'Pick your private.pk8 and type a passphrase. The page makes an encrypted file (PBKDF2-SHA256, 210,000 rounds, then AES-GCM) and saves it on this computer only. Nothing is uploaded. Keep the passphrase somewhere other than the backup.' }),
      field('private.pk8', pkFile), h('div', { class: 'row' }, field('Passphrase (12+ characters)', p1), field('Repeat passphrase', p2)), backup, bkMsg));
  const un = ctx.cloud.watch(['keyrecords'], (r) => { rows = r; render(); }, { onError: () => fill(list, h('p', { class: 'hint', text: 'Could not read key records.' })) });
  render();
  return un;
}
