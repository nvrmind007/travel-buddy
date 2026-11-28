# XPLORE Admin dashboard

Static site, vanilla JS ES modules, no build step. Firebase JS SDK 10.14.1 and the MIT `qrcode-generator` are vendored in `vendor/`, so it works offline against the emulators.

## Run it

- Double-click `start-dashboard.bat` (or `.\start-dashboard.ps1`). It serves this folder on http://localhost:5173 with a tiny dependency-free Node server (`serve.mjs`) and opens the browser. Add `emulator` (bat) or `-Emulator` (ps1) for demo mode.
- Real project: copy `cloud/config.example.json` to `cloud/config.json` (public identifiers only). `serve.mjs` serves it as `/config.json`.
- Demo mode: `http://localhost:5173/?emulator=1` uses project `demo-xplore`, Auth emulator 127.0.0.1:9099, Firestore 127.0.0.1:8080, Worker http://127.0.0.1:8787. Optional `&pub=<base64 public key>` overrides the signing public key (for a throw-away test key), `&worker=`, `&authPort=`, `&fsPort=`.
- Demo emulator sign-in: type an email that exists in `admins` (seed: owner@, admin@, staff@example.com).

## Tests

- `node --test "cloud/admin/tests/*.test.mjs"` pure modules (DER, signing, ECIES, trip validation, QR sizing, topics, roles, key backup, config).
- `node cloud/admin/tests/compat.mjs` Java tool and docs example compatibility (JDK path default `C:\Users\HP\.tm_tools\jdk17.0.21_1\bin\java.exe`, or pass a path).
- Emulator flow: start emulators with `cloud/admin/tests/tmp/firebase.json` (copy the real `cloud/firebase/firestore.rules` to `tests/tmp/firestore.real.rules`; `firestore.permissive.rules` is a TEMPORARY test-only fallback), then `node tests/seed.mjs` and `node tests/flow.mjs`. firebase-tools 13.x works with JDK 17; newer versions need JDK 21.
- `selftest.html` (also linked from Settings) signs and verifies a sample in the browser, no network.

## Later: packaging as an installable Windows app

The folder is already a self-contained web app, so it can be wrapped without changes: either (a) Chrome/Edge "Install app" from http://localhost:5173 (it needs `serve.mjs` running, so keep the launcher), or (b) a small Electron or WebView2 shell whose main process runs the same static server and loads it, built with `electron-builder`. Keep the CSP; load only http://localhost. Not built yet.

## Design notes

- The private signing key is loaded from a file picked in the browser, imported as a non-extractable WebCrypto key, held in memory only, forgotten after 30 minutes idle or on sign-out.
- `memberUntil` is an epoch day and 0 means "no membership", so "no end date" is stored as `99999` (year 2243).
- Leads "done" state is kept in localStorage only.
- All UI text goes through `textContent`; no `innerHTML`, no inline handlers or styles; strict CSP meta tag.
