import { h, fill, field, fmtDate } from '../dom.js';
import { Cloud } from '../cloud.js';
import { ROLES } from '../perms.js';

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function mount(root, ctx) {
  const email = h('input', { id: 'st-email', type: 'email', placeholder: 'name@gmail.com' });
  const name = h('input', { id: 'st-name', maxlength: '80' });
  const role = h('select', { id: 'st-role' }, ...ROLES.filter((r) => r !== 'OWNER').concat('OWNER').map((r) => h('option', { value: r, text: r, selected: r === 'STAFF' })));
  const msg = h('div'), list = h('div');
  let rows = [];
  const fail = (e) => ctx.toast(e.message && e.message.includes('permission') ? 'Your role is not allowed to do that.' : (e.message || 'That did not work.'), 'bad');

  const add = h('button', { class: 'primary', id: 'st-add', text: 'Add staff member', onclick: async () => {
    fill(msg);
    const em = email.value.trim().toLowerCase();
    if (!EMAIL.test(em)) return fill(msg, h('div', { class: 'notice bad', text: 'Enter a valid email address. It must be the Google account they sign in with.' }));
    if (!name.value.trim()) return fill(msg, h('div', { class: 'notice bad', text: 'Add their name.' }));
    if (role.value === 'OWNER' && !(await ctx.confirm('Add another OWNER?', 'Owners can do everything, including managing staff and key records.', { ok: 'Add owner', danger: true }))) return;
    try {
      const exists = rows.find((r) => r.id === em);
      if (exists && !(await ctx.confirm('Already on the list', 'This replaces their current role and name.', { ok: 'Replace' }))) return;
      if (exists) await ctx.cloud.set(['admins', em], { role: role.value, name: name.value.trim(), active: true }, true);
      else await ctx.cloud.set(['admins', em], { role: role.value, name: name.value.trim(), active: true, createdAt: Cloud.now(), createdBy: ctx.cloud.email });
      await ctx.audit('staff.add', em, role.value);
      email.value = ''; name.value = ''; ctx.toast('Added ' + em + '.', 'ok');
    } catch (e) { fail(e); }
  } });

  const render = () => {
    if (!rows.length) return fill(list, h('p', { class: 'hint', text: 'Loading...' }));
    const owners = rows.filter((r) => r.role === 'OWNER' && r.active !== false).length;
    fill(list, h('div', { class: 'tablewrap' }, h('table', { id: 'staff-table' }, h('thead', {}, h('tr', {}, ...['Email', 'Name', 'Role', 'Active', 'Added', ''].map((x) => h('th', { text: x })))),
      h('tbody', {}, ...rows.sort((a, b) => a.id.localeCompare(b.id)).map((r) => {
        const self = r.id === ctx.cloud.email;
        const lastOwner = r.role === 'OWNER' && r.active !== false && owners <= 1;
        const sel = h('select', { 'aria-label': 'Role for ' + r.id, 'data-role-for': r.id, disabled: self || lastOwner, onchange: async () => {
          if (!(await ctx.confirm('Change role', r.id + ' becomes ' + sel.value + '.', { ok: 'Change', danger: sel.value === 'OWNER' }))) { sel.value = r.role; return; }
          try { await ctx.cloud.set(['admins', r.id], { role: sel.value }, true); await ctx.audit('staff.role', r.id, r.role + ' -> ' + sel.value); } catch (e) { sel.value = r.role; fail(e); }
        } }, ...ROLES.map((x) => h('option', { value: x, text: x, selected: x === r.role })));
        return h('tr', { 'data-email': r.id }, h('td', { class: 'mono', text: r.id }), h('td', { text: r.name || '' }), h('td', {}, sel),
          h('td', {}, h('span', { class: 'pill ' + (r.active === false ? 'bad' : 'ok'), text: r.active === false ? 'off' : 'on' })), h('td', { text: fmtDate(r.createdAt) }),
          h('td', {}, h('button', { class: 'small' + (r.active === false ? '' : ' danger'), 'data-act': 'toggle', disabled: self || lastOwner, title: self ? 'You cannot switch yourself off' : lastOwner ? 'The last owner cannot be switched off' : '', text: r.active === false ? 'Reactivate' : 'Deactivate', onclick: async () => {
            const on = r.active === false;
            if (!(await ctx.confirm((on ? 'Reactivate ' : 'Deactivate ') + r.id, on ? 'They can sign in again.' : 'The dashboard refuses them from their next sign-in or page load, and the database refuses their changes straight away.', { ok: on ? 'Reactivate' : 'Deactivate', danger: !on }))) return;
            try { await ctx.cloud.set(['admins', r.id], { active: on }, true); await ctx.audit(on ? 'staff.activate' : 'staff.deactivate', r.id, r.role); } catch (e) { fail(e); }
          } })));
      })))));
  };
  root.append(h('h1', { text: 'Staff' }),
    h('p', { class: 'hint', text: 'Owner only. Owner: everything. Admin: users, trips, broadcasts, app updates, leads, offline codes. Staff: view users, send trips to one client, handle leads.' }),
    h('div', { class: 'card' }, h('div', { class: 'row' }, field('Google email', email), field('Name', name), field('Role', role)), add, msg), list);
  const un = ctx.cloud.watch(['admins'], (r) => { rows = r; render(); }, { onError: () => fill(list, h('p', { class: 'hint', text: 'Could not read the staff list.' })) });
  render();
  return un;
}
