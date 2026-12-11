// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.media

import android.content.res.Resources
import android.media.session.PlaybackState

/**
 * The optional extra card button: one of the session's custom actions, when it is a like, shuffle or repeat. Custom
 * actions have no standard ids, so they are recognised by words in their action string, their label and the name of
 * their icon resource in the source app (e.g. `ic_repeat_one`). Anything else is ignored.
 */
data class ExtraAction(
    /** The custom action string to send back with `sendCustomAction`. */
    val action: String,
    val kind: Kind,
    val state: State,
) {
    enum class Kind { LIKE, SHUFFLE, REPEAT }

    /** What the action's text says the current mode is; UNKNOWN shows the plain icon. */
    enum class State { UNKNOWN, OFF, ON, ONE }

    companion object {
        private val like = Regex("""(?<!dis)like|favou?rite|heart|thumbs?.?up|\blove""")
        private val notLike = Regex("""dislike|thumbs?.?down""")
        private val shuffle = Regex("""shuffle""")
        private val repeat = Regex("""repeat|\bloop""")

        // A label can name the current mode ("Repeat mode off") or the next action ("Turn on shuffle").
        private val actionOff = Regex("""\b(disable|turn off|stop)\b""")
        private val actionOn = Regex("""\b(enable|turn on)\b""")
        private val modeOff = Regex("""\boff\b|disabled""")
        private val modeOn = Regex("""\bon\b|enabled|_on\b""")
        private val repeatOne = Regex("""(repeat|loop)(.?mode)?.?(one|1|track|song|single)""")
        private val repeatAll = Regex("""(repeat|loop)(.?mode)?.?(all|queue|playlist|list)""")
        private val liked = Regex("""remove|unlike|unfavou?rite|\bliked\b|filled|_on\b|\bon\b""")

        /** The first known action in priority order like, shuffle, repeat; null when there is none. */
        fun find(
            state: PlaybackState?,
            resources: Resources?,
        ): ExtraAction? {
            val candidates = state?.customActions.orEmpty().mapNotNull { match(it.action, text(it, resources).lowercase()) }
            return Kind.entries.firstNotNullOfOrNull { kind -> candidates.firstOrNull { it.kind == kind } }
        }

        /** For logs: every custom action as "action | label | icon name". */
        fun describe(
            state: PlaybackState?,
            resources: Resources?,
        ): String = state?.customActions.orEmpty().joinToString("; ") { text(it, resources, " | ") }

        /** The action string, its label and its icon's resource name in the source app (resources of that app). */
        private fun text(
            custom: PlaybackState.CustomAction,
            resources: Resources?,
            separator: String = " ",
        ): String {
            val iconName =
                try {
                    if (custom.icon != 0) resources?.getResourceEntryName(custom.icon) else null
                } catch (_: Resources.NotFoundException) {
                    null
                }
            return listOfNotNull(custom.action, custom.name?.toString(), iconName).joinToString(separator)
        }

        internal fun match(
            action: String,
            text: String,
        ): ExtraAction? {
            val kind =
                when {
                    shuffle.containsMatchIn(text) -> Kind.SHUFFLE
                    repeat.containsMatchIn(text) -> Kind.REPEAT
                    like.containsMatchIn(text) && !notLike.containsMatchIn(text) -> Kind.LIKE
                    else -> return null
                }
            val state =
                when (kind) {
                    Kind.LIKE -> if (liked.containsMatchIn(text)) State.ON else State.OFF
                    Kind.SHUFFLE -> onOff(text)
                    Kind.REPEAT ->
                        when {
                            repeatOne.containsMatchIn(text) -> State.ONE
                            repeatAll.containsMatchIn(text) -> State.ON
                            else -> onOff(text)
                        }
                }
            return ExtraAction(action, kind, state)
        }

        private fun onOff(text: String): State =
            when {
                actionOff.containsMatchIn(text) -> State.ON
                actionOn.containsMatchIn(text) -> State.OFF
                modeOff.containsMatchIn(text) -> State.OFF
                modeOn.containsMatchIn(text) -> State.ON
                else -> State.UNKNOWN
            }
    }
}
