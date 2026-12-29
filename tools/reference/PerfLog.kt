// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.ninjin0802.keyboard.app
/** No performance logging is needed in this test. */
internal object PerfLog {
    @Suppress("UNUSED_PARAMETER")
    fun event(kind: String, micros: Long, length: Int) = Unit
}
