// Small pure helpers: audience->topic mapping, links, WhatsApp text, QR sizing, CSV, dates.
export const AUDIENCES = ['ALL', 'MEMBERS', 'EXPLORERS'];

/** FCM topic for a broadcast. A country broadcast goes to country-<iso2> (the app also filters by `audience`). */
export function audienceTopic(audience, country = '') {
  const c = String(country || '').trim().toLowerCase();
  if (c) {
    if (!/^[a-z]{2}$/.test(c)) throw new Error('Country must be a 2-letter code like in, ch, ae.');
    return 'country-' + c;
  }
  switch (audience) {
    case 'ALL': return 'all';
    case 'MEMBERS': return 'members';
    case 'EXPLORERS': return 'explorers';
    default: throw new Error('Unknown audience');
  }
}

export const activationLink = (code) => 'travelbuddy://activate?code=' + encodeURIComponent(code);
export const tripLink = (code) => 'travelbuddy://trip?code=' + encodeURIComponent(code);

export function whatsappMessage(name, code, expDay) {
  const until = expDay ? ' It is valid until ' + dayToDate(expDay) + '.' : '';
  return 'Hello ' + name + ', welcome to Travel Buddy by XPLORE.' + until + '\n\n' +
    'On your phone, tap this link to unlock your Member access:\n' + activationLink(code) + '\n\n' +
    'If the link does not open, copy the whole code below, open the app, go to More, then Membership, paste it and tap Activate:\n' + code;
}

export function whatsappShareUrl(phone, message) {
  const d = String(phone || '').replace(/\D/g, '');
  return 'https://wa.me/' + d + '?text=' + encodeURIComponent(message);
}

/** Byte-mode QR capacity (error correction M) per version 1..40 (data bytes). */
const QR_M_BYTES = [14, 26, 42, 62, 84, 106, 122, 152, 180, 213, 251, 287, 331, 362, 412, 450, 504, 560, 624, 666, 711, 779, 857, 911, 997, 1059, 1125, 1190, 1264, 1370, 1452, 1538, 1628, 1722, 1809, 1911, 1989, 2099, 2213, 2331];
export function qrInfo(payload) {
  const n = new TextEncoder().encode(payload).length;
  const idx = QR_M_BYTES.findIndex((c) => n <= c);
  return { bytes: n, version: idx < 0 ? null : idx + 1, scannable: idx >= 0 && idx + 1 <= 20 };
}

export const todayDay = (now = Date.now()) => Math.floor(now / 86400000);
export function dayToDate(day) { return new Date(day * 86400000).toISOString().slice(0, 10); }
export function memberStatus(m, today = todayDay()) {
  if (m.revoked) return 'revoked';
  if (m.expDay && today > m.expDay) return 'expired';
  return 'active';
}

export function csvCell(v) {
  let s = v === null || v === undefined ? '' : String(v);
  if (/^[=+\-@\t\r]/.test(s)) s = "'" + s; // stop spreadsheet formula injection
  return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
}
export function membersCsv(list) {
  const head = ['id', 'name', 'tier', 'issued', 'expires', 'status', 'note'];
  const rows = list.map((m) => [m.id, m.name, m.tier, dayToDate(m.issuedDay), m.expDay ? dayToDate(m.expDay) : 'never', memberStatus(m), m.note || '']);
  return [head, ...rows].map((r) => r.map(csvCell).join(',')).join('\r\n') + '\r\n';
}

export function randomId(bytes = 8) {
  const b = globalThis.crypto.getRandomValues(new Uint8Array(bytes));
  let s = ''; for (const x of b) s += String.fromCharCode(x);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export const isHttpsUrl = (u) => { try { const x = new URL(u); return x.protocol === 'https:'; } catch { return false; } };
export const digitsOnly = (p) => String(p || '').replace(/[^\d+]/g, '');
