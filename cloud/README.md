# XPLORE Cloud (backend, push Worker, hand-over kit)

Free admin and sync system for "Travel Buddy by XPLORE". Zero cost by design: Firebase Spark plan (Auth, Firestore, Hosting, FCM) plus one free Cloudflare Worker. No Cloud Functions, no Cloud Storage, no credit card.

## Architecture

```
 Phone app (Android)                       Admin dashboard (static site)
  | Firebase Auth: email+password / Google   | Firebase Auth (staff accounts)
  | Firestore: users, devices, inbox, leads  | Firestore: everything, by role
  | FCM: receives push                       | calls the Worker for push
  v                                          v
 +----------------- Firebase (Spark, free) ----------------+        +---------------------+
 | Auth | Firestore (rules = access control) | Hosting     |        | Cloudflare Worker   |
 +----------------------------------------------------------+       | POST /push, /health |
                                                                    | verifies ID token + |
 Worker -> verifies Firebase ID token (Google public keys)          | role (ADMIN_ROLES)  |
        -> sends FCM HTTP v1 with the service account (secret) ---->| -> FCM -> phones    |
                                                                    +---------------------+
 Trips and messages: dashboard encrypts to the phone's public key (ECIES) -> Firestore inbox (ciphertext)
 -> phone decrypts with a key that never leaves the phone.
```

## Folders

| Path | What |
|---|---|
| `firebase/` | `firebase.json`, `firestore.rules`, `firestore.indexes.json`, `.firebaserc` (demo id), `test/rules.test.mjs` |
| `worker/` | Cloudflare Worker (`src/`), unit tests (`test/`), local end-to-end check (`scripts/e2e-local.mjs`), `wrangler.toml` |
| `admin/` | the dashboard site (built by another work package; hosted from here) |
| `scripts/` | `setup-local.ps1`, `deploy.ps1`, `seed-admin.ps1`, `seed.mjs` |
| `config.example.json` | the ONE place for project ids, URLs and public keys |
| `HANDOVER.md` | step-by-step guide for the company owner |

## Data model (contract v2)

- `users/{uid}`: name, email, phone?, country?, tier (`EXPLORER`|`MEMBER`), memberUntil (epoch day, 0 = no expiry), revoked, createdAt, lastSeenAt, termsAcceptedAt, privacyAcceptedAt. The user creates and edits only their own doc and can NEVER set or change tier, memberUntil or revoked (create must be EXPLORER / 0 / false). ADMIN and OWNER change those; every staff role can read.
- `devices/{uid}`: publicKey (ECDH P-256, X.509 base64), fcmToken, platform, appVersion, updatedAt, optional XB1 `code`. Only that user writes or reads; staff read.
- `inbox/{uid}/items/{itemId}`: kind (`TRIP`|`MESSAGE`|`DOC`), title, cipher, createdAt, expiresAt?, status. Read by that user and staff; created by any staff role; the user may change only `status` (`new`|`accepted`|`dismissed`).
- `admins/{email}`: role (`OWNER`|`ADMIN`|`STAFF`), name, active, createdAt, createdBy. Only OWNER writes. The first OWNER is seeded by the script, never by a client.
- `members/{memberId}`, `revocations/{memberId}`: the offline-code (XB1) path. ADMIN/OWNER write; revocations are public read (ids only).
- `broadcasts/{id}`, `appconfig/current`: public read; ADMIN/OWNER write.
- `leads/{id}`: created by a signed-in, non-anonymous user with `consent == true`; staff read and mark handled (`status`, `handledBy`, `handledAt` only).
- `keyrecords/{id}`: OWNER only. A register of signing keys (label, SHA-256 fingerprint, algo, status, holder, note, backupHint). Rules reject any field not in that list and any text that looks like private key material, so a private key cannot be stored by mistake.
- `audit/{id}`: append-only log (actorEmail must equal the signer's own email). Nobody can edit or delete. OWNER reads.

### Roles

| | STAFF | ADMIN | OWNER |
|---|---|---|---|
| Read users, devices, inbox, members, leads | yes | yes | yes |
| Create inbox items (trips, messages) | yes | yes | yes |
| Handle leads (status only) | yes | yes | yes |
| Change tier / memberUntil / revoked | no | yes | yes |
| Broadcasts, appconfig, revocations, members | no | yes | yes |
| Push to a single user | yes | yes | yes |
| Push to topics / many users | no | yes | yes |
| Manage staff (admins), keyrecords, read audit | no | no | yes |

Roles are enforced in two places that must agree: Firestore rules read `admins/{email}`; the Worker reads the secret `ADMIN_ROLES`. When the OWNER adds, changes or removes staff, update both (the dashboard shows the new JSON to paste; see HANDOVER.md).

### Anonymous accounts

Anonymous Firebase users are refused everywhere except for public reads (broadcasts, appconfig, revocations). Turn Anonymous sign-in OFF in the Firebase console.

### Known limits (honest)

- Rules cannot verify signatures or decode base64, so `devices` cannot prove an XB1 code belongs to the uid; the dashboard verifies codes. With real accounts the uid is the identity, so this only matters for the optional offline path.
- Without Cloud Functions nothing runs automatically: deleting an account's Firestore data is done by the user (own `users`/`devices` docs) and by the OWNER (inbox, leads). Expired items are filtered by the apps and removed by staff.
- The Worker rate limit is in memory per Worker instance (best effort).

## Privacy statement

The cloud holds only: account details the user typed (name, email, optional phone and country, consent times), push tokens, public keys, member ids and tiers, leads the user chose to send, public broadcasts, and END-TO-END ENCRYPTED trip and message ciphertext. XPLORE cannot read trip contents from the cloud: the decryption key stays on the phone. See `../docs/PRIVACY-CLOUD.md`.

## Run and test locally (no accounts, no cost)

Java is needed only for the Firestore emulator (JDK 17 is fine).

```powershell
cd cloud
npm install
$env:JAVA_HOME = "C:\Users\HP\.tm_tools\jdk17.0.21_1"; $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
npm run test:rules      # starts the Firestore emulator, runs firebase/test/rules.test.mjs
npm run test:worker     # 16 unit tests, no network
npm run e2e             # Worker behind a real local HTTP server with mocked Google/FCM
.\scripts\setup-local.ps1   # starts Auth+Firestore+Hosting emulators, seeds owner@xplore.test / demo-password-123 and demo data
```

### `wrangler dev`

```powershell
cd cloud\worker
copy .dev.vars.example .dev.vars     # fake local secrets (git-ignored)
npx wrangler dev                     # http://127.0.0.1:8787  (GET /health works immediately)
```

Real ID-token verification needs real Google keys, so end-to-end push behaviour is checked by `npm run e2e` (mock Google) and by the unit tests; a live push can only be tried after the company creates its Firebase project.
