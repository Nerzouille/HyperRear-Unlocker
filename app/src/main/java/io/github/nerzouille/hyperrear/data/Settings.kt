// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Per-app choice: native apps are off unless turned on, every other app is on unless turned off. */
data class AppRules(
    val turnedOn: Set<String> = emptySet(),
    val turnedOff: Set<String> = emptySet(),
) {
    fun isEnabled(packageName: String): Boolean =
        if (NativeApps.isNative(packageName)) packageName in turnedOn else packageName !in turnedOff
}

/** The card's background style, stored by [key]. New styles are added here and in CardStyles. */
enum class CardStyleId(
    val key: String,
) {
    // Stored by key: the order is only the picker's.

    /** The cover's own colors, chosen the way Xiaomi's native music card does. */
    COVER_COLORS("cover_colors"),

    /** Dominant hue, a vivid main glow and a pastel accent (the original style). */
    GLOW("glow"),

    /** Soft drops of the cover's main color that drift and change shape. */
    FLUID("fluid"),

    /** The cover itself, enlarged and blurred, drifting slowly. */
    CANVAS("canvas"),

    /** Dot-matrix: halftone cover, Doto title, red play/pause, static. */
    DOT("dot"),
    ;

    companion object {
        val DEFAULT = GLOW

        fun of(key: String?): CardStyleId = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** What a tap on the card's cover does, stored by [key]. */
enum class CoverTap(
    val key: String,
) {
    /** The cover is not a button. */
    NONE("none"),

    /** Opens the source app on the main display (needs HyperOS's background-windows permission; unlocked only). */
    OPEN_APP("open_app"),

    /** The cover plays or pauses, like the play/pause button. */
    PLAY_PAUSE("play_pause"),
    ;

    companion object {
        val DEFAULT = NONE

        fun of(key: String?): CoverTap = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

data class CardOptions(
    val extraButton: Boolean = false,
    val showTime: Boolean = false,
    val style: CardStyleId = CardStyleId.DEFAULT,
    val coverTap: CoverTap = CoverTap.DEFAULT,
)

class Settings(
    context: Context,
) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val enabled = booleanPreferencesKey("enabled")
        val debugLogging = booleanPreferencesKey("debug_logging")
        val extraButton = booleanPreferencesKey("extra_button")
        val showTime = booleanPreferencesKey("show_time")
        val cardStyle = stringPreferencesKey("card_style")
        val coverTap = stringPreferencesKey("cover_tap")
        val turnedOn = stringSetPreferencesKey("apps_turned_on")
        val turnedOff = stringSetPreferencesKey("apps_turned_off")
        val seen = stringSetPreferencesKey("apps_seen")
    }

    val enabled: Flow<Boolean> = store.data.map { it[Keys.enabled] ?: true }.distinctUntilChanged()
    val debugLogging: Flow<Boolean> = store.data.map { it[Keys.debugLogging] ?: false }.distinctUntilChanged()

    /** Extra card button for a like, shuffle or repeat custom action of the session. Off by default. */
    val extraButton: Flow<Boolean> = store.data.map { it[Keys.extraButton] ?: false }.distinctUntilChanged()

    /** Elapsed / total time on the card. Off by default. */
    val showTime: Flow<Boolean> = store.data.map { it[Keys.showTime] ?: false }.distinctUntilChanged()

    val cardStyle: Flow<CardStyleId> = store.data.map { CardStyleId.of(it[Keys.cardStyle]) }.distinctUntilChanged()

    /** What tapping the cover does. Nothing by default. */
    val coverTap: Flow<CoverTap> = store.data.map { CoverTap.of(it[Keys.coverTap]) }.distinctUntilChanged()

    /** Everything that changes how the card looks, for the poster. */
    val cardOptions: Flow<CardOptions> =
        store.data
            .map {
                CardOptions(
                    extraButton = it[Keys.extraButton] ?: false,
                    showTime = it[Keys.showTime] ?: false,
                    style = CardStyleId.of(it[Keys.cardStyle]),
                    coverTap = CoverTap.of(it[Keys.coverTap]),
                )
            }.distinctUntilChanged()
    val rules: Flow<AppRules> =
        store.data
            .map { AppRules(it[Keys.turnedOn].orEmpty(), it[Keys.turnedOff].orEmpty()) }
            .distinctUntilChanged()

    /** Packages that owned a media session at least once. */
    val seenPackages: Flow<Set<String>> = store.data.map { it[Keys.seen].orEmpty() }.distinctUntilChanged()

    suspend fun setEnabled(value: Boolean) {
        store.edit { it[Keys.enabled] = value }
    }

    suspend fun setDebugLogging(value: Boolean) {
        store.edit { it[Keys.debugLogging] = value }
    }

    suspend fun setExtraButton(value: Boolean) {
        store.edit { it[Keys.extraButton] = value }
    }

    suspend fun setShowTime(value: Boolean) {
        store.edit { it[Keys.showTime] = value }
    }

    suspend fun setCardStyle(value: CardStyleId) {
        store.edit { it[Keys.cardStyle] = value.key }
    }

    suspend fun setCoverTap(value: CoverTap) {
        store.edit { it[Keys.coverTap] = value.key }
    }

    suspend fun setAppEnabled(
        packageName: String,
        value: Boolean,
    ) {
        store.edit {
            val on = it[Keys.turnedOn].orEmpty()
            val off = it[Keys.turnedOff].orEmpty()
            // Only the choice that differs from the default is stored.
            if (NativeApps.isNative(packageName)) {
                it[Keys.turnedOn] = if (value) on + packageName else on - packageName
                it[Keys.turnedOff] = off - packageName
            } else {
                it[Keys.turnedOff] = if (value) off - packageName else off + packageName
                it[Keys.turnedOn] = on - packageName
            }
        }
    }

    suspend fun markSeen(packages: Collection<String>) {
        store.edit {
            val seen = it[Keys.seen].orEmpty()
            if (!seen.containsAll(packages)) it[Keys.seen] = seen + packages
        }
    }
}
