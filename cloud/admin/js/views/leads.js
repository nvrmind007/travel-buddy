import { h, fill, fmtDate } from '../dom.js';
import { digitsOnly } from '../util.js';

const KEY = 'xplore.leads.handled';
export function handledSet() { try { return new Set(JSON.parse(localStorage.getItem(KEY) || '[]')); } catch { return new Set(); } }
function saveHandled(s) { try { localStorage.setItem(KEY, JSON.stringify([...s])); } catch { /* storage may be blocked */ } }

export function mount(root, ctx) {
  const list = h('div');
  let showDone = false;
  root.append(h('h1', { text: 'Leads' }),
    h('p', { class: 'hint', text: 'People who asked XPLORE to plan a trip and agreed to be contacted. "Done" is remembered on this computer only.' }),
    h('label', { class: 'row' }, h('input', { type: 'checkbox', id: 'show-done', onchange: (e) => { showDone = e.target.checked; render(); } }), ' Show finished ones'), list);
  const render = () => {
    const done = handledSet();
    const rows = ctx.store.leads.filter((l) => showDone || !done.has(l.id));
    if (!rows.length) return fill(list, h('p', { class: 'hint', text: ctx.denied.has('leads') ? 'Your role cannot read leads.' : 'No leads to show.' }));
    fill(list, ...rows.map((l) => {
      const tel = digitsOnly(l.phone), wa = tel.replace(/\D/g, '');
      const isDone = done.has(l.id);
      return h('div', { class: 'card', 'data-lead': l.id },
        h('div', { class: 'row' }, h('h3', { text: l.name || '(no name)' }), isDone ? h('span', { class: 'pill ok', text: 'done' }) : h('span', { class: 'pill gold', text: 'new' }), h('small', { text: fmtDate(l.createdAt) })),
        h('p', {}, h('b', { text: 'Destination: ' }), l.destination || '-', h('br'), h('b', { text: 'Phone: ' }), l.phone || '-'),
        l.message ? h('p', { text: l.message }) : null,
        h('div', { class: 'actions' },
          tel ? h('a', { class: 'pill', href: 'tel:' + tel, text: 'Call' }) : null,
          wa ? h('a', { class: 'pill', href: 'https://wa.me/' + wa, target: '_blank', rel: 'noopener noreferrer', text: 'WhatsApp' }) : null,
          h('button', { class: 'small', text: isDone ? 'Mark as new again' : 'Mark done', onclick: () => { const s = handledSet(); if (isDone) s.delete(l.id); else s.add(l.id); saveHandled(s); render(); } })));
    }));
  };
  render();
  return ctx.subscribe(render);
}
