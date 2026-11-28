# XPLORE itinerary delivery

XPLORE staff prepare a client's whole trip once. The client gets ONE file or ONE code. They import it and the trip appears everywhere in the app: Plan items with reminders, the hotel as a saved place, and the driver and concierge contacts. It works offline. It is a Member benefit.

## What XPLORE staff fill in

Copy `docs/itinerary-example.json` and change it. It is plain text. Keep the quote marks and commas as in the example.

Top of the file:
- `v`: always `1`.
- `id`: a unique name for this trip, like `XP-2027-0212-MEHTA-SUI`. If you send a corrected version later, KEEP THE SAME id. The app then replaces the old trip instead of adding a second one.
- `title`, `client`, `travellers` (list of names).
- `startDay`, `endDay`: written `2027-02-12` (year-month-day).
- `tz`: the time zone where the trip happens, like `Europe/Zurich`. If you leave it out it is `Asia/Kolkata`. All times in the file are local time in this zone, and reminders use it.
- `notes`: anything for the whole trip.

`hotel` (optional): `name`, `address`, `phone`, `lat`, `lon`, `notes`. If `lat` and `lon` are filled, the hotel is saved in My places and becomes "my hotel" for Take me back.

`contacts`: a list of `role`, `name`, `phone`. Put the driver first and write the role as `Driver` (the app looks for the word "driver" to show the driver name card). Number them from 0: the first contact is 0, the next is 1.

`days`: each day has a `date`, a `title` and `items`. Each item has:
- `time`: `HH:mm` (24 hour). Leave it out for "any time" (the Plan gets 09:00).
- `kind`: one of `FLIGHT`, `STAY`, `TRANSFER`, `DINING`, `ACTIVITY`, `NOTE`.
- `title` (needed), `place`, `lat`, `lon` (these give a Directions button), `notes`, `confirmation` (the client can tap it to copy), `contactIndex` (the contact to call for this item, for example the driver for a transfer).

Limits: up to 60 days, up to 60 items a day, about 200 KB. A trip that ended more than 30 days ago is refused.

## How to sign and send

You need Java 17 and the private key `private.pk8` (see MEMBERSHIP.md; it is the same key as membership codes. Never share it).

    java tools/XploreCodeTool.java trip C:\Users\HP\.tm_tools\xplore-keys\private.pk8 docs\itinerary-example.json

This prints a long code starting with `XPT1-` and also writes a file next to the JSON with the same name ending in `.xptrip` (here `docs\itinerary-example.xptrip`).

Send the client either the code (pasted in WhatsApp) or the `.xptrip` file. Do not change the JSON after signing. If you do, sign again.

To check a code or file: `java tools/XploreCodeTool.java checktrip <publicKeyBase64> <codeOrFile>`. It prints SIGNATURE OK or BAD SIGNATURE and the trip text.

## How the client imports

1. Open the app, go to My XPLORE trip.
2. Paste the code and tap Import my trip. Or tap Choose file and pick the `.xptrip` file.
3. If the app is set up to open shared files, tapping the `.xptrip` file in WhatsApp can open it directly.

The app checks the digital signature on the phone. If it is good, the trip shows "From XPLORE, Verified". If a single letter was changed, the app says the trip is not genuine and adds nothing.

Importing the same trip id again replaces the old Plan items and hotel place. Deleting the trip removes exactly the Plan items and hotel place it added. Things the client added by hand are never touched.

Only Members can import. Explorer users see a short teaser and a button to ask XPLORE.

## Good to know

- Nothing goes online. The trip is kept in the app's private storage, and its signature is checked again each time it is shown.
- The file is signed, not secret. Anyone who has the code can read the trip, so send it to the client only.
- Flight times are shown as written. Write them in the time zone given in `tz`.
