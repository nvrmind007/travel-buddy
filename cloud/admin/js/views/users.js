import { h, fill, field, fmtDate, ago } from '../dom.js';
import { userMembership, promotionFields, NEVER_DAY } from '../perms.js';
import { dayToDate } from '../util.js';

export function validityPicker() {
  const sel = h('select', { id: 'validity' },
    ...[['30', '30 days'], ['90', '90 days'], ['180', '6 months'], ['365', '1 year'], ['730', '2 years'], ['never', 'No end date'], ['custom', 'Custom days...']].map(([v, l]) => h('option', { value: v, text: l, selected: v === '365' })));
  const custom = h('input', { type: 'number', id: 'validity-custom', min: '1', max: '3650', placeholder: 'days', class: 'hide' });
  sel.addEventListener('change', () => custom.classList.toggle('hide', sel.value !== 'custom'));
  const el = h('div', {}, field('Membership length', sel), custom);
  el.value = () => (sel.value === 'custom' ? custom.value : sel.value);
  return el;
}

export function mount(root, ctx) {
  const q = h('input', { type: 'search', id: 'user-search', placeholder: 'Search name or email', oninput: () => render() });
  const tier = h('select', { id: 'user-tier', onchange: () => render() }, h('option', { value: '', text: 'All tiers' }), ...['MEMBER', 'EXPLORER'].map((t) => h('option', { value: t, text: t })));
  const status = h('select', { id: 'user-status', onchange: () => render() }, h('option', { value: '', text: 'Any status' }), ...['member', 'explorer', 'expired', 'revoked'].map((t) => h('option', { value: t, text: t })));
  const country = h('input', { id: 'user-country', placeholder: 'Country (e.g. in)', size: '10', oninput: () => render() });
  const list = h('div', { class: 'tablewrap' });
  const count = h('small');
  root.append(h('h1', { text: 'Users' }),
    h('p', { class: 'hint', text: 'Everyone who signed up in the app. A client signs up first, then staff set them to Member here.' }),
    h('div', { class: 'row' }, q, tier, status, country, count), list);

  const act = async (u, what) => {
    const cloud = ctx.cloud, today = ctx.today(), who = u.name || u.email || u.id;
    try {
      if (what === 'promote') {
        const picker = validityPicker();
        const ok = await ctx.confirm('Make ' + who + ' a Member', 'They get Member features in the app straight away.', { ok: 'Make Member', extra: picker });
        if (!ok) return;
        const f = promotionFields(picker.value(), today);
        await cloud.set(['users', u.id], f, true);
        await ctx.audit('user.promote', u.id, who + ' -> MEMBER until ' + (f.memberUntil === NEVER_DAY ? 'no end date' : dayToDate(f.memberUntil)));
        ctx.toast(who + ' is now a Member.', 'ok');
      } else if (what === 'downgrade') {
        if (!(await ctx.confirm('Downgrade ' + who, 'They go back to Explorer (free). Nothing of theirs is deleted.', { ok: 'Downgrade', danger: true }))) return;
        await cloud.set(['users', u.id], { tier: 'EXPLORER', memberUntil: 0 }, true);
        await ctx.audit('user.downgrade', u.id, who + ' -> EXPLORER');
        ctx.toast(who + ' is now an Explorer.', 'ok');
      } else if (what === 'revoke' || what === 'unrevoke') {
        const rev = what === 'revoke';
        if (!(await ctx.confirm((rev ? 'Revoke ' : 'Restore ') + who, rev ? 'Their account is marked revoked and loses Member features.' : 'Their account is no longer marked revoked.', { ok: rev ? 'Revoke' : 'Restore', danger: rev }))) return;
        await cloud.set(['users', u.id], { revoked: rev }, true);
        await ctx.audit(rev ? 'user.revoke' : 'user.unrevoke', u.id, who);
        ctx.toast(rev ? who + ' is revoked.' : who + ' is restored.', 'ok');
      }
    } catch (e) { ctx.toast(e.message && e.message.includes('permission') ? 'Your role is not allowed to do that.' : (e.message || 'That did not work.'), 'bad'); }
  };

  const render = () => {
    const today = ctx.today(), s = (q.value || '').trim().toLowerCase(), c = country.value.trim().toLowerCase();
    let rows = ctx.store.users.filter((u) => (!s || (u.name || '').toLowerCase().includes(s) || (u.email || '').toLowerCase().includes(s))
      && (!tier.value || u.tier === tier.value) && (!status.value || userMembership(u, today) === status.value) && (!c || (u.country || '').toLowerCase() === c));
    rows = rows.sort((a, b) => (a.name || '').localeCompare(b.name || ''));
    count.textContent = rows.length + ' of ' + ctx.store.users.length;
    if (!rows.length) return fill(list, h('p', { class: 'hint', text: ctx.denied.has('users') ? 'Your role cannot read users.' : 'No users match.' }));
    fill(list, h('table', { id: 'users-table' }, h('thead', {}, h('tr', {}, ...['Name', 'Email', 'Country', 'Membership', 'Until', 'Device', 'Actions'].map((x) => h('th', { text: x })))),
      h('tbody', {}, ...rows.map((u) => {
        const m = userMembership(u, today), dev = ctx.store.devices.get(u.id);
        const cls = { member: 'ok', explorer: '', expired: 'warn', revoked: 'bad' }[m];
        const btn = (label, what, danger) => h('button', { class: 'small' + (danger ? ' danger' : ''), 'data-act': what, text: label, onclick: () => act(u, what) });
        return h('tr', { 'data-uid': u.id },
          h('td', {}, h('b', { text: u.name || '(no name)' }), u.phone ? h('div', { class: 'hint', text: u.phone }) : null), h('td', { class: 'mono', text: u.email || '' }), h('td', { text: (u.country || '').toUpperCase() }),
          h('td', {}, h('span', { class: 'pill ' + cls, text: m })),
          h('td', { text: u.tier === 'MEMBER' ? (u.memberUntil >= NEVER_DAY ? 'no end date' : u.memberUntil ? dayToDate(u.memberUntil) : '') : '' }),
          h('td', {}, dev ? h('span', { class: 'pill ok', text: 'registered' }) : h('span', { class: 'pill', text: 'none' }), dev ? h('div', { class: 'hint', text: 'seen ' + ago(dev.updatedAt) + (dev.appVersion ? ', app ' + dev.appVersion : '') }) : null),
          h('td', {}, h('div', { class: 'actions' },
            ctx.can('users.tier') ? (u.tier === 'MEMBER' ? [btn('Renew / change', 'promote'), btn('Downgrade', 'downgrade', true)] : btn('Make Member', 'promote')) : null,
            ctx.can('users.revoke') ? (u.revoked ? btn('Restore', 'unrevoke') : btn('Revoke', 'revoke', true)) : null,
            dev && ctx.can('trips.send') ? h('a', { class: 'pill', href: '#/trips?uid=' + encodeURIComponent(u.id), text: 'Send trip' }) : null)));
      }))));
  };
  render();
  return ctx.subscribe(render);
}
