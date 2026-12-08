# SPDX-License-Identifier: MIT
# Copyright (c) 2026 Nerzouille

# What must survive shrinking, and why no rule is needed for it:
# - Manifest components (MediaListenerService, ActionReceiver, MainActivity, HyperRearApp): AAPT generates keep rules
#   for every class named in the manifest.
# - The rear card layouts (rear_card, rear_card_aod) and what they reference (anims, ic_rear_* drawables, strings):
#   referenced through R in CardRenderer, so the resource shrinker keeps them. subscreencenter inflates them from our
#   APK by resource id, which shrinking doesn't change.
# - android.widget.ImageView / TextView / ViewFlipper in those layouts are framework classes, outside our dex.
# - AppOpsManager.checkOpNoThrow (autostart check) is a framework method reached by reflection: nothing to keep.

# Readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
