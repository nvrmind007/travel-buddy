# Android and iPhone: same to same

Rule: the two apps must behave the same. The way we keep that true:
1. The rules live in plain logic on both sides (Kotlin and Swift).
2. Android generates golden examples (`docs/ios/*-vectors.json`); the Swift code must reproduce every one on a cloud Mac.
3. For groups it also works the other way: Swift generates `docs/ios/swift-vectors.json`; the Android tests must open and reproduce it.

Status as of 2026-11-28. "Same" means proven by the shared examples. "Screens" means the iPhone screen exists but was only compiled and unit-tested on a simulator, never tapped through or run on a real iPhone.

| Feature | Android | iPhone | Same behaviour proven by |
|---|---|---|---|
| Group: IDs, invitation, encrypted update file, merge, who pays whom | yes | yes + screens | both directions (test-vectors.json and swift-vectors.json) |
| Group: share by file (WhatsApp, AirDrop...) between Android and iPhone | yes | yes | both directions |
| Group: QR scan | yes | yes (compiled only: the simulator has no camera) | |
| Group: Sync nearby (no internet) | yes (Google Nearby) | no | **cannot be the same across platforms**, see below |
| My details, unique ID | yes | yes + screens | tests on each side |
| Personal expenses, split, settle, report, CSV | yes | yes + screens | money-vectors.json |
| Currency conversion and saved rates | yes | yes + screens | money-vectors.json |
| Documents, expiry reminders, trash, encrypted photos | yes | yes + screens | docs-vectors.json |
| Plan, reminders, calendar file | yes | yes + screens | plan-vectors.json |
| SOS numbers, help phrases, check-in, lost-phone list | yes | yes + screens | safety-vectors.json (lost-phone wording is platform specific) |
| Time, world clock, packing, allowance, medical card, trip modes | yes | yes (allowance screen added) | essentials-vectors.json |
| Home dashboard | yes | partly: clocks, next plan, spending, documents, tips, emergency, what works now (only for features that exist on iPhone) | home-vectors.json |
| Take me back (compass to the hotel, retrace steps, walking trail, GPX) | yes | yes + screens | maps-vectors.json |
| Saved places (hotel, airport, safe place) | yes | yes + screens, travel in backups both ways | maps-vectors.json, swift-vectors.json |
| Directions (free OpenStreetMap routing, saved route, turn-by-turn from GPS) | yes | yes + screens (list view, no map drawing yet) | maps-vectors.json |
| Map with saved places, route and trail, and offline map areas (3,000 tiles / 50 MB rules) | yes | yes + screens (compiled only; never shown on a real map) | offline-plan rules tested in Swift; map drawing untested |
| Nearby places | yes | no | |
| Translate, camera, speech, phrasebook | yes | no | |
| AI assistant and guide | yes | no | |
| Backup and restore (same encrypted file both ways) | yes | yes + screens | security-vectors.json and swift-vectors.json (Android's own reader opens the iPhone backup) |
| PIN lock, duress PIN with empty decoy, erase after wrong PINs | yes | yes + screens | security-vectors.json (PIN hashes identical both ways) |
| Fingerprint/face unlock | check Android | no | |
| Widgets | yes | no | |

## Differences that the platforms force (will not be identical)
- **Sync nearby between an Android phone and an iPhone is not possible with Google Nearby or Apple Multipeer.** Android-to-Android and iPhone-to-iPhone can be done; across platforms we can only share the update file (works today) or later build our own same-Wi-Fi sync on both sides.
- The lost-phone wording names Find My Device on Android and Find My on iPhone.
- Continuous background listening (Talk) is restricted on iPhone; it will work while the app is open.
- iPhone "time-sensitive" notifications need a signed app (Apple Developer account).
- Reminders: Android uses WorkManager, iPhone uses system-scheduled notifications (at most 64 waiting; the app keeps the nearest 60).

## What is not verified anywhere
Real iPhone behaviour (no Apple account, no device): notifications, Keychain, photo picker, location, SMS, share sheet, file import.

## Map provider rules that differ on iPhone
Android limits offline downloads to 4 parallel requests and sends its own name in the User-Agent (the free map provider asks for both). The iPhone map library does not expose either setting, so the iPhone app follows the other rules (user-started, under 3,000 tiles and 50 MB) but not these two. Before publishing the iPhone app, check the provider's terms again.
