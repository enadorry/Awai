// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import org.junit.Assert.*
import org.junit.Test

class PendingConfirmTest {
    private val first = Any()
    private val gate = PendingConfirm<Any>()

    @Test fun onlyWaitForUnansweredCompositions() {
        assertFalse(gate.begin(first,true,false))
        assertFalse(gate.begin(first,false,true))
        assertFalse(gate.begin(null,true,true))
        assertFalse(gate.active)
    }
    @Test fun readyCommitsOnceEvenWithAnOldTimer() {
        assertTrue(gate.begin(first,true,true))
        assertFalse(gate.take(first,true,true,false))
        assertTrue(gate.take(first,true,false,false))
        assertFalse(gate.take(first,true,false,true))
    }
    @Test fun timeoutOrNewKeyFinishesFirst() {
        assertTrue(gate.begin(first,true,true))
        assertTrue(gate.take(first,true,true,true))
        assertFalse(gate.active)
        assertFalse(gate.take(first,true,false,false))
    }
    @Test fun doNotCarryAcrossEditors() {
        assertTrue(gate.begin(first,true,true))
        assertFalse(gate.take(Any(),true,false,true))
        assertFalse(gate.take(first,true,false,true))
    }
    @Test fun cancelledOrChangedFieldNeverSends() {
        assertTrue(gate.begin(first,true,true))
        gate.cancel()
        assertFalse(gate.take(first,true,false,true))
        assertTrue(gate.begin(first,true,true))
        assertFalse(gate.take(first,false,false,true))
        assertFalse(gate.active)
    }
    @Test fun cannotReplacePendingOwner() {
        assertTrue(gate.begin(first,true,true))
        assertFalse(gate.begin(Any(),true,true))
        assertTrue(gate.take(first,true,false,false))
    }
}
