import { h, fill, fmtDate } from '../dom.js';
import { userMembership } from '../perms.js';
import { handledSet } from './leads.js';

export function mount(root, ctx) {
  const box = h('div');
  root.append(h('h1', { text: 'Home' }), box);
  const render = () => {
    const s = ctx.store, today = ctx.today();
    const st = { member: 0, explorer: 0, expired: 0, revoked: 0 };
    for (const u of s.users) st[userMembership(u, today)]++;
    const handled = handledSet();
    const newLeads = s.leads.filter((l) => !handled.has(l.id)).length;
    const stat = (n, label, id) => h('div', { class: 'stat', id }, h('b', { text: String(n) }), h('span', { text: label }));
    const a = s.appconfig;
    fill(box,
      h('div', { class: 'grid' },
        stat(s.users.length, 'Signed-up users', 'st-users'), stat(st.member, 'Active members', 'st-members'), stat(st.explorer, 'Explorers', 'st-explorers'),
        stat(st.expired, 'Expired members', 'st-expired'), stat(st.revoked, 'Revoked', 'st-revoked'),
        stat(s.devices.size, 'Devices registered', 'st-devices'), stat(newLeads, 'New leads', 'st-leads')),
      h('div', { class: 'card' }, h('h2', { text: 'Latest app version' }),
        a ? h('p', {}, h('b', { text: a.latestVersionName || '?' }), ' (code ' + a.latestVersionCode + '), minimum allowed code ' + a.minVersionCode + '. Updated ' + fmtDate(a.updatedAt))
          : h('p', { class: 'hint', text: 'Not set yet. ' + (ctx.can('appupdate') ? 'Use App updates.' : '') })),
      h('div', { class: 'card' }, h('h2', { text: 'Latest broadcasts' }),
        s.broadcasts.length ? h('ul', {}, ...s.broadcasts.slice(0, 5).map((b) => h('li', {}, h('b', { text: b.title }), ' ', h('small', { text: '(' + b.audience + (b.country ? ', ' + b.country : '') + ') ' + fmtDate(b.createdAt) }))))
          : h('p', { class: 'hint', text: 'None yet.' })),
      ctx.denied.size ? h('div', { class: 'notice', text: 'Some data is hidden from your role: ' + [...ctx.denied].join(', ') + '.' }) : null);
  };
  render();
  return ctx.subscribe(render);
}
