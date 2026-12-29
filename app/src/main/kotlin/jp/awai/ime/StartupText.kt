// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

/**
 * Letters typed during dictionary startup are shown in the editor immediately. Only
 * convert them if the editor still reports that exact composing range. A field change,
 * explicit confirmation or a cursor move cancels the pending conversion.
 */
internal class StartupText {
    var text = ""
        private set
    private var origin = -1
    private var confirmed = false

    val active get() = text.isNotEmpty()

    fun append(letters: String, position: Int): Boolean {
        if (letters.isEmpty() || text.length + letters.length > 48 ||
            letters.any { it !in 'a'..'z' && it !in 'A'..'Z' }) return false
        if (!active) {
            if (position < 0) return false
            origin = position
        }
        text += letters
        confirmed = false
        return true
    }

    fun erase() {
        text = text.dropLast(1)
        confirmed = false
        if (text.isEmpty()) clear()
    }

    fun selection(start: Int, end: Int, composingFrom: Int, composingTo: Int) {
        confirmed = active && composingFrom == origin && composingTo == origin + text.length &&
            start == end && end == composingTo
    }

    fun ready(): Pair<Int,String>? = if (confirmed && active) origin to text else null

    fun clear() {
        text = ""
        origin = -1
        confirmed = false
    }
}
