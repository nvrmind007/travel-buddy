# Membership in Travel Buddy by XPLORE

## The two tiers

- **Explorer** is free for everyone. It has the safety tools (SOS, emergency numbers, Take me back), Chat and Phrases, Currency, Time, Packing, Country essentials, personal Expenses, up to 5 Documents, the Sanctuaries and seasonal guide, Plan Your Journey, and viewing curated trip plans.
- **Member** is for XPLORE clients (and, later, paying subscribers). It adds Speak, Talk, Camera translate, Notes, saving trips and AI planning, Nearby details and notes, Travel groups, Expense summaries, reports and Insights, unlimited Documents and expiry reminders, offline map downloads, itinerary delivery, and priority concierge.

SOS, emergency numbers and Take me back are never locked. A unit test fails if anyone changes that.

To move a feature between tiers, edit the one table at the top of `app/src/main/java/com/travelmate/app/logic/Membership.kt` (`enum class Feature`).

## How XPLORE gives a client a code

You need Java 17 and the private key (see below). From the project folder:

    java tools/XploreCodeTool.java issue C:\Users\HP\.tm_tools\xplore-keys\private.pk8 --name "Client Name" --days 365

It prints one line starting with `XB1-`. Send that line to the client (WhatsApp is fine). They open More, then Membership, paste it (or scan it as a QR code) and tap Activate.

- `--days 0` makes a code that never expires.
- Check a code: `java tools/XploreCodeTool.java check <publicKeyBase64> <code>`
- Make a QR code from the code text with any QR maker if you want clients to scan.

## Codes are checked on the phone, offline

The app has no server and no accounts. Each code carries the client name, an expiry day and a digital signature. The app holds only the public key, so it can check a signature but cannot make a code. Changing any letter of a code, or of the saved copy on the phone, makes the signature fail. The saved code is checked again each time the app starts.

## Expiry

A code works up to and including its last day, then the phone goes back to Explorer. Nothing is deleted. The client activates a new code to continue. Codes are not tied to one phone, so a client can share one. Use short expiry dates for demo codes.

## A lost private key

The private key is the only thing that can make codes. If it is lost or stolen:
- Lost: nobody can make new codes. Existing codes keep working until they expire. To recover, make a new key pair and release a new version of the app with the new public key. Old codes will stop working in that version, so every member needs a new code.
- Stolen: anyone could make codes. Do the same: new key pair, new app version.

## Backing up the private key

The key is `private.pk8` in `C:\Users\HP\.tm_tools\xplore-keys\`. Copy it to at least two safe places that are not the repo: for example an encrypted USB stick kept at the office, and a password manager's secure file. Never email it, never put it in git, never paste it in a chat. The folder name `xplore-keys/` is already in `.gitignore`.

The public key is in `public.x509.b64` and in `Entitlement.kt`. It is safe to share.
