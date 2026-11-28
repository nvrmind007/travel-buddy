// Trip JSON validation, mirroring app/.../logic/Itinerary.kt (parse) and docs/ITINERARY.md.
export const LIMITS = { MAX_DAYS: 60, MAX_ITEMS_PER_DAY: 60, MAX_CONTACTS: 20, MAX_TEXT: 4000, MAX_PAYLOAD_BYTES: 200 * 1024, OLD_AFTER_DAYS: 30 };
export const KINDS = ['FLIGHT', 'STAY', 'TRANSFER', 'DINING', 'ACTIVITY', 'NOTE'];

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const TIME_RE = /^([01]\d|2[0-3]):[0-5]\d(:[0-5]\d)?$/;

export function isIsoDate(s) {
  if (typeof s !== 'string' || !DATE_RE.test(s.trim())) return false;
  const [y, m, d] = s.trim().split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}
export const dayNumber = (iso) => { const [y, m, d] = iso.trim().split('-').map(Number); return Math.floor(Date.UTC(y, m - 1, d) / 86400000); };

export function isTimeZone(tz) {
  try { new Intl.DateTimeFormat('en', { timeZone: tz }); return true; } catch { return false; }
}

const text = (v) => (typeof v === 'string' ? v.trim() : typeof v === 'number' || typeof v === 'boolean' ? String(v) : '');

function coord(v, lo, hi) {
  const n = typeof v === 'number' ? v : typeof v === 'string' ? Number(v.trim()) : NaN;
  return Number.isFinite(n) && n >= lo && n <= hi ? n : null;
}

/**
 * Validate trip JSON (string or object). Returns {ok, errors[], warnings[], trip|null, text|null}.
 * Errors are things the app would refuse; warnings are things it would silently drop or that look wrong.
 * `todayDay` (epoch day) is injectable for tests.
 */
export function validateTrip(input, todayDay = Math.floor(Date.now() / 86400000)) {
  const errors = [], warnings = [];
  let o = input, jsonText = null;
  if (typeof input === 'string') {
    jsonText = input.replace(/^﻿/, '');
    if (new TextEncoder().encode(jsonText).length > LIMITS.MAX_PAYLOAD_BYTES) return fail('Trip is bigger than 200 KB.');
    try { o = JSON.parse(jsonText); } catch { return fail('This is not readable JSON.'); }
  } else jsonText = JSON.stringify(input, null, 2);
  if (!o || typeof o !== 'object' || Array.isArray(o)) return fail('The trip must be a JSON object.');
  if (o.v !== 1) return fail('Needs "v": 1.');
  const id = text(o.id).slice(0, 64);
  if (!id) errors.push('Needs a trip "id".');
  if (text(o.id).length > 64) warnings.push('Trip id is longer than 64 characters and will be cut.');
  const title = text(o.title);
  if (!title) errors.push('Needs a "title".');
  const start = text(o.startDay), end = text(o.endDay);
  if (!isIsoDate(start)) errors.push('"startDay" must be a real date like 2027-02-12.');
  if (!isIsoDate(end)) errors.push('"endDay" must be a real date like 2027-02-14.');
  if (isIsoDate(start) && isIsoDate(end)) {
    if (dayNumber(end) < dayNumber(start)) errors.push('"endDay" is before "startDay".');
    if (todayDay - dayNumber(end) > LIMITS.OLD_AFTER_DAYS) errors.push('This trip ended more than 30 days ago; the app will refuse it.');
  }
  const tz = text(o.tz) || 'Asia/Kolkata';
  if (!isTimeZone(tz)) errors.push('Unknown time zone "' + tz + '". Use names like Europe/Zurich.');
  if (o.travellers !== undefined && !Array.isArray(o.travellers)) warnings.push('"travellers" should be a list of names.');
  const travellers = (Array.isArray(o.travellers) ? o.travellers : []).filter((t) => typeof t === 'string' && t.trim()).map((t) => t.trim().slice(0, 120));

  let hotel = null;
  if (o.hotel && typeof o.hotel === 'object') {
    const name = text(o.hotel.name);
    if (!name) warnings.push('Hotel has no name, so the app will ignore it.');
    else hotel = { name, address: text(o.hotel.address), phone: text(o.hotel.phone), lat: coord(o.hotel.lat, -90, 90), lon: coord(o.hotel.lon, -180, 180), notes: text(o.hotel.notes) };
  }
  const rawContacts = Array.isArray(o.contacts) ? o.contacts : [];
  if (rawContacts.length > LIMITS.MAX_CONTACTS) errors.push('More than ' + LIMITS.MAX_CONTACTS + ' contacts.');
  const contacts = rawContacts.map((c) => (c && typeof c === 'object' ? { role: text(c.role), name: text(c.name), phone: text(c.phone) } : { role: '', name: '', phone: '' }));

  const days = [];
  if (!Array.isArray(o.days)) errors.push('Needs a "days" list.');
  else {
    if (o.days.length > LIMITS.MAX_DAYS) errors.push('More than ' + LIMITS.MAX_DAYS + ' days.');
    o.days.forEach((d, i) => {
      if (!d || typeof d !== 'object') { errors.push('Day ' + (i + 1) + ' is damaged.'); return; }
      const date = text(d.date);
      if (!isIsoDate(date)) { errors.push('Day ' + (i + 1) + ' has a bad date.'); return; }
      if (isIsoDate(start) && isIsoDate(end) && (dayNumber(date) < dayNumber(start) || dayNumber(date) > dayNumber(end))) warnings.push('Day ' + date + ' is outside the trip dates.');
      const rawItems = Array.isArray(d.items) ? d.items : [];
      if (rawItems.length > LIMITS.MAX_ITEMS_PER_DAY) errors.push('Too many items on day ' + (i + 1) + '.');
      const items = [];
      rawItems.forEach((it, j) => {
        if (!it || typeof it !== 'object') { warnings.push('Day ' + (i + 1) + ' item ' + (j + 1) + ' is skipped (not an object).'); return; }
        const t = text(it.title);
        if (!t) { warnings.push('Day ' + (i + 1) + ' item ' + (j + 1) + ' has no title and will be skipped.'); return; }
        const time = text(it.time);
        if (time && !TIME_RE.test(time)) warnings.push('Day ' + (i + 1) + ' item "' + t + '" has an unreadable time and will show with no set time.');
        const kind = KINDS.includes(text(it.kind).toUpperCase()) ? text(it.kind).toUpperCase() : 'NOTE';
        if (text(it.kind) && kind === 'NOTE' && text(it.kind).toUpperCase() !== 'NOTE') warnings.push('Item "' + t + '" has unknown kind "' + text(it.kind) + '" and becomes a Note.');
        const ci = Number.isInteger(it.contactIndex) && it.contactIndex >= 0 && it.contactIndex < contacts.length ? it.contactIndex : null;
        if (it.contactIndex !== undefined && ci === null) warnings.push('Item "' + t + '" points to a contact that does not exist.');
        items.push({ time: TIME_RE.test(time) ? time.slice(0, 5) : '', kind, title: t, place: text(it.place), notes: text(it.notes), confirmation: text(it.confirmation), contactIndex: ci });
      });
      items.sort((a, b) => a.time.localeCompare(b.time));
      days.push({ date, title: text(d.title), items });
    });
    days.sort((a, b) => a.date.localeCompare(b.date));
  }
  if (errors.length) return { ok: false, errors, warnings, trip: null, text: null };
  const trip = { id, title, client: text(o.client), startDay: start, endDay: end, tz, travellers, hotel, contacts, days, notes: text(o.notes) };
  return { ok: true, errors, warnings, trip, text: jsonText };

  function fail(msg) { return { ok: false, errors: [msg], warnings: [], trip: null, text: null }; }
}

/** Short plain title for the inbox item: never more than 80 chars and no line breaks. */
export function inboxTitle(trip) { return ('Trip: ' + trip.title).replace(/\s+/g, ' ').slice(0, 80); }

/** Builds trip JSON from the simple form model. */
export function tripFromForm(f) {
  const o = { v: 1, id: String(f.id || '').trim(), title: String(f.title || '').trim() };
  if (f.client) o.client = f.client.trim();
  o.startDay = f.startDay; o.endDay = f.endDay;
  if (f.tz) o.tz = f.tz.trim();
  const tr = String(f.travellers || '').split(/[,\n]/).map((s) => s.trim()).filter(Boolean);
  if (tr.length) o.travellers = tr;
  if (f.hotelName && f.hotelName.trim()) o.hotel = { name: f.hotelName.trim(), address: (f.hotelAddress || '').trim(), phone: (f.hotelPhone || '').trim() };
  o.days = (f.days || []).map((d) => ({
    date: d.date, title: (d.title || '').trim(),
    items: (d.items || []).filter((it) => (it.title || '').trim()).map((it) => {
      const x = {}; if (it.time) x.time = it.time; x.kind = it.kind || 'NOTE'; x.title = it.title.trim();
      if (it.place && it.place.trim()) x.place = it.place.trim();
      if (it.notes && it.notes.trim()) x.notes = it.notes.trim();
      return x;
    }),
  }));
  return JSON.stringify(o, null, 2);
}
