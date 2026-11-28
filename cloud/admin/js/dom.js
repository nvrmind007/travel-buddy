// Tiny DOM builder. Text always goes in as text nodes, never as HTML.
const SAFE_HREF = /^(https?:|tel:|mailto:|travelbuddy:|#|blob:|\.\.?\/|[a-z0-9_./-]+(\?|#|$))/i;

export function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k === 'text') el.textContent = v;
    else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2), v);
    else if (k === 'href' || k === 'src') { if (k === 'src' && /^data:image\/(gif|png);base64,/.test(v) || SAFE_HREF.test(v)) el.setAttribute(k, v); }
    else if (k === 'value') el.value = v;
    else if (k === 'checked') el.checked = !!v;
    else if (v === true) el.setAttribute(k, '');
    else el.setAttribute(k, String(v));
  }
  add(el, kids);
  return el;
}

function add(el, kids) {
  for (const k of kids.flat(Infinity)) {
    if (k === null || k === undefined || k === false) continue;
    el.append(k instanceof Node ? k : document.createTextNode(String(k)));
  }
}

export function clear(el) { while (el.firstChild) el.removeChild(el.firstChild); return el; }
export function fill(el, ...kids) { clear(el); add(el, kids); return el; }

export function field(label, input, hint) {
  return h('label', { class: 'field' }, h('span', { class: 'lbl', text: label }), input, hint ? h('small', { class: 'hint', text: hint }) : null);
}

export function fmtDate(ms) {
  if (!ms) return '';
  const d = new Date(ms);
  return d.toISOString().slice(0, 16).replace('T', ' ');
}
export function ago(ms) {
  if (!ms) return 'never';
  const s = Math.max(0, (Date.now() - ms) / 1000);
  if (s < 90) return 'just now';
  if (s < 5400) return Math.round(s / 60) + ' min ago';
  if (s < 129600) return Math.round(s / 3600) + ' h ago';
  return Math.round(s / 86400) + ' days ago';
}

export function download(filename, mime, text) {
  const url = URL.createObjectURL(new Blob([text], { type: mime }));
  const a = h('a', { href: url, download: filename });
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 2000);
}

export async function copyText(text) {
  try { await navigator.clipboard.writeText(text); return true; } catch {
    const t = h('textarea', { class: 'offscreen', 'aria-hidden': 'true' }); t.value = text;
    document.body.append(t); t.select();
    let ok = false; try { ok = document.execCommand('copy'); } catch { /* ignore */ }
    t.remove(); return ok;
  }
}
