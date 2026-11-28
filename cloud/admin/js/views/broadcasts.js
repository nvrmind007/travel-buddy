import { h, fill, field, fmtDate } from '../dom.js';
import { Cloud } from '../cloud.js';
import { audienceTopic, AUDIENCES, randomId } from '../util.js';

export function mount(root, ctx) {
  const title = h('input', { id: 'bc-title', maxlength: '80', placeholder: 'Short headline' });
  const body = h('textarea', { id: 'bc-body', maxlength: '500', placeholder: 'Message (keep it short and friendly)' });
  const aud = h('select', { id: 'bc-aud' }, ...AUDIENCES.map((a) => h('option', { value: a, text: { ALL: 'Everyone', MEMBERS: 'Members only', EXPLORERS: 'Explorers only' }[a] })));
  const country = h('input', { id: 'bc-country', maxlength: '2', size: '4', placeholder: 'e.g. ch', 'aria-label': 'Country code' });
  const exp = h('select', { id: 'bc-exp' }, ...[['0', 'Never'], ['1', '1 day'], ['7', '7 days'], ['30', '30 days']].map(([v, l]) => h('option', { value: v, text: l })));
  const msg = h('div');
  const list = h('div');
  const send = h('button', { class: 'primary', id: 'bc-send', text: 'Send broadcast', onclick: async () => {
    fill(msg);
    try {
      const t = title.value.trim(), b = body.value.trim();
      if (!t || !b) throw new Error('Add a headline and a message.');
      const topic = audienceTopic(aud.value, country.value);
      if (!(await ctx.confirm('Send to ' + topic + '?', '"' + t + '" will be saved and pushed to everyone subscribed to "' + topic + '".', { ok: 'Send' }))) return;
      const id = randomId(9);
      const doc = { title: t, body: b, audience: aud.value, country: country.value.trim().toLowerCase(), createdAt: Cloud.now() };
      if (exp.value !== '0') doc.expiresAt = Cloud.ts(Date.now() + Number(exp.value) * 86400000);
      await ctx.cloud.set(['broadcasts', id], doc);
      await ctx.audit('broadcast.send', id, topic + ': ' + t);
      const r = await ctx.push({ target: { topic }, title: t, body: b, data: { type: 'broadcast', id, audience: aud.value, country: doc.country } });
      fill(msg, h('div', { class: 'notice ' + (r.ok ? 'ok' : ''), text: r.ok ? 'Saved and pushed (' + (r.sent ?? '?') + ' sent, ' + (r.failed ?? 0) + ' failed).' : 'Saved, but the push did not go out: ' + r.error }));
      title.value = ''; body.value = '';
    } catch (e) { fill(msg, h('div', { class: 'notice bad', text: e.message })); }
  } });
  root.append(h('h1', { text: 'Broadcasts' }),
    h('div', { class: 'card' }, field('Headline', title), field('Message', body),
      h('div', { class: 'row' }, field('Who gets it', aud), field('Only one country (optional)', country, 'Two letters. Leave empty for everyone in the group.'), field('Disappears after', exp)),
      send, msg),
    h('h2', { text: 'Sent broadcasts' }), list);
  const render = () => {
    if (!ctx.store.broadcasts.length) return fill(list, h('p', { class: 'hint', text: 'None yet.' }));
    fill(list, ...ctx.store.broadcasts.map((b) => h('div', { class: 'card', 'data-bc': b.id },
      h('div', { class: 'row' }, h('h3', { text: b.title }), h('span', { class: 'pill', text: b.audience + (b.country ? ' / ' + b.country : '') }), h('small', { text: fmtDate(b.createdAt) + (b.expiresAt ? ', ends ' + fmtDate(b.expiresAt) : '') })),
      h('p', { text: b.body }),
      h('button', { class: 'small danger', text: 'Delete', onclick: async () => {
        if (!(await ctx.confirm('Delete this broadcast?', 'It disappears from phones that have not shown it yet. Notifications already sent cannot be taken back.', { ok: 'Delete', danger: true }))) return;
        try { await ctx.cloud.del('broadcasts', b.id); await ctx.audit('broadcast.delete', b.id, b.title); ctx.toast('Deleted.', 'ok'); } catch { ctx.toast('Could not delete.', 'bad'); }
      } }))));
  };
  render();
  return ctx.subscribe(render);
}
