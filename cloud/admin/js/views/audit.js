import { h, fill, fmtDate } from '../dom.js';

export function mount(root, ctx) {
  const q = h('input', { id: 'audit-search', type: 'search', placeholder: 'Filter by person or action', oninput: () => render() });
  const list = h('div');
  let rows = [];
  root.append(h('h1', { text: 'Activity log' }), h('p', { class: 'hint', text: 'Owner only. One line for every action staff take (latest 300). It never contains trip details.' }), q, list);
  const render = () => {
    const s = q.value.trim().toLowerCase();
    const r = rows.filter((x) => !s || (x.actorEmail || '').toLowerCase().includes(s) || (x.action || '').toLowerCase().includes(s) || (x.target || '').toLowerCase().includes(s));
    if (!r.length) return fill(list, h('p', { class: 'hint', text: 'Nothing to show.' }));
    fill(list, h('div', { class: 'tablewrap' }, h('table', { id: 'audit-table' }, h('thead', {}, h('tr', {}, ...['When', 'Who', 'Action', 'About', 'Detail'].map((x) => h('th', { text: x })))),
      h('tbody', {}, ...r.map((x) => h('tr', {}, h('td', { text: fmtDate(x.at) }), h('td', { class: 'mono', text: x.actorEmail || '' }), h('td', {}, h('span', { class: 'pill', text: x.action })), h('td', { class: 'mono', text: x.target || '' }), h('td', { text: x.detail || '' })))))));
  };
  const un = ctx.cloud.watch(['audit'], (r) => { rows = r; render(); }, { order: 'at', n: 300, onError: () => fill(list, h('p', { class: 'hint', text: 'Your role cannot read the log.' })) });
  render();
  return un;
}
