import { h, fill, field, fmtDate } from '../dom.js';
import { Cloud } from '../cloud.js';
import { makeTripPackage } from '../sign.js';
import { eciesEncrypt } from '../ecies.js';
import { validateTrip, tripFromForm, inboxTitle, KINDS } from '../trip.js';
import { randomId, dayToDate } from '../util.js';

function sampleTrip(today) {
  return JSON.stringify({ v: 1, id: 'XP-' + dayToDate(today + 20).replace(/-/g, '') + '-SAMPLE', title: 'Sample weekend in Goa', client: 'Sample Client',
    startDay: dayToDate(today + 20), endDay: dayToDate(today + 22), tz: 'Asia/Kolkata', travellers: ['Sample Client'],
    hotel: { name: 'Sample Beach Resort', address: 'Candolim, Goa', phone: '+91 832 555 0100' },
    days: [{ date: dayToDate(today + 20), title: 'Arrival', items: [{ time: '12:00', kind: 'STAY', title: 'Check in', place: 'Sample Beach Resort' }, { time: '19:30', kind: 'DINING', title: 'Welcome dinner', notes: 'Table for two' }] }] }, null, 2);
}

export function mount(root, ctx) {
  const params = new URLSearchParams((location.hash.split('?')[1]) || '');
  const userSel = h('select', { id: 'trip-user' });
  const kind = h('select', { id: 'item-kind' }, h('option', { value: 'TRIP', text: 'A trip (signed by XPLORE)' }), h('option', { value: 'MESSAGE', text: 'A short private message' }));
  const json = h('textarea', { id: 'trip-json', placeholder: 'Paste the trip JSON here, upload a file, or use the form below.', spellcheck: 'false' });
  const msgTitle = h('input', { id: 'msg-title', maxlength: '80', placeholder: 'Short title (shown to the client in plain text)' });
  const msgBody = h('textarea', { id: 'msg-body', placeholder: 'Private message. It is encrypted so only the client phone can read it.' });
  const report = h('div'), preview = h('div'), result = h('div'), hist = h('div');
  const tripBox = h('div'), msgBox = h('div', { class: 'hide' });
  let lastUid = '';

  const devUsers = () => ctx.store.users.filter((u) => ctx.store.devices.has(u.id)).sort((a, b) => (a.name || '').localeCompare(b.name || ''));
  const fillUsers = () => {
    const keep = userSel.value || params.get('uid') || '';
    const list = devUsers();
    fill(userSel, h('option', { value: '', text: list.length ? 'Choose a client...' : 'No users with a registered device yet' }),
      ...list.map((u) => h('option', { value: u.id, text: (u.name || u.email || u.id) + (u.email ? ' (' + u.email + ')' : ''), selected: u.id === keep })));
    if (userSel.value !== lastUid) { lastUid = userSel.value; loadHistory(); }
  };

  const showCheck = () => {
    if (!json.value.trim()) { fill(report); fill(preview); return null; }
    const r = validateTrip(json.value, ctx.today());
    fill(report,
      r.ok ? h('div', { class: 'notice ok', text: 'The app will accept this trip.' }) : h('div', { class: 'notice bad', id: 'trip-errors' }, h('b', { text: 'The app would refuse this trip:' }), h('ul', {}, ...r.errors.map((e) => h('li', { text: e })))),
      r.warnings.length ? h('div', { class: 'notice', id: 'trip-warnings' }, h('b', { text: 'Worth a look:' }), h('ul', {}, ...r.warnings.map((e) => h('li', { text: e })))) : null);
    fill(preview, r.ok ? previewCard(r.trip) : null);
    return r;
  };
  json.addEventListener('input', showCheck);

  const sendBtn = h('button', { class: 'primary', id: 'trip-send', text: 'Sign, encrypt and send', onclick: async () => {
    fill(result);
    try {
      const uid = userSel.value; if (!uid) throw new Error('Choose a client first.');
      const dev = ctx.store.devices.get(uid); if (!dev || !dev.publicKey) throw new Error('This client has no registered device.');
      const itemId = randomId(9);
      let title, plain, k = kind.value, expiresAt = null;
      if (k === 'TRIP') {
        const r = showCheck(); if (!r || !r.ok) throw new Error('Fix the problems shown first.');
        const priv = ctx.keys.use();
        plain = await makeTripPackage(priv, r.text);
        title = inboxTitle(r.trip);
        expiresAt = Date.parse(r.trip.endDay + 'T00:00:00Z') + 60 * 86400000;
      } else {
        title = msgTitle.value.trim().slice(0, 80); plain = msgBody.value.trim();
        if (!title || !plain) throw new Error('Add a title and a message.');
      }
      if (!(await ctx.confirm('Send to ' + ctx.userName(uid) + '?', '"' + title + '" is encrypted for this one phone and put in their inbox.', { ok: 'Send' }))) return;
      let cipher;
      try { cipher = await eciesEncrypt(dev.publicKey, plain); } catch { throw new Error('This device key is not a valid P-256 key, so nothing was sent.'); }
      const doc = { kind: k, title, cipher, createdAt: Cloud.now(), status: 'new' };
      if (expiresAt) doc.expiresAt = Cloud.ts(expiresAt);
      await ctx.cloud.set(['inbox', uid, 'items', itemId], doc);
      await ctx.audit('inbox.send', uid, k + ': ' + title);
      fill(result, h('div', { class: 'notice ok', id: 'trip-sent' }, 'Sent. ', h('button', { class: 'small', id: 'trip-push', text: 'Send push now', onclick: (e) => pushItem(uid, { id: itemId, kind: k, title }, e.target) })));
      loadHistory();
    } catch (e) { fill(result, h('div', { class: 'notice bad', text: e.message })); }
  } });

  async function pushItem(uid, it, btn) {
    const dev = ctx.store.devices.get(uid);
    if (!dev || !dev.fcmToken) return ctx.toast('This phone has no push token yet.', 'bad');
    btn.disabled = true;
    const r = await ctx.push({ target: { token: dev.fcmToken }, title: it.kind === 'TRIP' ? 'New trip from XPLORE' : 'New message from XPLORE', body: it.title, data: { type: 'inbox', kind: it.kind, itemId: it.id } });
    btn.disabled = false;
    ctx.toast(r.ok ? 'Push sent.' : 'Push failed: ' + r.error, r.ok ? 'ok' : 'bad');
  }

  async function loadHistory() {
    const uid = userSel.value;
    if (!uid) return fill(hist, h('p', { class: 'hint', text: 'Choose a client to see what was sent.' }));
    try {
      const items = await ctx.cloud.list(['inbox', uid, 'items'], 'createdAt', 50);
      if (userSel.value !== uid) return;
      fill(hist, items.length ? h('table', { id: 'hist-table' }, h('thead', {}, h('tr', {}, ...['Sent', 'Kind', 'Title', 'Status', ''].map((x) => h('th', { text: x })))),
        h('tbody', {}, ...items.map((it) => h('tr', { 'data-item': it.id }, h('td', { text: fmtDate(it.createdAt) }), h('td', { text: it.kind }), h('td', { text: it.title }),
          h('td', {}, h('span', { class: 'pill ' + (it.status === 'accepted' ? 'ok' : it.status === 'dismissed' ? 'warn' : 'gold'), text: it.status })),
          h('td', {}, h('button', { class: 'small', text: 'Resend', onclick: async (e) => {
            try { await ctx.cloud.set(['inbox', uid, 'items', it.id], { status: 'new' }, true); } catch { /* status may be app-only */ }
            await ctx.audit('inbox.resend', uid, it.kind + ': ' + it.title);
            pushItem(uid, it, e.target); loadHistory();
          } })))))) : h('p', { class: 'hint', text: 'Nothing sent to this client yet.' }));
    } catch { fill(hist, h('p', { class: 'hint', text: 'Could not read the history for this client.' })); }
  }

  // ---- simple form ----
  const ff = { title: h('input', { id: 'f-title' }), client: h('input', { id: 'f-client' }), start: h('input', { id: 'f-start', type: 'date' }), end: h('input', { id: 'f-end', type: 'date' }),
    tz: h('input', { id: 'f-tz', value: 'Asia/Kolkata' }), trav: h('input', { id: 'f-trav', placeholder: 'Names, separated by commas' }), hotel: h('input', { id: 'f-hotel' }), addr: h('input', { id: 'f-addr' }) };
  const days = [];
  const daysBox = h('div');
  const addDay = () => {
    const d = { date: h('input', { type: 'date', class: 'f-day-date' }), title: h('input', { placeholder: 'Day title', class: 'f-day-title' }), items: [], box: h('div') };
    const addItem = () => {
      const it = { time: h('input', { type: 'time', class: 'f-it-time' }), kind: h('select', { class: 'f-it-kind' }, ...KINDS.map((k) => h('option', { value: k, text: k }))), title: h('input', { placeholder: 'What', class: 'f-it-title' }), place: h('input', { placeholder: 'Where (optional)', class: 'f-it-place' }) };
      d.items.push(it);
      d.box.append(h('div', { class: 'row' }, it.time, it.kind, it.title, it.place));
    };
    d.addItem = addItem; days.push(d); addItem();
    daysBox.append(h('div', { class: 'card' }, h('div', { class: 'row' }, d.date, d.title), d.box, h('button', { class: 'small', text: 'Add item', onclick: addItem })));
  };
  addDay();
  const val = (e) => e.value;
  const buildBtn = h('button', { id: 'f-build', text: 'Build trip JSON from this form', onclick: () => {
    json.value = tripFromForm({ id: 'XP-' + (ff.start.value || '').replace(/-/g, '') + '-' + randomId(3).toUpperCase(), title: val(ff.title), client: val(ff.client), startDay: val(ff.start), endDay: val(ff.end), tz: val(ff.tz), travellers: val(ff.trav), hotelName: val(ff.hotel), hotelAddress: val(ff.addr),
      days: days.map((d) => ({ date: val(d.date), title: val(d.title), items: d.items.map((i) => ({ time: val(i.time), kind: val(i.kind), title: val(i.title), place: val(i.place) })) })) });
    showCheck();
  } });
  const fileIn = h('input', { type: 'file', id: 'trip-file', accept: '.json,application/json', onchange: async () => { const f = fileIn.files[0]; fileIn.value = ''; if (f) { json.value = await f.text(); showCheck(); } } });

  const kindChange = () => { tripBox.classList.toggle('hide', kind.value !== 'TRIP'); msgBox.classList.toggle('hide', kind.value === 'TRIP'); };
  kind.addEventListener('change', kindChange);
  userSel.addEventListener('change', () => { lastUid = userSel.value; loadHistory(); });

  fill(tripBox, field('Trip JSON', json), h('div', { class: 'row' }, h('label', { class: 'field' }, h('span', { class: 'lbl', text: 'Upload a .json file' }), fileIn), h('button', { id: 'trip-sample', text: 'Load a sample', onclick: () => { json.value = sampleTrip(ctx.today()); showCheck(); } })),
    report, preview,
    h('details', {}, h('summary', { text: 'Or fill in a simple form' }),
      h('div', { class: 'row' }, field('Trip title', ff.title), field('Client name', ff.client)), h('div', { class: 'row' }, field('Starts', ff.start), field('Ends', ff.end), field('Time zone', ff.tz)),
      field('Travellers', ff.trav), h('div', { class: 'row' }, field('Hotel', ff.hotel), field('Hotel address', ff.addr)),
      daysBox, h('div', { class: 'row' }, h('button', { class: 'small', text: 'Add day', onclick: addDay }), buildBtn)));
  fill(msgBox, field('Title', msgTitle), field('Message', msgBody));
  root.append(h('h1', { text: 'Send trip' }),
    h('p', { class: 'hint', text: 'Only clients with a registered phone appear. Trips are signed by XPLORE, then encrypted so only that phone can read them. The cloud stores only the scrambled text and a short title.' }),
    h('div', { class: 'card' }, h('div', { class: 'row' }, field('Client', userSel), field('What to send', kind)), tripBox, msgBox,
      ctx.keys.loaded || kind.value !== 'TRIP' ? null : null, h('div', { class: 'row' }, sendBtn, h('small', { class: 'hint', text: 'Needs the signing key for trips (top right).' })), result),
    h('h2', { text: 'History' }), h('div', { class: 'row' }, h('button', { class: 'small', text: 'Refresh', onclick: loadHistory })), hist);
  fillUsers();
  return ctx.subscribe(fillUsers);
}

function previewCard(t) {
  return h('div', { class: 'phone', id: 'trip-preview' }, h('small', { text: 'What the client sees' }), h('h3', { text: t.title }),
    h('div', { text: t.startDay + ' to ' + t.endDay + (t.client ? ', ' + t.client : '') }), t.hotel ? h('div', { class: 'hint', text: 'Stay: ' + t.hotel.name }) : null,
    ...t.days.map((d) => h('div', { class: 'day' }, h('b', { text: d.date + (d.title ? ' - ' + d.title : '') }),
      ...d.items.map((i) => h('div', { class: 'it' }, h('b', { text: i.time || 'any time' }), ' ' + i.title + (i.place ? ' (' + i.place + ')' : ''))))),
    t.contacts.length ? h('div', { class: 'hint', text: t.contacts.length + ' contact(s)' }) : null);
}
