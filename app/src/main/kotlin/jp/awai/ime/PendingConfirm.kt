// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

/**
 * The user tapped confirm while the last kana segment still had no answer.
 * Remember only the active connection, never any letters. A delayed confirm
 * may finish a composition exactly once. It can never produce an editor action.
 * Called only on the service's main looper.
 */
internal class PendingConfirm<T: Any> {
    private var owner: T? = null
    val active get() = owner != null

    fun begin(current: T?, composing: Boolean, waiting: Boolean): Boolean {
        if (current == null || !composing || !waiting || active) return false
        owner = current
        return true
    }

    fun take(current: T?, composing: Boolean, waiting: Boolean, force: Boolean): Boolean {
        val expected = owner ?: return false
        if (!composing || expected !== current) {
            cancel()
            return false
        }
        if (waiting && !force) return false
        cancel()
        return true
    }

    fun cancel() { owner = null }

    companion object {
        // The native service already has a bounded fallback. Never block the UI
        // waiting for this extra opportunity to pick up the asynchronous result.
        const val LIMIT_MS = 180L
    }
}
