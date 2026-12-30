# Update notice (how it works and how to publish an update)

**For travellers:** Settings > All settings > App updates. The switch "Tell me when a new version is out" is **off by default**. When on, once a day the app asks GitHub for this project's latest release and shows a notification if it is newer. "Check now" does the same once, on demand. Nothing is downloaded or installed by itself: the notice opens the release page and the traveller downloads the APK and installs it. Builds made for Google Play (`-PplayBuild` or an app bundle) do not contain this feature.

**What is sent:** one plain HTTPS request to `https://api.github.com/repos/nvrmind007/travel-buddy/releases/latest` with the name "TravelBuddy" as the client. GitHub can see an internet address; nothing about the person or the phone is sent. Listed in the privacy text (`app/src/main/assets/help/privacy.md`, `docs/PRIVACY-POLICY.md`).

**For the owner, to publish an update:**
1. Raise `versionName` and `versionCode` in `app/build.gradle.kts` (or build with `-PtmVersionCode=N`).
2. Build the signed release (`./gradlew assembleRelease`, Gradle 8.7, JDK 17) and copy the APK.
3. Create a release on https://github.com/nvrmind007/travel-buddy/releases with the tag **`v<versionName>-<versionCode>`**, for example `v0.25.0-37`, and attach the APK. (Draft and pre-release entries are ignored by GitHub's "latest".)
4. Phones with the switch on are told within a day. A tag that is not a version, or not newer, is ignored.

**Tested:** the version rules (5 unit tests); on the emulator (a build with a lower build number): "Check now" with no release said up to date, with release `v0.24.0-36` published it opened the download page, and switching the daily check on produced the notification "A new version of Travel Buddy is available". Not tested on a real phone.
