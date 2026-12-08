// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.data

/**
 * Apps Xiaomi's rear screen already draws a music card for: every `<app business="music">` entry of subscreencenter's
 * app registry (HyperOS OS4.0.31.0 CN; the global registry has the same list). HyperRear skips them by default so they
 * keep the native card. Keep in sync with the `<queries>` list in the manifest.
 */
object NativeApps {
    val packages: Set<String> =
        setOf(
            "com.xiaomi.music",
            "com.miui.player",
            "com.tencent.qqmusic",
            "com.netease.cloudmusic",
            "com.luna.music",
            "com.kugou.android",
            "cn.kuwo.player",
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "ru.yandex.music",
            "com.shazam.android",
            "com.amazon.mp3",
            "com.apple.android.music",
            "deezer.android.app",
            "com.aspiro.tidal",
            "com.tencent.ibg.joox",
            "com.skysoft.kkbox.android",
            "com.zing.mp3",
            "fm.awa.liverpool",
            "jp.linecorp.linemusic.android",
        )

    fun isNative(packageName: String): Boolean = packageName in packages
}
