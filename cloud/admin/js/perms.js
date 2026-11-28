// Role permissions (contract v2). The Firestore rules are the real enforcement; this decides what the dashboard shows or enables.
export const ROLES = ['OWNER', 'ADMIN', 'STAFF'];

const MATRIX = {
  OWNER: '*',
  ADMIN: ['users.view', 'users.tier', 'users.revoke', 'trips.send', 'broadcast', 'appupdate', 'leads', 'offline.codes'],
  STAFF: ['users.view', 'trips.send', 'leads'],
};

export function can(role, action) {
  const m = MATRIX[role];
  if (!m) return false;
  return m === '*' || m.includes(action);
}

/** Navigation entries: [id, label, requiredAction]. */
export const NAV = [
  ['home', 'Home', null],
  ['users', 'Users', 'users.view'],
  ['trips', 'Send trip', 'trips.send'],
  ['broadcasts', 'Broadcasts', 'broadcast'],
  ['updates', 'App updates', 'appupdate'],
  ['leads', 'Leads', 'leads'],
  ['offline', 'Offline codes', 'offline.codes'],
  ['staff', 'Staff', 'staff'],
  ['keys', 'Key records', 'keyrecords'],
  ['audit', 'Activity log', 'audit'],
  ['settings', 'Settings', null],
  ['help', 'Help', null],
];

export const visibleNav = (role) => NAV.filter(([, , a]) => !a || can(role, a));

/** memberUntil is an epoch day; 0 means "no membership", so "never expires" is stored as this far-away day (year 2243). */
export const NEVER_DAY = 99999;

export function userMembership(u, today) {
  if (u.revoked) return 'revoked';
  if (u.tier !== 'MEMBER') return 'explorer';
  if (u.memberUntil && u.memberUntil < NEVER_DAY && today > u.memberUntil) return 'expired';
  return 'member';
}

export function promotionFields(days, today) {
  if (days === 'never') return { tier: 'MEMBER', memberUntil: NEVER_DAY, revoked: false };
  const n = Number(days);
  if (!Number.isInteger(n) || n < 1 || n > 3650) throw new Error('Validity must be 1 to 3650 days, or never.');
  return { tier: 'MEMBER', memberUntil: today + n, revoked: false };
}
