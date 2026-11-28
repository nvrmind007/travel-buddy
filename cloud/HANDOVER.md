# XPLORE Cloud: hand-over guide for the company owner

You do not need to be technical. Allow about 2 hours with the developer beside you the first time. Menu names on Google and Cloudflare websites change now and then; if a button has moved, look for the same words nearby.

Everything here is FREE as long as you follow section 3. You never need a credit card.

## 1. Accounts the company must create

Use ONE company email that several trusted people can access (for example `cloud@yourcompany.com`, a Google Workspace or normal Gmail address). Turn on 2-step verification on every account.

### A. Google account (for Firebase)
1. Go to accounts.google.com, click Create account, choose "To manage my business", use the company email.
2. Turn on 2-Step Verification (Google Account, Security).

### B. Firebase project (Spark plan = free)
1. Go to console.firebase.google.com, sign in with the company Google account.
2. Click Create a project. Name it, for example, "XPLORE". Say No to Google Analytics (not needed). Click Create.
3. The plan is Spark (free) by default. Never click Upgrade. Never choose Blaze.
4. Build menu, Authentication, Get started. Under Sign-in method turn ON "Email/Password" and ON "Google". Leave "Anonymous" OFF. Do not turn on "Phone" (SMS costs money).
5. Build menu, Firestore Database, Create database, choose a region near your customers (for India, `asia-south1` Mumbai), start in Production mode.
6. Project settings (gear icon), General: note the Project ID, then under "Your apps" add a Web app (name "XPLORE admin"), and copy the config values (apiKey, appId, messagingSenderId, authDomain). These are not secret.
7. Project settings, Cloud Messaging: nothing to do, FCM is already on.
8. Project settings, Service accounts, "Generate new private key". Save the file somewhere safe. This is a SECRET (see section 4).
9. Do NOT open Storage or Functions. They need the paid plan.

### C. Cloudflare account (free Workers plan)
1. Go to dash.cloudflare.com, Sign up with the company email. No card is asked on the free plan.
2. Workers & Pages, choose a workers.dev subdomain when asked, for example `xplore`. Your Worker address will be `https://xplore-push.xplore.workers.dev`.

### D. GitHub account (free)
1. github.com, Sign up with the company email. Create an organisation (free) for the company.
2. The developer transfers the app repository to the organisation (Settings, Transfer). Releases (the APK files) are published there.

## 2. Filling in the settings and deploying

1. Copy `cloud\config.example.json` to `cloud\config.json`. Fill in the Firebase values from step B6, `workerUrl` (from C2), `adminOrigin` (`https://<project-id>.web.app`), `releaseRepo` (`organisation/repo`), and `firstOwnerEmail` (the first owner's Google/email).
2. In PowerShell run: `.\cloud\scripts\deploy.ps1`. It signs you in to Firebase and Cloudflare (browser windows open), publishes the rules, the dashboard and the Worker. It refuses to run if the settings still contain demo values.
3. When it asks for Worker secrets, paste:
   - `FCM_SERVICE_ACCOUNT`: the whole text of the service-account file from B8.
   - `ADMIN_ROLES`: `{"owner@yourcompany.com":"OWNER"}` (use the first owner's email).
4. Create the first owner: `.\cloud\scripts\seed-admin.ps1 -Email owner@yourcompany.com -Name "Owner Name" -ServiceAccount C:\path\to\key.json`. Then DELETE the key file from that computer (keep the copy in the password manager).
5. Open the dashboard address, sign in with the owner's email (verify the email first if asked). You are in.

## 3. What is free and what could ever cost money

Free forever at XPLORE's size: Firebase Auth (email and Google sign-in), Firestore (generous daily limits: about 50,000 reads and 20,000 writes per day), Hosting, FCM push (unlimited), Cloudflare Worker (100,000 requests per day).

Things that would cost money, and how to avoid them:
- Blaze plan: never upgrade the Firebase project. If Firebase says a feature "requires Blaze", do not use it.
- SMS or phone sign-in: do not enable (SMS is billed).
- Cloud Storage and Cloud Functions: not used, do not enable.
- Cloudflare paid plan or paid add-ons (KV, R2, Durable Objects): not used.
- Custom domain: optional, costs a domain name (about 800 rupees per year). Not needed.

If the free daily limits are ever exceeded, the service simply stops accepting requests until the next day. It does not charge you.

## 4. Secrets: what they are and where each lives

| Secret | What it is | Where it lives | Never |
|---|---|---|---|
| Activation-code private key (`private.pk8`) | Makes membership codes | Two offline copies (encrypted USB at the office, password manager file). Recorded (fingerprint only) in the dashboard Key register | In git, email, chat, or Firestore |
| Firebase service-account JSON | Lets the Worker send push | Cloudflare Worker secret `FCM_SERVICE_ACCOUNT`; one backup in the password manager | In git or on a shared drive |
| `ADMIN_ROLES` | Who is OWNER/ADMIN/STAFF for push | Cloudflare Worker secret | In git |
| Company Google account password and 2-step recovery codes | Controls Firebase | Password manager, printed recovery codes in the office safe | Shared by chat |
| Cloudflare and GitHub logins | Control the Worker and releases | Password manager | Shared by chat |

The Firebase web settings (apiKey, appId, etc.) and the activation public key are NOT secret.

## 5. Roles: who can do what

| | STAFF | ADMIN | OWNER |
|---|---|---|---|
| See customers, trips inbox, enquiries | yes | yes | yes |
| Send a trip or message to one customer | yes | yes | yes |
| Handle enquiries | yes | yes | yes |
| Change a customer between Explorer and Member, revoke | no | yes | yes |
| Broadcasts to everyone, app update info | no | yes | yes |
| Push to groups | no | yes | yes |
| Add or remove staff, Key register, audit log | no | no | yes |

The owner is the very first account. Plan for two OWNER accounts (two trusted people) so the business is never locked out.

### Add a staff member
1. The person creates an account in the Travel Buddy dashboard sign-in page (email + password, then clicks the verification link in their email) or signs in with Google.
2. OWNER opens Staff in the dashboard, Add, enters the email, name, and role.
3. OWNER updates the Worker secret so push permissions match: in `cloud\worker` run `npx wrangler secret put ADMIN_ROLES` and paste the full new list, for example `{"owner@yourcompany.com":"OWNER","asha@yourcompany.com":"STAFF"}`.

### Remove a staff member (when they leave)
1. OWNER opens Staff, finds them, sets Active off (or Remove).
2. Remove their email from `ADMIN_ROLES` the same way as above.
3. If they had the password manager, rotate the shared passwords (section 7).

## 6. Move ownership from the developer to the company, and remove the developer

Firebase:
1. Firebase console, Project settings, Users and permissions, Add member: the company Google account, role Owner.
2. Sign in as the company account and check you can see the project.
3. Same page: remove the developer's account.

Google Cloud (same project): console.cloud.google.com, select the project, IAM & Admin, IAM: confirm the company account is Owner; remove the developer's entry.

Cloudflare: Manage account, Members, invite the company email as Super Administrator; then the developer removes themselves. If the developer created the Cloudflare account with a personal email, instead change the account email to the company email and reset the password.

GitHub: Transfer the repo to the company organisation, add company owners, remove the developer from the organisation.

Then rotate secrets (next section) so anything the developer ever saw stops working.

## 7. Rotating keys

- Service account (push): Firebase console, Project settings, Service accounts, Generate new private key. Run `npx wrangler secret put FCM_SERVICE_ACCOUNT` and paste it. Then in Google Cloud, IAM & Admin, Service accounts, open the account, Keys, delete the old key. Test by sending a push.
- Worker roles: `npx wrangler secret put ADMIN_ROLES`.
- Passwords: change in the password manager and in each service.
- Activation-code key: see section 9.

## 8. Backup and export

- Firestore export on the free plan: the managed export needs Blaze, so do not use it. Instead, the dashboard has an Export button (CSV/JSON of members, customers and enquiries); run it monthly and keep the file in company storage. Trip contents are encrypted and cannot be exported readable; that is by design.
- Keep the repository on GitHub as the backup of the app, rules, Worker and dashboard.
- Keep `cloud\config.json` (no secrets) in the password manager too.

## 9. If the activation-code signing key is lost or stolen

(The key that makes `XB1-` membership codes. Full details in `docs\MEMBERSHIP.md`.)
- Lost: nobody can make new offline codes; old codes keep working until they expire. Customers with real accounts are NOT affected because their membership lives in their account. Recover by making a new key pair and releasing a new app version containing the new public key; old codes stop working in that version.
- Stolen: assume someone can make codes. Do the same, immediately. Mark the old key COMPROMISED in the dashboard Key register, add the new one as ACTIVE, and revoke known-bad member ids in Revocations.
- Prevention: two offline backups, as in section 4.

## 10. One-page checklist

Accounts
- [ ] Company Google account with 2-step verification
- [ ] Firebase project on Spark (NOT Blaze); Email/Password and Google ON; Anonymous and Phone OFF
- [ ] Firestore created (Production mode, Mumbai)
- [ ] Cloudflare free account, workers.dev subdomain chosen
- [ ] GitHub organisation, repo transferred

Deploy
- [ ] `config.json` filled in (no demo ids)
- [ ] `deploy.ps1` finished without errors
- [ ] Worker secrets set: `FCM_SERVICE_ACCOUNT`, `ADMIN_ROLES`
- [ ] First OWNER created with `seed-admin.ps1`, key file deleted
- [ ] Signed in to the dashboard as OWNER
- [ ] Second OWNER added (and listed in ADMIN_ROLES)
- [ ] Test push to a phone

Ownership
- [ ] Company is Owner in Firebase and Google Cloud, developer removed
- [ ] Company is administrator in Cloudflare and GitHub, developer removed
- [ ] Secrets rotated after the developer left

Safety
- [ ] Activation private key: 2 offline copies, fingerprint in Key register
- [ ] Recovery codes in the office safe
- [ ] Monthly export reminder set
- [ ] `docs\PRIVACY-CLOUD.md` reviewed by a lawyer, grievance contact filled in
