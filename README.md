<p align="center"><img src="docs/icon.png" width="128" height="128" alt="HyperRear icon"></p>

<h1 align="center">HyperRear</h1>

A "Now playing" card on the rear screen of the **Xiaomi 18 Pro Max**, for **any media app**: music, podcasts or
video. Xiaomi's rear screen only draws its music card for a short list of supported players; HyperRear shows its own
card for everything else, inside the rear screen's own card panel, without covering Xiaomi's rear launcher.

> Not affiliated with, endorsed by or sponsored by Xiaomi.

**Tested on one phone and one firmware (CN ROM). No root, Shizuku or Xposed: only standard app permissions.**

<p align="center">
  <img src="docs/screenshots/rear-cover-colors.webp" width="32%" alt="Rear card, Cover colors style">
  <img src="docs/screenshots/rear-fluid.webp" width="32%" alt="Rear card, Fluid style">
  <img src="docs/screenshots/rear-dot.webp" width="32%" alt="Rear card, Dot style">
</p>
<p align="center">
  <img src="docs/screenshots/home-light.webp" width="36%" alt="HyperRear's Home screen, light theme">
  <img src="docs/screenshots/home-dark.webp" width="36%" alt="HyperRear's Home screen, dark theme">
</p>

## Features

- **Any media app:** reads the active media session (the one playing, else the last one used) and shows its cover,
  title and artist with previous / play-pause / next buttons.
- **Five card styles**, all coloured by the cover:
  - **Cover colors:** the cover's main colour in dark and light glows, its second colour as an accent, modelled on
    Xiaomi's own music card;
  - **Glow** (default): a deep tint of the main colour with a vivid glow and a soft accent;
  - **Fluid:** soft drops of the cover's colour that drift and change shape;
  - **Canvas:** the cover itself, enlarged and blurred, drifting slowly (darkened on light covers so the buttons
    stay readable);
  - **Dot:** a dot-matrix look with a halftone cover, a dotted title and a red play button; it never moves.
  Black-and-white covers get a neutral graphite background in every style.
- **Live preview:** Home shows the real rear card, and its buttons control the player too.
- **The app follows the cover:** HyperRear's own colours, in light and dark, come from what is playing.
- **Card options:** elapsed and total time, an extra like / shuffle / repeat button when the app offers one, and
  a cover tap that does nothing, plays and pauses, or opens the playing app on the main screen.
- **Permissions screen:** every check HyperRear needs, with a shortcut to the right system page. Home shows a
  Setup section only while something is missing.
- **Always-on display:** a calmer centred variant with no buttons and a still background while the rear screen is
  in AOD.
- **Works with KDE Connect:** control your computer's player from the rear screen. A phone app that is playing
  takes the card first.
- **Leaves Xiaomi's own card alone:** the 20 players Xiaomi already supports (Spotify, YouTube Music, QQ Music…)
  are skipped by default so they keep the native card; every app can be turned on or off in **Apps**.
- **Missing artwork or titles:** falls back to the app's own notification picture, then a neutral cover; an app
  with no title gets its name on the card.
- **English and simplified Chinese**, following the system language.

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
2. Open HyperRear once before granting anything (HyperOS resets permissions granted before the first launch).
   If something is missing, Home shows it under **Setup**: tap **Fix** on each row.
   - **Notification access:** lets HyperRear see what is playing. If the switch is greyed out (app installed from
     a file rather than a store), open App info, tap ⋮ at the top right, choose **Allow restricted settings**,
     then grant access again.
   - **Notifications:** the card travels as a notification, so HyperRear must be allowed to post one.
   - **Autostart:** turn on HyperRear in the list that opens. Without it HyperOS stops the card after a while or
     after a restart.
   - **Battery optimization:** turn it off for HyperRear. If the card still disappears, set Battery saver to
     **No restrictions** in App info.
3. Play something: the card appears on the rear screen.

**Cover tap → Open app** needs one more permission, HyperOS's **"Open new windows while running in the
background"**: HyperRear asks for it when you pick that option.

**Requirements:** a Xiaomi 18 Pro Max on HyperOS (Android 16 or newer, minSdk 36).

## Updates

HyperRear has no internet permission and never checks for updates itself. To get them automatically, add
`https://github.com/Nerzouille/HyperRear-Unlocker` to [Obtainium](https://github.com/ImranR98/Obtainium) with its
default GitHub source: each release has a single signed APK and a `vX.Y.Z` tag. Every release is signed with the
same key, so it installs over the previous one and keeps your settings.

## Privacy

HyperRear has no internet permission, no account, no analytics and no crash reporting. It reads what is playing
only to draw the card; nothing leaves the phone. Its settings (style, card options, per-app choices) stay on the
device.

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
- [Doto](https://github.com/oliverlalan/Doto) by The Doto Project Authors (SIL Open Font License 1.1): the title
  font on Home and the Dot style's title, subset to Latin.

Xiaomi and HyperOS are trademarks of Xiaomi Inc. HyperRear is an independent project.

## Licence

HyperRear is under the [MIT licence](LICENSE).
