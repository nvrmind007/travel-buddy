import { h } from '../dom.js';

const TOPICS = [
  ['Signing in', 'Press "Sign in with Google" with the Google account the owner added for you. If you see "You are not an admin", ask the owner to add that email under Staff.'],
  ['Roles', 'Owner can do everything. Admin handles users, trips, broadcasts, app updates, leads and offline codes. Staff can look at users, send a trip or message to one client, and handle leads. Pages your role cannot use are hidden.'],
  ['Home', 'A quick count of users, members, expired and revoked accounts, registered phones and new leads, plus the latest app version and broadcasts.'],
  ['Users', 'Everyone who signed up in the app. Search by name or email. To give a client Member features press "Make Member" and choose how long. "Downgrade" returns them to Explorer. "Revoke" blocks the account. Every change is written to the Activity log.'],
  ['Send trip', 'Choose a client who has opened the app (their phone is "registered"). Paste or upload the trip file, or fill in the simple form. The page checks it the same way the app does, signs it with the XPLORE key, scrambles it so only that phone can read it, and puts it in their inbox. Press "Send push now" to nudge their phone. You need to load the signing key first.'],
  ['Broadcasts', 'A short message to a group: everyone, members or explorers, optionally one country. It is saved and a push is sent. Deleting removes it from the list; notifications already delivered stay on phones.'],
  ['App updates', 'Tell phones the newest version and the lowest allowed version. The download link should be a GitHub Releases link. "Notify users" sends an "Update available" push to everyone. A red warning appears if the minimum is higher than the latest.'],
  ['Leads', 'People who asked XPLORE to plan a trip. Call or WhatsApp them, then mark done. Done marks are kept on this computer only.'],
  ['Offline codes', 'Optional. Makes a signed code for a client who has no account: show it, send the link or the WhatsApp text, or let them scan the QR. The code is shown once. Renew makes a new one; Revoke cancels it.'],
  ['Staff (owner)', 'Add people by their Google email and pick a role. Deactivate someone to lock them out. You cannot switch yourself or the last owner off.'],
  ['Key records (owner)', 'A written record of the signing key: fingerprint, who holds it and where the backup is. The private key is never stored in the cloud. You can make an encrypted backup file with a passphrase; it is saved on this computer only.'],
  ['Activity log (owner)', 'Who did what and when: tier changes, trips sent, broadcasts, app updates, staff and key changes. It never holds trip details.'],
  ['Signing key', 'Load private.pk8 with "Load key..." (top right). It stays in this tab only, is forgotten after 30 minutes without use, and you can press "Forget key" any time. Never email or upload it.'],
];

export function mount(root) {
  root.append(h('h1', { text: 'Help' }), ...TOPICS.map(([t, x]) => h('div', { class: 'card' }, h('h3', { text: t }), h('p', { text: x }))),
    h('p', {}, 'More: ', h('a', { href: '../HANDOVER.md', target: '_blank', rel: 'noopener', text: 'cloud/HANDOVER.md' }), ' and ', h('a', { href: 'selftest.html', text: 'the signing self test' }), '.'));
}
