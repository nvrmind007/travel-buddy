// Offline codes (optional): the signed XB1 code flow for people who do not have an account yet, or as a backup.
import { h, fill, field, fmtDate, copyText } from '../dom.js';
import { Cloud } from '../cloud.js';
import { makeMemberCode } from '../sign.js';
import { activationLink, whatsappMessage, whatsappShareUrl, qrInfo, memberStatus, randomId } from '../util.js';
import { validityPicker } from './users.js';
import qrcode from '../../vendor/qrcode.js';

export function qrImage(text) {
  const info = qrInfo(text);
  if (!info.scannable) return h('p', { class: 'hint', text: 'Too long for a QR code. Use the link or the code.' });
  const q = qrcode(0, 'M'); q.addData(text); q.make();
  const cell = Math.max(2, Math.floor(480 / (q.getModuleCount() + 8)));
  return h('div', { class: 'qr' }, h('img', { src: q.createDataURL(cell, 4), alt: 'QR code to activate membership' }));
}

export function mount(root, ctx) {
  const name = h('input', { id: 'oc-name', maxlength: '80', placeholder: 'Client name' });
  const note = h('input', { id: 'oc-note', maxlength: '200', placeholder: 'Private note (optional)' });
  const picker = validityPicker();
  const result = h('div'), list = h('div');
  const q = h('input', { type: 'search', id: 'oc-search', placeholder: 'Search', oninput: () => render() });

  const showCode = (m, code) => {
    const link = activationLink(code), msg = whatsappMessage(m.name, code, m.expDay);
    const phone = h('input', { id: 'oc-phone', placeholder: 'Client phone with country code (not saved)', inputmode: 'tel' });
    const copyBtn = (label, text) => h('button', { class: 'small', text: label, onclick: async () => ctx.toast((await copyText(text)) ? 'Copied.' : 'Could not copy.', 'ok') });
    fill(result, h('div', { class: 'card', id: 'oc-result' }, h('h3', { text: 'Code for ' + m.name }),
      h('p', { class: 'hint', text: 'This is the only time the code is shown. Send it now. To make another, use Renew.' }),
      h('textarea', { id: 'oc-code', readonly: true, value: code }), h('p', { class: 'mono', id: 'oc-link', text: link }),
      h('div', { class: 'row' }, copyBtn('Copy code', code), copyBtn('Copy link', link), h('button', { class: 'small primary', id: 'oc-wa', text: 'Copy WhatsApp message', onclick: async () => ctx.toast((await copyText(msg)) ? 'WhatsApp message copied.' : 'Could not copy.', 'ok') })),
      h('div', { class: 'row' }, phone, h('button', { class: 'small', text: 'Open WhatsApp', onclick: () => { const u = whatsappShareUrl(phone.value, msg); window.open(u, '_blank', 'noopener,noreferrer'); } })),
      h('p', { class: 'hint', text: 'Some chat apps do not make travelbuddy:// links tappable, so the message also includes the code.' }),
      qrImage(link)));
  };

  const issue = async (existing) => {
    const days = existing ? existing.days : picker.value();
    const nm = existing ? existing.name : name.value.trim();
    if (!nm) throw new Error('Add the client name.');
    const priv = ctx.keys.use();
    const today = ctx.today();
    const n = days === 'never' ? 0 : Number(days);
    if (days !== 'never' && (!Number.isInteger(n) || n < 1 || n > 3650)) throw new Error('Validity must be 1 to 3650 days, or no end date.');
    const id = existing ? existing.id : randomId(8);
    const exp = days === 'never' ? 0 : today + n;
    const code = await makeMemberCode(priv, { id, name: nm, exp, iss: today });
    const base = { name: nm, tier: 'MEMBER', issuedDay: today, expDay: exp, revoked: false };
    if (existing) await ctx.cloud.set(['members', id], base, true);
    else await ctx.cloud.set(['members', id], { ...base, note: note.value.trim(), createdAt: Cloud.now() });
    if (existing && existing.wasRevoked) { try { await ctx.cloud.del('revocations', id); } catch { /* rules may forbid; reported below */ ctx.toast('Restored, but the old revocation entry could not be removed.', 'bad'); } }
    await ctx.audit(existing ? 'offline.renew' : 'offline.issue', id, nm + ' until ' + (exp ? exp : 'no end date'));
    showCode({ ...base, id }, code);
  };

  root.append(h('h1', { text: 'Offline codes' }),
    h('p', { class: 'hint', text: 'Optional. Normal clients sign up in the app and you set them to Member on the Users page. An offline code is a signed text a client can paste in the app without an account.' }),
    h('div', { class: 'card' }, h('h2', { text: 'Add a client code' }), h('div', { class: 'row' }, field('Name', name), field('Note', note)), picker,
      h('button', { class: 'primary', id: 'oc-create', text: 'Create signed code', onclick: async () => {
        fill(result);
        try { await issue(null); name.value = ''; note.value = ''; } catch (e) { fill(result, h('div', { class: 'notice bad', text: e.message })); }
      } }),
      ctx.keys.loaded ? null : h('p', { class: 'hint', text: 'Load your signing key first (top right).' })),
    result, h('div', { class: 'row' }, h('h2', { text: 'Codes issued' }), q), list);

  const render = () => {
    const s = q.value.trim().toLowerCase(), today = ctx.today();
    const rows = ctx.store.members.filter((m) => !s || (m.name || '').toLowerCase().includes(s)).sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
    if (!rows.length) return fill(list, h('p', { class: 'hint', text: 'No offline codes yet.' }));
    fill(list, h('div', { class: 'tablewrap' }, h('table', { id: 'oc-table' }, h('thead', {}, h('tr', {}, ...['Name', 'Status', 'Expires', 'Created', 'Actions'].map((x) => h('th', { text: x })))),
      h('tbody', {}, ...rows.map((m) => {
        const st = memberStatus(m, today);
        return h('tr', { 'data-id': m.id }, h('td', {}, h('b', { text: m.name }), m.note ? h('div', { class: 'hint', text: m.note }) : null),
          h('td', {}, h('span', { class: 'pill ' + { active: 'ok', expired: 'warn', revoked: 'bad' }[st], text: st })), h('td', { text: m.expDay ? new Date(m.expDay * 86400000).toISOString().slice(0, 10) : 'never' }), h('td', { text: fmtDate(m.createdAt) }),
          h('td', {}, h('div', { class: 'actions' },
            h('button', { class: 'small', 'data-act': 'renew', text: 'Renew', onclick: async () => {
              const p = validityPicker();
              if (!(await ctx.confirm('Renew ' + m.name, 'A new code is made for the same client. ' + (m.revoked ? 'This also removes the revoked mark.' : ''), { ok: 'Renew', extra: p }))) return;
              try { await issue({ id: m.id, name: m.name, days: p.value(), wasRevoked: m.revoked }); } catch (e) { fill(result, h('div', { class: 'notice bad', text: e.message })); }
            } }),
            m.revoked ? null : h('button', { class: 'small danger', 'data-act': 'revoke', text: 'Revoke', onclick: async () => {
              const reason = h('input', { id: 'rv-reason', placeholder: 'Reason (optional)', maxlength: '120' });
              if (!(await ctx.confirm('Revoke ' + m.name, 'Phones that check will treat this code as cancelled.', { ok: 'Revoke', danger: true, extra: h('div', {}, reason) }))) return;
              try {
                const b = ctx.cloud.batch();
                b.set(ctx.cloud.ref('revocations', m.id), { revokedAt: Cloud.now(), reason: reason.value.trim() });
                b.set(ctx.cloud.ref('members', m.id), { revoked: true }, { merge: true });
                await b.commit(); await ctx.audit('offline.revoke', m.id, m.name); ctx.toast('Revoked.', 'ok');
              } catch { ctx.toast('Could not revoke.', 'bad'); }
            } }),
            h('button', { class: 'small danger', 'data-act': 'delete', text: 'Delete', onclick: async () => {
              if (!(await ctx.confirm('Delete ' + m.name, 'The record is removed from this list. A revocation entry, if any, is kept so a revoked code stays cancelled. An unrevoked code keeps working until it expires.', { ok: 'Delete', danger: true }))) return;
              try { await ctx.cloud.del('members', m.id); await ctx.audit('offline.delete', m.id, m.name); ctx.toast('Deleted.', 'ok'); } catch { ctx.toast('Could not delete.', 'bad'); }
            } }))));
      })))));
  };
  render();
  return ctx.subscribe(render);
}
