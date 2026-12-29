// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.os.Build
import android.view.inputmethod.EditorInfo
import app.meltype.keyboard.core.ImeFieldFacts

/**
 * Short-lived, bounded context for one active editor. Never wait for an input connection to
 * answer during a key press. Android 11+ supplies an initial snapshot in EditorInfo. On older
 * releases we use only this session's commits. Drop the snapshot when a cursor moves or the
 * editor rewrites its text. Private and direct fields do not enter the cache.
 */
internal class EditorContext {
    private var readable = false
    private var before: String? = null
    private var after: String? = null

    fun attach(info: EditorInfo, route: Route) {
        clear()
        if (!route.canRead) return
        if (Build.VERSION.SDK_INT >= 30) {
            val left = info.getInitialTextBeforeCursor(LEFT, 0)
            val right = info.getInitialTextAfterCursor(RIGHT, 0)
            reset(true, left?.toString(), right?.toString())
        } else reset(true, null, null)
    }

    fun reset(read: Boolean, left: String?, right: String?) {
        readable = read
        before = if (read) left?.tail() else null
        after = if (read) right?.head() else null
    }

    fun facts(route: Route, composing: Boolean) = ImeFieldFacts(
        before = before.takeIf { route.canRead }, after = after.takeIf { route.canRead },
        composing = composing, traits = route.policy.traits
    )

    fun committed(text: String, back: Int = 0) {
        if (!readable) return
        val split = text.length - back
        if (split !in 0..text.length) {
            invalidate()
            return
        }
        before = (before.orEmpty() + text.take(split)).tail()
        if (back > 0) after = (text.drop(split) + after.orEmpty()).head()
    }

    fun invalidate() { before = null; after = null }
    fun clear() { readable = false; invalidate() }

    private fun String.tail() = takeLast(LEFT).let { if (it.firstOrNull()?.isLowSurrogate() == true) it.drop(1) else it }
    private fun String.head() = take(RIGHT).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }

    companion object {
        const val LEFT = 160
        const val RIGHT = 20
    }
}
