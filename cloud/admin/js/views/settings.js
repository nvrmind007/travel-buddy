import { h, fill, download } from '../dom.js';
import { membersCsv } from '../util.js';

export function mount(root, ctx) {
  const c = ctx.cfg;
  const row = (k, v, id) => h('tr', {}, h('th', { text: k }), h('td', { class: 'mono', id, text: v || '(not set)' }));
  const keyBox = h('div');
  const renderKey = () => fill(keyBox, h('p', {}, ctx.keys.loaded ? h('span', { class: 'pill ok', text: 'Signing key loaded' }) : h('span', { class: 'pill warn', text: 'Signing key not loaded' }), ' ',
    ctx.keys.loaded ? h('button', { class: 'small', text: 'Forget key', onclick: () => ctx.keys.forget('Signing key forgotten.') }) : h('button', { class: 'small', text: 'Load key...', onclick: () => ctx.pickKey() })),
    h('p', { class: 'hint', text: 'The key lives in this tab only, is never uploaded or saved, and is forgotten after 30 minutes without use or when you sign out.' }));
  renderKey();
  const off = ctx.keys.onChange(renderKey);
  const exportUsers = () => ctx.store.users.map((u) => ({ id: u.id, name: u.name, email: u.email, phone: u.phone || '', country: u.country || '', tier: u.tier, memberUntil: u.memberUntil, revoked: !!u.revoked }));
  root.append(h('h1', { text: 'Settings' }),
    h('div', { class: 'card' }, h('h2', { text: 'Connection' }), h('table', {}, h('tbody', {},
      row('Mode', c.emulator ? 'Demo emulator (no real data)' : 'Live', 'cfg-mode'), row('Firebase project', c.projectId, 'cfg-project'), row('Push Worker', c.workerUrl, 'cfg-worker'), row('Config from', c.source, 'cfg-source'), row('Signed in as', ctx.cloud.email + ' (' + ctx.role + ')', 'cfg-who'))),
      h('p', { class: 'hint', text: 'Only public identifiers are shown. No passwords or private keys are ever in this page.' })),
    h('div', { class: 'card' }, h('h2', { text: 'Signing key' }), keyBox,
      h('p', {}, 'Public key fingerprint (SHA-256):'), h('p', { class: 'mono', id: 'cfg-fp', text: ctx.fingerprint }),
      h('p', {}, h('a', { href: 'selftest.html', text: 'Run the signing self test' }))),
    ctx.can('users.view') ? h('div', { class: 'card' }, h('h2', { text: 'Backup and export' }),
      h('p', { class: 'hint', text: 'Downloads a list of users' + (ctx.can('offline.codes') ? ' or offline codes' : '') + ' to this computer. It contains personal details; keep it private.' }),
      h('div', { class: 'row' },
        h('button', { text: 'Users as JSON', onclick: () => download('xplore-users.json', 'application/json', JSON.stringify(exportUsers(), null, 2)) }),
        h('button', { text: 'Users as CSV', onclick: () => download('xplore-users.csv', 'text/csv', membersCsv(exportUsers().map((u) => ({ id: u.id, name: u.name + ' <' + u.email + '>', tier: u.tier, issuedDay: 0, expDay: u.memberUntil, revoked: u.revoked, note: u.country })))) }),
        ctx.can('offline.codes') ? h('button', { text: 'Offline codes as JSON', onclick: () => download('xplore-offline-codes.json', 'application/json', JSON.stringify(ctx.store.members, null, 2)) }) : null,
        ctx.can('offline.codes') ? h('button', { text: 'Offline codes as CSV', onclick: () => download('xplore-offline-codes.csv', 'text/csv', membersCsv(ctx.store.members)) }) : null)) : null,
    h('div', { class: 'card' }, h('h2', { text: 'Handover' }), h('p', {}, 'Set-up and recovery notes are in ', h('a', { href: '../HANDOVER.md', target: '_blank', rel: 'noopener', text: 'cloud/HANDOVER.md' }), ' in the project folder.')));
  return off;
}
