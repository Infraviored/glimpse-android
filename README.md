<img src="fastlane/metadata/android/en-US/images/icon.png" width="64" height="64" alt="">

# Glimpse for Android

Your Nextcloud photos and videos, searchable by what is in them, who is in them, and when they were taken — in your pocket.

> **Requires the Glimpse server app:** Glimpse for Android is a companion app for [Glimpse on Nextcloud](https://apps.nextcloud.com/apps/glimpse) ([server repository](https://github.com/Infraviored/nextcloud-immich-search)), connected to your own [Immich](https://immich.app) instance. The app checks for Glimpse when you log in.

<p align="center">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3ddc84?logo=android&logoColor=white">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-6a3fd8?logo=kotlin&logoColor=white">
  <img alt="Needs Glimpse on your Nextcloud" src="https://img.shields.io/badge/needs-Glimpse%20on%20Nextcloud-0082c9?logo=nextcloud&logoColor=white">
  <a href="LICENSE"><img alt="License: AGPL-3.0-or-later" src="https://img.shields.io/badge/license-AGPL--3.0--or--later-2b7de9"></a>
</p>

## Download

- **GitHub Releases:** [Download the latest signed APK](https://github.com/Infraviored/glimpse-android/releases/latest)
- **F-Droid:** coming soon
- **IzzyOnDroid:** coming soon

## Screenshots

<p align="center">
  <img src="docs/screenshots/app-timeline.png" width="24%" alt="Timeline in year bands">
  <img src="docs/screenshots/app-search.png" width="24%" alt="Search by content: astronaut floating in space">
  <img src="docs/screenshots/app-people.png" width="24%" alt="People">
  <img src="docs/screenshots/app-map.png" width="24%" alt="Map with photo pins">
</p>
<p align="center">
  <img src="docs/screenshots/app-person.png" width="24%" alt="A person's page">
  <img src="docs/screenshots/app-viewer.png" width="24%" alt="Full-screen viewer">
  <img src="docs/screenshots/app-login.png" width="24%" alt="Login with your Nextcloud">
</p>
<p align="center">
  <img src="docs/screenshots/app-video.png" width="24%" alt="Search for 'astronaut underwater in a pool': two video moments, 9:53 and 1:22, among the photos">
  <img src="docs/screenshots/app-moment.png" width="24%" alt="The video opened at 9:53, divers in the training pool">
  <img src="docs/screenshots/app-info.png" width="24%" alt="Info sheet: date, who is in the photo, folder, similar, download, move, copy, album, tag">
</p>
<p align="center"><sub>Search finds the moment inside a video and plays it from there. Info shows when, who and where, and what to do next.</sub></p>

---

Type "beach at sunset" or a friend's name and get the picture, from the photos you already keep in
Nextcloud. There is no second cloud and no extra account: the app talks to your Nextcloud, and
Nextcloud decides what you may see.

## Features

- **Search by content.** The search lens sits at the bottom of every screen. Describe what is in
  the picture, narrow the results to photos, videos, a person or a tag, and come back to recent
  searches.
- **Search inside videos.** With "Search inside videos" on in Glimpse, a search also finds the
  moment in a video: the result shows that still with its time, and the video plays from there.
- **Timeline.** All your pictures in year bands, newest first, with "On this day" memories. Drag
  the year scrubber to jump to any year, keep scrolling in both directions, and go "Back to today".
- **People.** Everyone Immich recognised in pictures you can open. Rename a person in place,
  favorite or hide them, merge two that are the same, and take wrong pictures out of a person.
- **Map.** Your geotagged pictures as pins on a map in the app's colours; tap a pin for its
  pictures. The map tiles come through your Nextcloud.
- **Folders.** Your Nextcloud folders as galleries.
- **Viewer.** Zoom into photos and play videos. The picture's folder sits above the actions
  (tap to open it). Below the picture: share, favorite, similar, info and delete; the info sheet shows the date, who is in the photo and its folder, and offers
  download, move, copy, album and tag.
- **Do things with many at once.** Select pictures (long-press), then share, favorite, download,
  move or copy them to a folder (with undo), add them to an album, tag them, or delete them
  (they go to the Nextcloud trash bin).
- **Private area.** Mark pictures private; they only show after you unlock with your Nextcloud
  password, and lock again with one tap.
- **Sensitive pictures** (when your server allows it and you turned it on in Glimpse's settings
  on the web): recognised pictures carry a small mark; the eye at the top shows all, hides them
  or shows only them, and you mark a picture as sensitive or not with one tap in the viewer.
  "Train the sensitive filter" shows what the filter lets through and what it hides, side by
  side; hide or bring back a selection and it learns from that in the background.
- **Duplicates.** Groups of near-identical pictures, with Immich's pick of what to keep; delete
  the rest in one go or mark a group as not duplicates.
- **Light and dark**, following the system setting, in Glimpse's design. English and German.

## Requirements

- **A Nextcloud with the [Glimpse app](https://apps.nextcloud.com/apps/glimpse)**
  ([server repository](https://github.com/Infraviored/nextcloud-immich-search))
  installed and enabled for you, connected to an Immich server. The app checks this when you
  log in and tells you if Glimpse is missing.
- **Android 10** or newer.

## Install

1. Download the latest APK from
   [Releases](https://github.com/Infraviored/glimpse-android/releases/latest) and open it on your phone.
   Android asks once whether your browser or file manager may install apps.
2. Open Glimpse and enter your Nextcloud address, e.g. `cloud.example.com`.

## How the login works

1. You enter your Nextcloud address.
2. Nextcloud's own login page opens in the browser
   ([Login Flow v2](https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow/index.html)).
   Your password, two-factor authentication and single sign-on all stay with Nextcloud. **The app
   never sees your password.**
3. After you allow access, Nextcloud gives the app an **app password**. The app stores it
   encrypted, with a key from the Android keystore. You can see and revoke it in Nextcloud under
   *Settings → Security → Devices & sessions*.

*Log out* (tap your avatar) deletes the app password on the server and in the app.

## Build

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew testDebugUnitTest assembleDebug        # app/build/outputs/apk/debug/
./gradlew assembleRelease                        # signed only with keystore.properties, see app/build.gradle.kts
```

- Debug builds install next to release builds as `com.infraviored.glimpse.debug`.
- Release builds are minified.
- The APK carries no Google dependency metadata, so it is suitable for F-Droid (see [docs/FDROID.md](docs/FDROID.md)).

Stack:

- Kotlin and Jetpack Compose (Material 3)
- OkHttp
- Coil 3 with telephoto for zooming
- Media3 ExoPlayer

The app only uses Glimpse's JSON API (`/apps/glimpse/api/…`) and Nextcloud's login and WebDAV
endpoints. Thumbnails come through Glimpse, which checks permissions on the server.

## Screenshots of every screen

`tools/shots/shots.py` installs the debug build into a headless emulator, walks through the app and
writes numbered PNGs and an `index.md` (file, screen, taps that led there, problems seen), for
usability reviews. It needs Python 3, the Android SDK with the `android-36` `google_apis` x86_64
image, KVM and an account to log in with.

```bash
./gradlew assembleDebug
tools/shots/shots.py --password-file <file with an app password> --user <user> --server <url> --out <folder>
tools/shots/shots.py ... --only viewer --only search   # just the shots with these names (--list shows all)
```

- It creates its own AVD `glimpse-ux` on port 5584 (2 cores, 2 GB) and shuts it down at the end
  (`--keep` leaves it running). `--theme light`, `--blur` (blur all photos).
- The login goes through the debug build's `files/debug-account`; release builds do not have it.
- It only looks: actions that change data are never tapped, questions are photographed and left.
  Server settings that hide pictures (sensitive pictures mode) are reported, not changed.
- Text in `<folder>/notes.json` (`{"shot-name": "what is wrong"}`) is added to the problems column.

## License

AGPL-3.0-or-later, like Glimpse itself. The Bricolage Grotesque font is under the SIL Open Font
License ([licenses/OFL-BricolageGrotesque.txt](licenses/OFL-BricolageGrotesque.txt)).
