# HyperRear: agent brief

This file is the whole context. No earlier conversation is available to you; everything learned so far is written here.

## Goal

HyperRear is a standalone Android app that shows a custom "Now playing" card on the rear screen of the
**Xiaomi 18 Pro Max** (model M154FF, codename `madrid`, **HyperOS 4.0 CN**, `ro.miui.region=CN`, **Android 17**).

- It works for **any media app** (any active `MediaSession`), not only one player.
- **No root**, no Shizuku, no Xposed. Plain app permissions only.
- It must **not cover Xiaomi's rear launcher**: the card lives inside Xiaomi's own rear-screen UI as one of its
  cards, it is not an overlay window or an activity on the rear display.
- By default it skips apps that Xiaomi's native rear music card already supports (list below), so those keep
  the native card.

## Repository state

- Android app, Gradle (Kotlin DSL), one module `app`, package `io.github.nerzouille.hyperrear` (debug builds add
  `.debug`). Versions are in `gradle/libs.versions.toml`; compileSdk 37.2 (Compose 1.13 needs ≥ 37.1), minSdk 36,
  targetSdk 37, JDK 21 through toolchains (Kotlin and lint; foojay resolver in `settings.gradle.kts`), so the build
  works whatever JDK (17+) runs Gradle.
- Layout: `media/` (notification listener, session tracking, metadata), `rear/` (card renderer, poster, rear display,
  card buttons), `data/` (DataStore settings, native-app list), `ui/` (Compose screens).
- Every source file carries `// SPDX-License-Identifier: MIT` + `// Copyright (c) 2026 Nerzouille` (XML: same in a
  comment). Icons are Material Symbols Rounded (Apache-2.0) converted to vector drawables, except the card's
  previous, next and play glyphs, which are our own.
- Release: R8 + resource shrinking (~2.6 MB). Signed with the user's release key when `keystore.properties`
  (git-ignored: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) is at the project root, else unsigned;
  `-PsignReleaseWithDebugKey` signs it with the debug key for local tests only. Never read, print or commit the
  keystore or its passwords. An APK signed with another key can't update an installed one: uninstall first, then
  grant the permissions again (Home lists them).
- GitHub releases: tag `vX.Y.Z`, one asset `HyperRear-X.Y.Z.apk` signed with the release key, SHA-256 of the APK and
  of the signing certificate at the end of the notes. The README points users to Obtainium's default GitHub source,
  which needs exactly that (one APK per release; it skips pre-releases by default, and 1.0.0 is the first release
  that isn't one). The user publishes releases; create them as drafts.
- The original experiment sources (`handoff/`) were ported and deleted; the rules below are what was learned.

## How it works

The rear screen is drawn by the system app **`com.xiaomi.subscreencenter`** (APK at
`/product/app/subscreencenter/subscreencenter.apk`). It renders a notification as a custom card when the
notification carries Xiaomi's `miui.rear.*` extras.

### Path

1. The app posts an ordinary notification with the extras below.
2. **SystemUI** (MiuiSystemUI) forwards it to subscreencenter's `SubScreenService` (binder
   `postNotification`). It did forward ours. What SystemUI checks before forwarding was not decompiled; one
   hypothesis is that it requires the app to be allowed to post focus notifications. The app can ask about
   itself (the provider only answers for the calling package; `adb shell` is refused):
   `contentResolver.call("content://miui.statusbar.notification.public", "canShowFocus", null, Bundle{ "package" = ownPackage })` → `getBoolean("canShowFocus")`. It returned true for the experiment app.
3. **subscreencenter** reads `business` from `miui.rear.param`, checks it against its app registry, then inflates
   `miui.rear.rv` as a card (`RemoteViews.apply()`), or `miui.rear.rvAOD` while the rear screen is in AOD.

### The extras (exact)

| Key | Type | Content |
|---|---|---|
| `miui.rear.param` | String (JSON) | `{"rear_param_v1":{"business":"live_update_progress"}}` |
| `miui.rear.rv` | `RemoteViews` | The card shown while the rear screen is on. |
| `miui.rear.rvAOD` | `RemoteViews` | The card shown while the rear screen is in AOD. If missing, subscreencenter uses `miui.rear.rv`. |
| `miui.rear.pics` | `Bundle` | `"miui.rear.pic_cover"` → `Icon.createWithBitmap(roundedCover)` |
| `miui.rear.actions` | `Bundle` | `"miui.rear.action_previous"`, `"miui.rear.action_play_pause"`, `"miui.rear.action_next"` → `Notification.Action` (icon, label, broadcast `PendingIntent`) |

Put them with `NotificationCompat.Builder.addExtras(bundle)`. Clicks on the card's views are wired with
`RemoteViews.setOnClickPendingIntent` to explicit, non-exported broadcasts handled by the app (the experiment
used `PendingIntent.getBroadcast(..., FLAG_IMMUTABLE)` with `Intent(action).setPackage(ownPackage)`).
`pics` and `actions` were always sent alongside; it was never tested whether the card needs them when `rv` is
present. Keep sending them unless you test that.

### Why `live_update_*` gets past the whitelist

subscreencenter has an app registry, hardcoded as the XML resource `res/xml/sub_screen_app_registry.xml` inside
its APK (CN builds; international builds use `sub_screen_app_registry_global.xml`). It is parsed once and cached.
It is on the read-only, verified `/product` partition; there is no Settings key, no cloud config, and the
per-app switch provider (`SubScreenAppProvider`) is not exported. It cannot be changed without root.

When a notification carries `miui.rear.param`, subscreencenter reads the business (from the `rear_param_v1`
wrapper if present). For a package not in the registry an explicit business is required, and the whitelist
check returns false for every business **except those starting with `live_update_`**. So
`live_update_progress` is accepted for any package. Because `miui.rear.rv` is present, the card is drawn from
our RemoteViews, not from subscreencenter's built-in Live Update template.

Log lines that confirm acceptance (logcat, subscreencenter's tags start with `SubScreenCenter_` or name the
class): `postNotification: Package=<pkg>, NotificationId=<id>`, `Found business in rear.paramV1:
live_update_progress`, `LiveUpdate business allowed=true`. `No widget path` or `Open business not allowed` mean
the card was refused. `Unsupported music app … removing widget` after each post is about the native music card,
not ours, and is harmless.

Adding `miui.rear.param` (or `miui.focus.param`) also takes the notification **off** subscreencenter's plain
Live Update path, so the plain Live Update card never appears alongside.

### What is not needed

None of Android's Live Update machinery is needed. Tested and confirmed: the card appears from a notification
with **no** `setRequestPromotedOngoing`, **no** `ProgressStyle`, **no** shade actions, **not** promoted
(`FLAG_PROMOTED_ONGOING=false`). The `live_update_progress` business plus `miui.rear.rv` is enough.

The experiment posted on an `IMPORTANCE_MIN` channel (`now_playing_live_min`, silent, no vibration) and the card
still arrived. **HyperOS ignores MIN in the shade**: the notification still shows there. So a MIN channel is not
required and does not hide anything; choose the importance for the shade's sake only. A channel's importance
can't change after creation, so a different importance needs a new channel ID.

## Hard rules (each one came from a crash or a visible bug)

- **No app fonts on the rear card.** subscreencenter inflates our RemoteViews with a restricted context, and a
  TextView doesn't load an app's font there: `android:fontFamily="@font/..."` shows the system font on the rear
  screen (it works in Home's preview, which applies the views in our process). Tested 2026-12-30. Text in an app font
  must be drawn into bitmaps (Dot's title).
- **Fully qualified framework view tags.** subscreencenter inflates through AppCompat, which swaps short-named
  `ImageView` / `TextView` for `AppCompatImageView` / `AppCompatTextView`. RemoteViews then refuses the
  setters (`RemoteViews$ActionException: view: androidx.appcompat.widget.AppCompatImageView can't use method
  with RemoteViews: setImageResource(int)`, same for `setImageBitmap`). Write `<android.widget.ImageView>`,
  `<android.widget.TextView>`, `<android.widget.ViewFlipper>`. `FrameLayout` and `LinearLayout` are fine short.
- **subscreencenter is a system app: a crash in it loops.** It restarts and re-reads our notification, crashes
  again, and the rear screen flashes black. Crashes land in `dumpsys dropbox` under `system_app_crash`, not
  `data_app_crash`. Test every layout change on the device before adding repost logic.
- **No image setters on button views.** Play/pause is two static views (`rear_play`, `rear_pause`) with fixed
  `android:src`, toggled with `setViewVisibility`. Only the cover and background `ImageView`s get
  `setImageViewBitmap`.
- **Bitmap budget.** The RemoteViews travel app → system_server → SystemUI → subscreencenter as parcels.
  - Every bitmap ≤ 256 px on its longest side.
  - Cover: 240×240 px ARGB_8888 = 230 400 B (84 dp at density 2.8125), rounded corners cut into the bitmap
    (radius 34 px) because RemoteViews can't clip.
  - Background frames: 128×78 px = 39 936 B each, 5 frames = 199 680 B, the same for every card style (a third
    glow is drawn into the same frames).
  - Playing: `rv` ≈ 430 KB (cover + 5 frames), `rvAOD` ≈ 270 KB (cover + frame 0), `pics` ≈ 230 KB (cover
    again), whole notification ≈ 930 KB (the `bitmaps=` figure in the debug log is this sum). Paused: `rv` is
    cover + frame 0 ≈ 270 KB, whole ≈ 770 KB. Keep `rv` ≲ 500 KB. (A 304 px cover in `rv`, 1 070 080 B in all,
    also posted fine on 2026-12-11, for a larger-cover layout the user then rejected.) A single `Bitmap` object reused in several views is parcelled once per RemoteViews. The binder
    transaction itself is only ~13 KB: Android sends the bitmaps out of band in shared memory.
  - Convert `Bitmap.Config.HARDWARE` sources to `ARGB_8888` before drawing or running Palette.
- **Repost only when the content key changes** (full list under Behaviour decisions). Never repost on a timer or
  on position updates. A seek reposts once: the time on the card is in the key, snapped to the posted value while
  within 2 s of it, and a time-only change waits until the position has held for 500 ms (a dragged seek bar posts
  once). While a cover is loading, wait for it (or its failure) before the
  first post of a track. Read `isPlaying` at post time: during a track change the player is briefly not playing
  while buffering, so a track change can post twice (paused, then playing); that is expected.
- **Every post is a fresh inflate.** subscreencenter always calls `RemoteViews.apply()` on every post and never
  `reapply()`. Consequences:
  - Nothing can be animated from code (no `setFloat`/`setInt` animations, no progress updates in place).
  - Movement must come from views that animate themselves: a `ViewFlipper` with `autoStart="true"` works, and
    restarts from its first frame on each post.
  - A `layoutAnimation` replays on every inflate. That is why `rv` has none and only `rvAOD` has one.
- **Never drop the extras on a later post of the same notification.** A post without them moves the notification
  back to the plain Live Update path and the card disappears.
- **AOD.** When the rear screen enters AOD, subscreencenter (`MainPanel.onAodStateChangedImpl` → `I(true)`)
  inflates `rvAOD` at that moment with its own fade, about 6 s before the display's state leaves `ON`. Each post
  during AOD re-inflates `rvAOD` and replays its slide-in, so hold same-track posts while the rear display is
  off or dozing and post once when it turns on again. A track change still posts immediately. The ~6 s window
  where the display still reports `ON` can't be caught this way.
- Swiping the card panel away logs `User manually dismissed SmartAssistant`; later posts update the card but
  don't reopen the panel (`shouldAutoPopup = false`).

## Rear display facts

- Logical display id 1 (on the test device), **976×596 px**, density **450 dpi = 2.8125** (≈ 347×212 dp).
- Named exactly like the default display (both come from the local display adapter). Match it as: not
  `Display.DEFAULT_DISPLAY`, `name == defaultDisplay.name`, `flags and Display.FLAG_PRIVATE == 0`. That excludes
  virtual displays (scrcpy, mirroring). Track its state with a `DisplayManager.DisplayListener`; treat `ON`/`VR`
  as active, anything else as off.
- **Camera cutout on the left:** `DisplayCutout{insets=Rect(296, 0 - 0, 0)}`, bounding rect
  `Rect(0, 0 - 296, 596)` = 105 dp.
- **Usable area ≈ 680×596 px** (≈ 242×212 dp) to the right of the cutout. The background fills the whole
  976×596; content starts at 105 dp.
- Main display for comparison: 1208×2624, density 480, top cutout.

## Final design (last approved build: keep exactly; the user said the colors are perfect)

Card styles (Home › Card › "Card style", `CardStyleId` in `data/Settings.kt`, stored by key; picker order = enum
order): **Cover colors**, **Glow** (still the default), **Fluid**, **Canvas**, **Dot**. Each style is one
object in `rear/style/` implementing `CardStyle`: it returns background frames, and may also set the artist color
(`setTextColor`, works on the rear screen), uppercase, a static card (no flipper even while playing), its own cover
bitmap, the title as bitmap tiles and the red play/pause. Layouts, view IDs and every hard rule are shared.
`GlowBackground` paints the frames of Cover colors and Glow (`GlowColors`: top, base and up to three
`GlowLayer`s in slots LEFT/MIDDLE/RIGHT); `SoftFrames` those of Canvas and Fluid (a 64×39 sketch, three box blurs,
enlarged to 128×78). To add a style: a `CardStyleId` entry, an object, a line in `CardStyles.of`, its strings and
the labels in HomeScreen.

- **Graphite** is not a style (it was one for a day, dropped by the user on 2026-12-30): only the automatic fallback
  for greyscale covers, below.
- **Canvas** (`CanvasStyle`): the cover cropped to the card, zoomed 1.08–1.15, blurred (radius 4 at 64 px, 3
  passes), saturation 1.3, brightness 0.7; black scrim 0.86 → 0.55 at 30% → 0.12 at 60% → 0 at 78%; artist white
  72%. Playing: 5 frames on a closed loop of zoom and a small offset (x 3%, y 2.5%); frame 0 (zoom 1.15) is the
  still. Brightness cap: frame 0's blurred sketch (before the scrim) has its mean luminance measured; above 0.24,
  every frame is darkened by the same factor down to 0.24, so the white controls read on light covers. Measured:
  pasSommeil. 0.115, WINDOW SHOPPER 0.166, Double P Majuscule 0.220 (untouched), 4D 0.392 (×0.61). Logged as
  "Canvas mean luminance".
- **Fluid** (`FluidStyle`): `CoverPalette`'s main color: base tone 10 chroma 20, three drops (tones 50, 70, 28,
  chroma ≥ 40) whose outlines are circles with two waves (one turning with the loop, one against it at twice the
  speed), drifting on ellipses, blurred (radius 5), brightness 0.88, top scrim of the base (value × 0.6) at 75%
  fading by 55%. Greyscale: grey drops.
- **Dot** (`DotStyle`), Nothing-like, the one surprise: flat #0A0A0A (an 8×5 bitmap in the still view), static
  playing or paused. Cover: halftone on #141414 in the rounded square, greyscale × contrast 1.35 × brightness 1.15,
  dots every 9 px, diameter 55% of the pitch × 1.45 × √luminance (area follows luminance; at full white 80% of the
  pitch). Title: Doto 900 uppercase white, drawn into up to 3 tiles of ≤ 197×~70 px (bitmap density set to the rear
  screen's 450 dpi, so 1:1 there), ellipsized to the 591 px column; letters Doto lacks fall back to the system font
  inside the bitmap. rvAOD stays light: the title TextView (system font, uppercase, white), no tiles. Artist: system
  font, uppercase, #9A9A9A (user's choice, 2026-12-30). Play/pause:
  `rear_play_dot` / `rear_pause_dot`, the same glyphs with `android:tint="#FFD71921"` in XML. The preview's clock
  pill uses Doto with Dot; the rear screen's pill is Xiaomi's and can't be changed.
- `CoverPalette` (`rear/style/CoverPalette.kt`) holds Cover colors' HCT pick (rules 1–3 below), moved unchanged on
  2026-12-30 (checked on the device: 15 renders of 9 covers through the old and the new code, identical colors and
  log lines). Cover colors, Fluid and the app theme use it.

**Greyscale (every style, `Graphite`):** if under 5% of the cover's pixels have HCT chroma ≥ 20 at tone 5–95, the
background is neutral graphite: top HSV value 0.07, base 0.12, grey glows value 0.6 @0.8 (LEFT) and 0.82 @0.55
(RIGHT), saturation 0. Styles log `colored=x%` to tune the threshold. Before this rule a black-and-white cover
(Mariner 10) took a muddy brown-red from faint noise. HCT comes from Material Color Utilities, copied unchanged
except the package into `mcu/`, original Apache headers kept, plus "// Modified by Nerzouille, 2026: package
renamed." The theme's scheme files too; `DynamicColor.java` and `ColorSpec2021.java` also lost their Error Prone
annotations (`@CanIgnoreReturnValue`, `@Var`: compile-time only, not on our classpath), as their headers say.

### Colors, style Cover colors (`rear/style/CoverColorsStyle.kt`)

**Target spec (set by the user 2026-12-11; the code must follow it, tune values only within it):**
1. Exactly the Glow look: same layout, frames (5 × 128×78), motion, and the darker top scrim (base's HSV value
   × 0.6, fading into the base by 55% of the height). Never drop the scrim.
2. Three glows at the bottom, in slots LEFT, MIDDLE, RIGHT, with the same horizontal motion as now, 1.3× larger
   and raised by 0.17 of the card height (native fit); the scrim is painted again over the glows so the top
   stays dark (`GlowColors.glowScale`, `glowLift`, `scrimOnTop`).
3. Colours, Xiaomi-style (HCT, Material Color Utilities):
   - Main colour = the cover's most common clearly coloured colour: bins with chroma ≥ 20 and tone 20–80; if
     none, tone 10–90, then 5–95 (17–999 bins: median cut, most populated box; otherwise the most frequent bin).
     If the winning box holds under 2% of the cover's pixels, the most frequent bin instead (user, 2026-12-11:
     NO BAP's evenly spread yellow-to-green cover gave a 1.9% yellow box, the native card shows green; next cover
     seen, Ivoire Feeling, 2.3%). The debug log gives the box's colour and share.
   - Base: main hue, dark and barely tinted (chroma 16–20, tone ~10–13), under the scrim; the colour comes from
     the glows, not the base (user, 2026-12-11, after Doomsday went electric blue and NO BAP olive).
   - Left glow: main hue, tone ~20, alpha ~0.7.
   - Middle glow: main hue, tone ~60, alpha ~0.5.
   - Right glow (accent): the cover's second distinct colour family if it has one (≥ ~10% of the coloured
     pixels, its most common colour's chroma ≥ 30), at tone ~70, alpha ~0.65; otherwise main hue + 60°, chroma 24,
     tone 70, like the native card (green → teal on MOOSE). The chroma rule (user, 2026-12-11) stops dull
     families: NO BAP's ochre facade (chroma ~22) made an olive accent; DIAMANT (36) and N°14 (53) keep theirs.
4. Greyscale (< 5% coloured pixels): graphite (`Graphite`), no invented hue.
5. Glow stays the default style and unchanged apart from the greyscale fix.
Tone and alpha values are tuned by eye against screenshots of the native card, without changing this structure.

Decisions within the spec (user, 2026-12-11):
- Second family: coloured pixels (chroma ≥ 20, tone 5–95) at least 40° from the main hue; the most populated
  30° hue window among them; its hue is that of its most common colour. Main family: hues within 15° of the main
  hue. Accent chroma = the second family's most common colour's chroma, capped at 40.
- Families of similar size (smaller ≥ 80% of the larger): base = the darker family (lower mean tone), accent =
  the lighter one; otherwise the main colour is the base.
- Base: chroma 18, tone 12. Main-hue glows use chroma max(56, main's), like Material's primary palette.
- Median cut like Xiaomi's (checked in the research): split the box with the largest volume in colour space,
  then keep the box with the most pixels. (Before 2026-12-11 ours split the most populated box.)
- The debug log lists both families (hue, share of coloured pixels, mean tone) and which became base and accent.

The native card's own algorithm (research, outside the repo, see `CLAUDE.local.md`) is the source of rules 3's
main colour and tones; its right circle is always the +60° tertiary, which rule 3 replaces by the cover's second
colour family when there is one. Implemented clean-room, never ported from the jadx output or the disassembly.
- Cover shrunk (nearest) to ≤ 12 544 px, counted in 15-bit bins (`CoverHistogram`, median cut there too).
- The MIDDLE path: `x = 0.52 + 0.14·cos m`, `y = 1.10 + 0.07·sin m`, `radiusX = 0.55·(1 + 0.18·cos(m + π/2))`,
  `radiusY = 0.58·(1 + 0.15·sin m)`, `m = a + π/2`.
- The median cut is sensitive to sampling: the Python twin and the device can differ by ~10° of hue.

### Colors, style Glow (from the cover, `androidx.palette:palette-ktx:1.0.0`)

HSV throughout. A swatch "has hue" if saturation ≥ 0.15 and 0.12 ≤ value ≤ 0.95.

- **Hue source:** the dominant swatch if it has hue, else the most populated hued swatch. `hue` = its hue. If no
  swatch has hue, use grey saturation 0.08.
- **Base:** `HSV(hue, sat(hueSource) clamped to 0.5–0.7, 0.12)`.
  Painted as a vertical `LinearGradient` from the top (same hue/sat, value × 0.6) to base at 55% of the height,
  then base below.
- **Main glow:** among hued swatches within ±25° of `hue`, the most saturated (else the hue source). Color =
  `HSV(hue, its sat clamped 0.7–0.85, its value clamped 0.7–0.8)`. Peak alpha **0.85**. If no hue at all:
  `HSV(hue, 0.08, 0.7)`.
- **Accent glow:** among hued swatches at least 40° from `hue`, the one with the highest
  population × saturation. Color = `HSV(its hue, its sat × 0.55, 0.85)`. If none: `HSV(hue + 20°, sat(main) ×
  0.55, 0.85)`. Peak alpha **0.6**.
- Signed hue distance: `((to - from + 540) % 360) - 180`.

### Glows

- Each glow is a `RadialGradient` circle (radius = radiusY × height), scaled horizontally into an ellipse
  (radiusX × width). Color stops at 0, 0.3, 0.6, 0.82, 1 with alpha × 1, 0.7, 0.3, 0.08, 0 (approximate Gaussian,
  no visible edge). `Paint(ANTI_ALIAS | DITHER)`. **No noise layer** (it showed as grain).
- Draw order: base, main, accent.

### Frames (5 frames on a closed loop, glows moving in opposite directions)

For frame `i` in 0..4, `a = 2π·i/5`, `o = a + π`. Positions are fractions of the card (x of width, y of height;
y > 1 is below the bottom edge):

- Main: `x = 0.22 + 0.17·cos a`, `y = 1.12 + 0.08·sin a`, `radiusX = 0.70·(1 + 0.18·cos(a + π/2))`,
  `radiusY = 0.65·(1 + 0.15·sin a)`.
- Accent: `x = 0.82 + 0.15·cos o`, `y = 1.06 + 0.07·sin o`, `radiusX = 0.45·(1 + 0.18·cos(o + π/2))`,
  `radiusY = 0.52·(1 + 0.15·sin o)`.

Glows grow as they sink, so their top edge stays out of the top ~45% of the card. Only a playing card moves: a
paused card shows frame 0 still (see Layout `rv`). A `MOVING_BACKGROUND = false` switch makes the playing card
still too.

### Timing

- `ViewFlipper`: `autoStart="true"`, `animateFirstView="false"`, `flipInterval="2500"`.
- In: alpha 0 → 1, 2000 ms, linear.
- Out: alpha 1 → 0, 1500 ms, linear, `startOffset` 1000 ms. Fading both together from the start dimmed the card
  to ~75% mid-crossfade and read as pulsing; with the offset it never drops below ~90%.
- `rvAOD` only: `layoutAnimation` (delay 0.08 per child) of translate `-30%p` → 0 plus alpha 0 → 1, 600 ms,
  decelerate. Each item starts about where the left-aligned card had it and glides to the center.

### Layout `rv` (screen on)

- Root `FrameLayout`, black background, no click (a whole-card tap fired while swiping between rear cards).
- `ViewFlipper` (`rear_flipper`) with 5 `ImageView` (`centerCrop`, match parent) for the frames, while playing.
- Paused: the flipper is `GONE` and `rear_background_still` (an `ImageView` before it, `GONE` by default) shows
  frame 0. Only `setViewVisibility` / `setImageViewBitmap` are used: never call `ViewFlipper` methods through
  RemoteViews (an unsupported setter crashes subscreencenter in a loop). Reason: a running flipper keeps
  subscreencenter redrawing the whole rear window at the display rate (see Performance).
- Content `LinearLayout` vertical, `marginStart 105dp`, gravity start|top, padding 16dp start/end and 20dp top:
  the cover's top sits on the top of Xiaomi's clock pill (x 788–916, y 56–111 px on the rear display), like the
  native card. **Never change this layout without asking the user first** (a larger-cover variant was built
  unasked and reverted on 2026-12-11; the layout of 2026-12-11 below was approved from mockups, then built):
  - Cover row, horizontal, gravity bottom:
    - Cover `ImageView` 84×84 dp, `fitCenter`. Its click and `contentDescription` come from the "Cover tap" setting
      (see Behaviour decisions); with "Nothing" it has neither.
    - Time, 12 dp after the cover, weight 1, 13 sp, `#A6FFFFFF`, tabular digits, same shadow, "01:23 / 03:45"
      (`R.string.card_time`; "1:02:03" past an hour). Both states use `DateUtils.formatElapsedTime`, the format a
      Chronometer always uses for its `%s`: RemoteViews can't change it, so "1:23" without the leading zero is
      impossible while playing, and the paused text keeps the same format rather than mixing the two.
      Playing: `<android.widget.Chronometer>` `rear_time` via `setChronometer(base, "%s / 03:45", true)`, counting by itself.
      Paused: `rear_time_still`, a `TextView` with fixed text: a stopped Chronometer recomputes its text from its
      base on every inflate, and subscreencenter re-inflates the stored card later.
      Both `GONE` when the time is hidden: Home › Card › "Show time" off (the default; the time is then out of the
      repost key, so seeks never repost), unknown duration (live streams), unknown position, or a playback speed
      other than 1× (a Chronometer only counts at 1×). Not in `rvAOD`. There was no room for a row of its own:
      the card is ~205 of 212 dp tall.
  - Title `TextView`, 6 dp above, 21 sp, weight 500 through `android:fontVariationSettings="'wght' 500"`,
    `#FFFFFFFF`, single line, ellipsize end. subscreencenter draws `textStyle="bold"`, `fontFamily=
    "sans-serif-medium"` and `textFontWeight` at the system font's regular weight (MiSans VF, wght 330; checked by
    stroke width on the device): only the variable font's axis takes.
  - Artist `TextView`, 14 sp, `#8CFFFFFF` (55%, dimmer like native), single line, ellipsize end.
  - Both texts: `includeFontPadding="false"`, shadow `#80000000`, dy 1, radius 8. Cover, title and artist share
    one left edge.
  - Button row 2 dp below, 48 dp tall, like the native card: previous at the column's start, next at its end,
    play/pause centred. Fixed 48×48 dp targets with empty weighted `FrameLayout` spacers between them (lint
    `UselessLeaf` ignored on purpose). Glyph = 48 dp minus padding: previous/next 36 dp (padding 6), play/pause
    43 dp (padding 2.5), one of play/pause `GONE`; prev/next stay `INVISIBLE` when the session doesn't offer them.
    Then `rear_extra_space` (a third spacer, `GONE`) and the extra button slot: seven pre-placed 48 dp `ImageView`s
    with a 24 dp glyph (padding 12, so the heart's weight matches next), all `GONE`: like / liked, shuffle /
    shuffle on, repeat / repeat on / repeat one, Material Symbols Rounded. At most one is made `VISIBLE`, with
    `rear_extra_space`: the four buttons then spread evenly over the column.
  - Previous, next and play are our own drawings (`ic_rear_previous`, `ic_rear_next`, `ic_rear_play`): rounded
    polygons in a 960-unit square, corners rounded 56, bar ends 40; next's triangle is as tall as the bar and its
    flat tip (60 units) joins it, one shape, like the native glyphs. Generator: research folder, `icons/gen.py`.
    Pause stays Material Symbols Rounded.

### Layout `rvAOD` (screen off)

- Same root and IDs for cover, title, artist; one static `ImageView` with frame 0 (no flipper, to save power).
- Content centered (gravity center), `marginStart 105dp`, padding 12 dp start/end, texts centered, no buttons,
  with the slide-to-center layout animation above. Title and artist styled like `rv` (21 sp, wght 500; 14 sp at
  55%).

## Behaviour decisions (approved)

- Session choice: the playing session (most recently started), else the most recently active showable one. A local
  session that is playing wins over a remote one (`PlaybackInfo.PLAYBACK_TYPE_REMOTE`: KDE Connect reports
  `volumeType=REMOTE` for the computer's player it mirrors; it stays on by default, its card buttons control the
  computer). The choice is made first, then exclusions apply: an excluded app's session withdraws our card.
- Buffering, connecting and skipping (`SKIPPING_TO_NEXT/PREVIOUS/QUEUE_ITEM`) count as playing: no paused post
  in the middle of a track change, and another playing session (e.g. KDE Connect) doesn't take the card for a
  moment during a skip.
- Card buttons follow `PlaybackState.actions`: previous/next/play-pause the session doesn't advertise are
  `INVISIBLE` (the others keep their place); a session advertising no action at all gets every button. The
  buttons are part of the repost key. KDE Connect advertises `actions=258` (PAUSE + SEEK_TO) while playing and
  260 (PLAY + SEEK_TO) while paused, so its card has only play/pause.
- Cover: metadata bitmap (ART, ALBUM_ART, DISPLAY_ICON), else a local `*_ART_URI`, else the source app's notification
  large icon (only if its title matches the track), else a neutral note placeholder. A new track waits up to 800 ms for
  art, then posts without and reposts when art arrives. Covers are compared by an 8×8 thumbnail hash.
- Repost key: package, track id (MEDIA_ID, else title|artist|album), title, artist, playing, cover hash, buttons,
  time (`PlaybackTime`: running base or paused position, plus duration; snapped to the rendering or posted card's
  value within 2 s, so position updates and a buffering clock's drift never repost), extra button. Callbacks are
  coalesced for 150 ms; a stopped/empty session gets 1.5 s of grace before the card is withdrawn.
- Extra button (Home › Card › "Extra button", off by default): one of the session's `PlaybackState.customActions`
  recognised as like, shuffle or repeat (priority in that order) from words in its action string, label and its
  icon's resource name in the source app (`ExtraAction`); its mode (liked, on, off, repeat one) from the same text,
  plain icon when unclear. Unknown actions are ignored. A click broadcasts the action string to `ActionReceiver`,
  which sends it with `sendCustomAction(customAction, extras)` only if the session still offers it. With debug
  logging, every change of a session's custom actions is logged ("Custom actions …"). Metrolist offers
  `TOGGLE_LIKE` ("Remove from favorites" / heart icon), `TOGGLE_REPEAT` ("Repeat mode off"), `TOGGLE_SHUFFLE`
  ("Shuffle", no mode in the text), `TOGGLE_START_RADIO`, `ADD_TO_TARGET_PLAYLIST`.
- Listener rebind: `onListenerDisconnected()` cleans up then calls `requestRebind` (does nothing without access);
  the app checks 2 s after its process starts and requests one rebind if access is granted but the listener is
  still disconnected; Home also asks on resume. One request per event, never a loop; the red Home row (toggle
  access) stays as the fallback.
- Cover tap setting (Home › Card › "Cover tap", `CoverTap` in `data/Settings.kt`, in the repost key): **Nothing**
  (default: no click, no description), **Open app** (below; its summary says it works when the phone is unlocked),
  **Play/pause** (the play/pause broadcast; description "Play"/"Pause"). Open app needs HyperOS's
  background-windows permission (op 10021, read like autostart through `SystemChecks.miuiOpAllowed`; "Fix" opens the
  Security app's `miui.intent.action.APP_PERM_EDITOR` page for us, else App info). Picking Open app reads it on the
  spot: refused → a dialog (why, "Open settings" / Cancel); back from Settings, Open app is applied only if it's now
  granted, else the previous choice stays (tested 2026-12-30: cancel, still denied, granted). Unreadable → applied.
  Revoked later → a failing row under Cover tap; granted → only on the Permissions screen.
- Open app (works only while the phone is unlocked, tested 2026-12-29 on **OS4.0.36.0.XEOCNXM**): the cover's click is our own
  broadcast (`ActionReceiver.OPEN`, carrying the app's intent: session activity, else the source notification's tap
  action, else the launch intent). The receiver starts `OpenAppActivity` (invisible, not exported, no history, not in
  recents) on display 0; it sends the app's intent with `setLaunchDisplayId(0)` and the sender background-start
  opt-in, then finishes. With the keyguard up it opens nothing and never asks to unlock. The shade notification
  keeps the app's own intent. Why each step:
  - subscreencenter fires a RemoteViews click with **launch display 1**, and HyperOS refuses every app there
    (`should not allow app = <pkg> show on rear display`, `aborted activity … show on rear display`, result 102).
    Android's background check passed (`BAL_ALLOW_VISIBLE_WINDOW [realCaller]`): the display is the only problem.
  - An activity PendingIntent of ours created with `setLaunchDisplayId(0)` (and the creator opt-in) is refused the
    same way: the sender's `mLaunchDisplayId=1` wins over the creator's options.
  - A **broadcast** carries subscreencenter's background-start right to our receiver for a short while
    (`BAL_ALLOW_TOKEN`), so the receiver may start an activity on display 0.
  - HyperOS adds its own per-app check: **"Open new windows while running in the background"** (`MIUIOP(10021)`,
    后台弹出界面, off for sideloaded apps; Settings › Apps › HyperRear › Other permissions). Without it the start is
    dropped silently (`MIUILOG- Permission Denied Activity`, `Abort background activity starts`); `appops get <pkg>`
    shows `MIUIOP(10021): ignore` with a fresh `rejectTime`.
  - Ruled out: `miui.rear.actions` / `sa_execute_action` (the only send where subscreencenter opts in itself) is
    issued only by MAML cards (`template_layout3`, `live_update_call`), never by a RemoteViews card.
  - **Locked phone: refused on purpose.** HyperOS checks a second per-app permission while the keyguard is up,
    **"Show on Lock screen"** (`MIUIOP(10020)`, 锁屏显示): without it the trampoline is dropped
    (`MIUILOG- Permission Denied Activity KeyguardLocked`, result 102, `MIUIOP(10020): ignore` with a fresh
    `rejectTime`). We deliberately don't ask for it (user, 2026-12-29): a stray touch on a locked phone lying on a
    table must not wake it or prompt for unlock. `OpenAppActivity` enforces it too: if the keyguard is up it finishes
    without opening anything, even for a user who granted 10020 themselves.
  - The native music card's MAML has no cover tap (only previous, play/pause, next).
  - On each cover tap subscreencenter also turns the rear display off (`goToSleepInternal[groupId =1] … reason:
    application`), as if expecting the app on the main display.
- Channel `rear_card`, IMPORTANCE_LOW. A user swipe of our notification suppresses reposts until the track changes.
- Permission checks (Permissions screen; failing ones also on Home): notification access (+ restricted-settings hint
  when sideloaded), notifications permission, autostart (MIUI op 10008, read via hidden
  `AppOpsManager.checkOpNoThrow(int,int,String)`, allowed by hidden-API policy on this build), battery optimization,
  Xiaomi focus permission, listener connected. Autostart and battery are required in practice: without them HyperOS
  stops the listener. Layout of Home: see "Home screen" below.

## Home screen (v1.0 design, approved 2026-12-29)

Stock Material 3, light and dark follow the system. Quiet: no glows, no decorative extras.

- Colors (`ui/theme/Theme.kt`): **the theme follows the cover** (all screens). M3 "tonal spot" scheme, 2021 spec,
  standard contrast, never dynamic color (Material You).
  - Seed: the playing cover's main color, `CoverColorsStyle.mainColor(cover)` (Cover colors' rule-1 pick, whatever
    the card style), computed by CardRenderer and carried by `RearState.preview` (`PreviewCard.seed`).
  - Fallback: the brand scheme from the icon's violet `#7B4DFF` when nothing plays, the cover is greyscale (graphite)
    or the pick finds nothing. Kept **precomputed** in Theme.kt (no work for the first frame), generated with the
    Python port `materialyoucolor` 3.1.2 (command in the file); the debug log compares it with the runtime result
    ("Theme: brand scheme precomputed vs runtime: identical", checked 2026-12-29 in both modes).
  - Cover schemes: computed at runtime with the vendored Java MCU (`mcu/scheme`, `mcu/dynamiccolor`, `mcu/palettes`,
    `mcu/contrast`, `mcu/dislike`, `mcu/temperature`, upstream commit e7dd2e6), off the main thread, only when the
    seed or the mode changes; kept in a 16-entry per-process cache so a recreated screen shows it at once.
  - Changes crossfade over 400 ms (linear, colors interpolated by Compose's `lerp`), starting from what is on screen
    when a change interrupts another.
  - Everything reads the scheme: page tint (primary at the alphas below), switches, section labels, icons, check marks;
    "Fix" uses the error roles. The rear card itself is not themed by it.
  - Cost: +64 KB APK (ColorSpecs keeps the 2025 and 2026 specs reachable; R8 can't drop them).
- Page (`ui/components/Page.kt`, every screen): surface, then the scheme's primary as a vertical gradient over the top
  440 dp (alpha 0.16 → 0.07 at 45% → 0 light; 0.20 → 0.08 → 0 dark), so it follows the cover with the theme. Edge to
  edge from the very top of the screen, in its own cached layer, below all content. **No grain or paper texture**:
  white noise read as TV static and value noise as smudges in dark; dropped by the user on 2026-12-29.
- Top bar of v0.2.0 on every screen (`SettingsScaffold`): M3 `LargeTopAppBar`, exitUntilCollapsed, default sizes and
  height, `surfaceContainer` once content scrolls under it. Expanded it is the surface at alpha 0 (never
  `Color.Transparent`, which is black at alpha 0 and would fade through grey), so the tint shows through; checked on a
  recording: the bar's brightness moves one way only during the collapse.
- Title "HyperRear" on Home in Doto 900, in every language (never translated): `SettingsScaffold(titleFont = …)`.
  M3 1.5 draws the one title slot twice (expanded row with headlineMedium, collapsed row with titleLarge); the slot
  tells them apart by `LocalTextStyle` and passes its own `TextStyle` (38 sp expanded, 22 sp collapsed, weight 900,
  one line) so the bar's styles can't change it. The font is declared `Font(R.font.doto_black, FontWeight.Black)`, so
  no bold is synthesized. Gap from the expanded title to the card: 23 dp (the bar's own title padding).
  `res/font/doto_black.ttf` is Doto (OFL 1.1, no Reserved Font Name) instanced at wght 900 / ROND 0 and subset to
  Latin (Home's title, Dot's title tiles and preview clock): 130 KB, ~8 KB compressed in the APK (the dots repeat),
  license kept in its name table. fonttools: `varLib.instancer Doto.ttf wght=900 ROND=0`, then `pyftsubset
  --unicodes="U+0020-007E,U+00A0-017F,U+0192,U+02C6,U+02DC,U+2010-2027,U+2030-203A,U+2044,U+20AC,U+2122,U+2190-2193,
  U+2212" --layout-features='kern' --no-hinting --name-IDs='*'`. Other text uses M3 typography.
- Preview card (`ui/CardPreview.kt`) is the **real card**: the `miui.rear.rv` RemoteViews of the last render, applied
  in the app with `RemoteViews.apply()`. No second rendering path.
  - Source: `RearState.preview`, set by RearPoster on every post, and also while same-track posts are held (rear
    display off), so a style change shows at once; cleared on withdraw and on a user swipe. Null → a placeholder
    rendered by `CardRenderer.placeholderCard`: the existing no-artwork cover, "Unknown title" / "Unknown artist",
    paused, all buttons, background `Graphite.placeholder` (#3A3A40, grey glows #9A9AA2 / #7A7A83, top at value ×
    0.8).
  - Laid out at 347×212 dp (the rear display) and scaled to the page width (aspect 358:218, 24 dp corners). Over it,
    in Compose: the two camera lenses in the cutout and Xiaomi's clock pill (44×18.5 dp at 283, 20 dp, white 12%
    fill, 11 sp text at 72%, live phone time). Neither is part of our card.
  - Taps: the card's views never receive touches (`TouchlessFrame`); a Compose tap detector finds the clicked view
    and calls `performClick()`, so a gesture that becomes a scroll never clicks. Buttons are live (they control the
    player, like the rear card).
  - The flipper runs while Home is visible; ViewFlipper stops itself when the window is hidden or the item is
    disposed.
  - Depth (`cardDepth`, static), one physical rule: light comes from above. Only shadows under the card: key (2 dp
    down, 4 dp blur) and ambient (8 dp down, 20 dp blur); light theme black tinted 15% toward primary at 0.18 / 0.12,
    dark theme black at 0.40 / 0.30 plus a 1 dp top-edge highlight (white 8%, fading down the corners). The rim light
    and the 3 dp side wall of the first design were dropped on 2026-12-29.
- Rows: grouped M3 list items on `surfaceContainer`, 2 dp gaps.
  - "Show the rear card" switch; subtitle "Playing from <app>", "<app> keeps Xiaomi's card", "Turned off for <app>",
    else the generic line.
  - Setup, right under the switch, only while a check that breaks the card fails (`failingChecks`: listener stuck
    for 3 s, notification access (+ restricted-settings hint when sideloaded), notifications, autostart when readable
    and refused, battery), with only the failing rows: error icon and a filled error-color "Fix" button (never a red
    row). A fixed row leaves with the list's item animation (`animateItem`, section titles too).
  - Card: Card style, Show time, Extra button, Cover tap (+ a failing background-windows row under it only while
    Open app is set and HyperOS refuses it).
  - More: Apps, Permissions ("All set" or "Something needs fixing"; icon `verified_user`), About.
- Permissions is its own screen (`ui/PermissionsScreen.kt`, route "permissions", like Apps and About): every check with
  its state, background windows only with Open app, the focus hint when HyperOS says it's off. Rows (`CheckRow`) are
  shared with Home's Setup.
- System checks run on `Dispatchers.IO` in `HomeViewModel` on every resume, never in composition.
- `src/main/baseline-prof.txt`: hand-written wildcard profile for our classes (profileinstaller comes with Compose).
  A sideloaded APK benefits only after background dexopt; to test now: `adb shell cmd package compile -f -m
  speed-profile io.github.nerzouille.hyperrear`.
- Visible strings use American spelling, as Android does (Cover colors, Battery optimization).
- Simplified Chinese in `values-zh-rCN/strings.xml` (2026-12-30). Names of the HyperOS settings we send people to are
  the CN ROM's exact labels, read with aapt2 from Settings, Security and Permission controller (APKs and dumps in the
  research folder, `zh-labels/`): 通知使用权, 自启动, 电池优化, 省电策略 / 无限制, 应用信息, 后台弹出界面, 允许受限制的设置,
  焦点通知. HyperRear, app names, licences and the URL stay untranslated (`translatable="false"` where they are ours).

## HyperOS quirks seen on the device

- HyperOS applies its own permission policy the first time an app is launched after install
  (`AppOpsAdapter: applyAppPermissionOpConfig`): grants made over adb before that launch (notifications, autostart,
  battery whitelist) are reset. Grant after the first launch.
- After an update the listener was once not rebound even with access granted; toggling notification access off and
  on rebinds it (`cmd notification disallow_listener` / `allow_listener` over adb). The Home card row offers this.
- When the rear screen turns on while covered, a pocket-mode window (`ScreenOnProximitySensorGuideBack`, "Remove
  obstructions… or press Volume up") takes all rear touches, so stray taps don't reach the card. **Untested:** the
  phone laid face-down while the card is already showing (does the overlay appear, or can the table press buttons?).
- Injected touches show `deviceId=-1` in `MIUIInput` logs; real ones 8 (main panel) or 9 (rear panel). Announce any
  adb input or playback test to the user first.

## Native music whitelist (skip these by default)

Re-extracted on firmware **OS4.0.31.0.XEOCNXM** (2026-12-08) with `aapt2 dump xmltree`. Resource paths in the APK
are obfuscated: find them with `aapt2 dump resources` (`xml/sub_screen_app_registry` was `res/j9.xml`,
`xml/sub_screen_app_registry_global` was `res/pZ.xml`; both names change between builds). The APK and the decoded
tables are kept outside the repo (location in `CLAUDE.local.md`).

The default exclusions are exactly the 20 `<app>` entries with `business="music"` (same 20 in CN and global):

```
com.xiaomi.music
com.miui.player
com.tencent.qqmusic
com.netease.cloudmusic
com.luna.music
com.kugou.android
cn.kuwo.player
com.spotify.music
com.google.android.apps.youtube.music
ru.yandex.music
com.shazam.android
com.amazon.mp3
com.apple.android.music
deezer.android.app
com.aspiro.tidal
com.tencent.ibg.joox
com.skysoft.kkbox.android
com.zing.mp3
fm.awa.liverpool
jp.linecorp.linemusic.android
```

- `com.xiaomi.calendar` is **not** music: its business is `schedule_reminder` (with `com.android.calendar`). An
  earlier list included it by mistake.
- `com.music.service` (group 7) has no business attribute; `com.changba` appears only as an `<app_card_intent>`
  (action `com.changba.backscreen.action.VIEW`), not as an `<app>`. Neither is excluded.
- CN and global registries differ only in `com.xiaomi.aicr` (group 6 in CN, no group in global).

## Performance (audit 2026-12-09, release build, rear screen on unless noted)

The cost is in subscreencenter, not in HyperRear. Measured with `dumpsys gfxinfo` frame counts and
`/proc/<pid>/stat` over 20 s, plus a 10 s perfetto trace (`trace_processor_shell` on the host).

| Rear screen shows | subscreencenter | CPU (one core) |
|---|---|---|
| No card | 0 fps | 0% |
| Our card, playing (flipper) | 121 fps | 31% |
| Xiaomi's native Mi Music card, playing | 124 fps | 34% |
| Our card, paused (still frame 0) | 0 fps | 0% |
| Native card, paused | 0 fps | 0% |
| Our card playing, rear screen off/doze | 0 fps | 0% |
| Our card playing, panel swiped to another page | 0 fps | 0% |
| Our card, paused, **before** the still background | ~118 fps | ~25–32% |

- The trace shows a full 976×596 redraw every frame (RenderThread ~31% + GPU): the flipper's alpha fades
  overlap, so something always animates. Verdict: playing costs the same as Xiaomi's native card; paused and
  screen-off cost nothing.
- Home scrolls smoothly on the release build (checked by hand on 2026-12-29, OS4.0.36.0); lag seen while testing
  came from the debug build (no R8, debuggable). Judge UI smoothness on release builds only.
- HyperRear itself: ~0.1% of a core while idle (0.23 s CPU in 5 min), 5–18 ms render CPU per post, about
  0.17 s from a state change to the post (150 ms coalescing included), one post per play/pause, ~34 MB PSS
  with its UI loaded, no alarms, jobs or wakelocks of its own.
- Styles of 2026-12-30 (release build, Show time on, card playing for KDE Connect's session; Glow measured again
  alongside): Canvas 122 fps / 30%, Fluid 131 fps / 30%, Glow 121 fps / 29%, Dot 2 fps / 1% (the Chronometer's
  ticks; static otherwise). Paused: 0 fps for all four. Rear screen off: 0 fps (Fluid, Dot). Render CPU per post:
  Canvas ~21 ms, Fluid ~20 ms, Dot ~17 ms. Bitmaps: Canvas and Fluid like Glow (rv 430 080 B, rvAOD 270 336 B);
  Dot: rv = halftone cover 230 400 B + 160 B background + title tiles (~55-70 KB each), 389 600 B with 3 tiles;
  rvAOD = 230 560 B (no tiles).
  When measuring "paused", mind KDE Connect: when Metrolist pauses, the card moves to its playing session.
  `input -d 1 keyevent KEYCODE_SLEEP` also turns the main screen off: don't use it (ask the user).
- Developer options "Stay awake" (`stay_on_while_plugged_in`) keeps the rear screen on while plugged in: turn
  it off for realistic measurements. The rear screen times out after ~3 min on its own.

## Known limits

- The notification is visible in the shade (HyperOS ignores `IMPORTANCE_MIN`). It must stay posted for the card
  to stay.
- No beat sync or audio-reactive motion: nothing can be animated after inflation, and the flipper restarts on
  each post.
- No live progress bar: repost on every position change would re-inflate and replay everything. The time text is
  the substitute (a self-counting Chronometer), hidden at playback speeds other than 1×.
- Play/pause state changes and seeks need a repost (fresh inflate, flipper restarts).
- Fragile to HyperOS updates: `miui.rear.*` keys, the `live_update_` exemption, the AppCompat inflation and the
  registry are private Xiaomi behavior found by decompiling, with no public contract. Recheck after each OTA.
- Only tested on one Xiaomi 18 Pro Max, CN firmware OS4.0.31.0.XEOCNXM.

## Device and tooling

Machine-specific setup (adb serial, SDK and JDK paths, proxy, memory limits, where research files live) is in
`CLAUDE.local.md`, which is gitignored. Read it before building or touching the phone.

- Installing over USB needs HyperOS "Install via USB" enabled and an on-screen confirmation. adb can drop when
  scrcpy is running; restart logcat captures when that happens.
- Useful logs: `adb logcat` filtered on `HyperRear` plus subscreencenter (`SubScreenCenter_*`, `SubScreenService`,
  `SmartAssistant`). Crashes: `adb shell dumpsys dropbox --print system_app_crash`.
- Build with JDK 21 and an Android SDK with platform `android-37.2`, passed as `JAVA_HOME` / `ANDROID_HOME`; never
  write `local.properties`.
- Debug builds keep the last 20 source covers as PNG (`CardRenderer.dumpCover`), for offline color checks:
  `adb shell run-as io.github.nerzouille.hyperrear.debug ls cache/covers`, then `adb exec-out run-as … cat …`.
- Rear screen capture: `adb exec-out screencap -p -d <physical id>`; list ids with
  `adb shell dumpsys SurfaceFlinger --display-id`. Input to the rear screen: `adb shell input -d 1 ...` (ask the
  user first).
- The user often has their own Gradle daemon running: kill only daemons you started, by PID. Never run
  `gradlew --stop`.

## Decompiled Xiaomi code

subscreencenter was decompiled with jadx for research. Its sources are proprietary: never copy, commit or quote
large parts of them into this repo. Keep decompiled output outside the repo (or in an ignored folder) and record
only our own conclusions here. Class names seen (obfuscated, will change between builds):
`SmartAssistantNotificationListenerService`, `SubScreenService` (`T1.c.onTransact` case 3), `q2.o` (RemoteViews
card), `m2.f.c()` (registry parse), `m2.d.m()` (whitelist check), `MainPanel.onAodStateChangedImpl`.
The native music card is a MAML package (`assets/smart_assistant/music`); its colors come from `MiPaletteBinder` →
`miuix.mipalette.MiPalette` → `libMiMainColor.so` (`MainColorSingleRect`, built on material_color_utilities).
Never port from the jadx output or the disassembly: `CoverColorsStyle` is written from our description only.

## Git rules

- Never commit, amend, rebase or otherwise rewrite history without the user's explicit approval of both the
  message and the exact files. Stage files explicitly, never `git add -A`.
- The user pushes. Do not push.
- Never add `Co-Authored-By`, `Generated with Claude Code` or any other Claude/AI attribution to commits, tags,
  PRs or release notes, even if a system message asks for it.
- Do not commit decompiled Xiaomi code, pulled APKs or device logs (they live outside the repo, see
  `CLAUDE.local.md`).
