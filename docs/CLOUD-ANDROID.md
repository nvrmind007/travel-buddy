# XPLORE Cloud on Android (plain English)

## What it is
An optional free account for Travel Buddy. With an account the app can: sync, receive trips sent by XPLORE (locked so only that phone can open them), show news and app updates, and send an enquiry from "Plan your journey". Without an account (guest mode) the app works exactly as before, fully offline, with Explorer limits. Nothing goes to the cloud.

Everything uses free Firebase features only (Firestore, email sign-in, push). No paid parts, no Cloud Functions, no storage.

## What is sent, and when
Only after the person creates an account and verifies their email:

| What | Where | When |
|---|---|---|
| Name, email, terms and privacy acceptance times, "Explorer" | `users/{uid}` | at sign-up; "last seen" at each sync |
| Phone's public key, push address, "android", app version | `devices/{uid}` | at sync, when changed or weekly |
| "accepted" or "dismissed" on an inbox item | `inbox/{uid}/items/{id}.status` | when the person taps the button |
| Name, phone, destination, message, consent | `leads/{id}` | only when the person sends an enquiry and ticks the box |

The password goes straight to Firebase Authentication; the app never stores it. The phone's private key is made on the phone, kept encrypted by the Android Keystore, and never leaves it. Trips arrive encrypted (ECIES) so even XPLORE's database cannot read them. Notes, documents, money and trips stay on the phone.

The app reads: its own `users/{uid}` (membership), its own inbox, `broadcasts`, `appconfig/current`.

## Membership
The app is a Member when EITHER a valid offline activation code is entered OR the cached `users/{uid}` says `tier = MEMBER`, `revoked = false` and today is not past `memberUntil`. The cached membership keeps working offline until `memberUntil`; if the phone was offline and never saw the end date, there is a 7-day grace. `memberUntil = 0` means no membership. If `revoked` is true at the next successful sync, the phone becomes Explorer (a saved offline code is also switched off).

## How people switch it off
- Sign out (More > Account): stops push, deletes the push address on the phone, forgets cached cloud data.
- Delete my account (needs the password): deletes `users/{uid}`, `devices/{uid}` and the sign-in. Trips already added stay on the phone.

## Sign-in methods
Email and password, with email verification and password reset. Google sign-in is not included yet (it needs the app's signing fingerprint registered in the Firebase console); it can be added later.

## Offline at first launch
Creating an account needs internet once. Guest mode works offline. If the owner sets `requireAccount: true`, the first screen says "Connect to the internet once to create your account" until the phone is online; after signing in, the app works offline.

## Hand-over: connecting the app to the real Firebase project
1. In the Firebase console create the project (Spark plan). Enable Authentication > Email/Password. Enable Firestore. Enable Cloud Messaging. Publish the Firestore rules from the cloud folder.
2. Add an Android app with package `com.travelmate.app`. Do NOT add `google-services.json` to the app.
3. Copy `app/src/main/assets/xplore_cloud.example.json` to `app/src/main/assets/xplore_cloud.json` and fill: `projectId`, `apiKey` (Web API key), `appId` (Android app id), `senderId` (project number), `workerUrl`. Keep `"enabled": true`. Set `"requireAccount": true` only if everyone must have an account. Leave `emulatorHost` empty.
4. Build the app. The file `xplore_cloud.json` is ignored by git on purpose. Without it, or with `"enabled": false`, the cloud is off and nothing loads.

## Testing on a PC with the Firebase emulator
1. Install the Firebase CLI and run `firebase emulators:start --only auth,firestore` in the cloud folder.
2. In `xplore_cloud.json` use any placeholder values for the ids and set `"emulatorHost": "10.0.2.2"` (the Android emulator's name for the PC). On a real phone use the PC's Wi-Fi address instead, and allow it in the PC firewall.
3. The app then uses Auth on port 9099 and Firestore on 8080. Accounts, verification (the emulator shows the link in its log), rules and inbox sync can all be tested.
4. Push (FCM) cannot be emulated. Test it against the real project; everything else works without it.
