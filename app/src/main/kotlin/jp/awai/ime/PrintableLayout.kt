// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

/** Keep all ASCII punctuation reachable even in landscape, on URLs or with the digit row off. */
internal object PrintableLayout {
    fun rows(extra: Boolean, tall: Boolean) = buildList {
        if (tall) add(if (extra) "『』【】〈〉〜…♪※" else "!@#\$%^&*()")
        if (extra) {
            add("[]{}<>\\|\u0060~")
            add("\$*^,.「」")
        } else {
            add("-/:;()@&\"'")
            add("!?#+_=%")
        }
    }
}
