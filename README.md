<p align="center"><img src="docs/icon.png" width="128" height="128" alt="HyperRear icon"></p>

<h1 align="center">HyperRear</h1>

A "Now playing" card on the rear screen of the **Xiaomi 18 Pro Max**, for **any media app**: music, podcasts or
video. Xiaomi's rear screen only draws its music card for a short list of supported players; HyperRear shows its own
card for everything else, inside the rear screen's own card panel, without covering Xiaomi's rear launcher.

> Not affiliated with, endorsed by or sponsored by Xiaomi.

**Early version: tested on one phone and one firmware (CN ROM). No root, Shizuku or Xposed: only standard app
permissions.**

## Features

- **Any media app:** reads the active media session (the one playing, else the last one used) and shows its cover,
  title and artist with previous / play-pause / next buttons.
- **Colours from the cover:** a deep base tinted with the cover's main hue and two soft glows that drift slowly
  behind the card.
- **Always-on display:** a calmer centred variant with no buttons and a still background while the rear screen is
  in AOD.
- **Works with KDE Connect:** control your computer's player from the rear screen. A phone app that is playing
  takes the card first.
- **Leaves Xiaomi's own card alone:** the 20 players Xiaomi already supports (Spotify, YouTube Music, QQ Music…)
  are skipped by default so they keep the native card; every app can be turned on or off in **Apps**.
- **Missing artwork or titles:** falls back to the app's own notification picture, then a neutral cover; an app
  with no title gets its name on the card.

## Status

A one-person hobby project, built for my own phone and shared as-is.

- Tested only on a Xiaomi 18 Pro Max (M154FF, `madrid`), HyperOS **OS4.0.36.0.XEOCNXM**, Android 17,
  **CN ROM**. Other devices and global ROMs are untested.
- Sideloaded only: no store, no support. Issues and PRs may go unanswered.
- HyperRear relies on private HyperOS behaviour with no public contract: a system update may break it.
- The card travels as a notification, so that notification is visible in the shade. It must stay posted for the
  card to stay.
- No progress bar or audio-reactive motion: the rear screen redraws the whole card on every update, so the card
  only changes when the track, play state or cover changes.

## Install

1. Download `HyperRear-<version>.apk` from [GitHub Releases](https://github.com/Nerzouille/HyperRear-Unlocker/releases),
   check its SHA-256 against the release notes, install it and open HyperRear.
2. Fix every red row on its Home screen:
   - **Notification access:** lets HyperRear see what is playing. If the switch is greyed out (app installed from
     a file rather than a store), open App info, tap ⋮ at the top right, choose **Allow restricted settings**,
     then grant access again.
   - **Notifications:** the card travels as a notification, so HyperRear must be allowed to post one.
   - **Autostart:** turn on HyperRear in the list that opens. Without it HyperOS stops the card after a while or
     after a restart.
   - **Battery optimisation:** turn it off for HyperRear. If the card still disappears, set Battery saver to
     **No restrictions** in App info.
3. Play something: the card appears on the rear screen.

**Requirements:** a Xiaomi 18 Pro Max on HyperOS (Android 16 or newer, minSdk 36).

## Privacy

HyperRear has no internet permission, no account, no analytics and no crash reporting. It reads what is playing
only to draw the card; nothing leaves the phone. Its settings (on/off, per-app choices) stay on the device.

## Build

Requirements: JDK 21 and the Android SDK (platform 37.2).

```sh
git clone https://github.com/Nerzouille/HyperRear-Unlocker.git
cd HyperRear-Unlocker
./gradlew assembleDebug              # app/build/outputs/apk/debug/
./gradlew assembleRelease            # app/build/outputs/apk/release/
```

The release APK is signed only if a `keystore.properties` file (git-ignored) sits at the project root, with
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`; without it the release APK is unsigned.

## Credits

- [Material Symbols](https://fonts.google.com/icons) by Google (Apache License 2.0): the app's icons and the card's
  pause and extra buttons. The card's previous, next and play glyphs are HyperRear's own.
- [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) by Google (Apache
  License 2.0): the HCT color math behind the card styles (`app/src/main/java/.../mcu/`, original
  licence headers kept, package renamed).

Xiaomi and HyperOS are trademarks of Xiaomi Inc. HyperRear is an independent project.

## Licence

HyperRear is under the [MIT licence](LICENSE).
