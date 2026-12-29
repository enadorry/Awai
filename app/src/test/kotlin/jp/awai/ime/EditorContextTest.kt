// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class EditorContextTest {
    private val text = Route.of(InputType.TYPE_CLASS_TEXT)
    private val privateField = Route.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    private val state = EditorContext()

    @Test fun isolatedAcrossFields() {
        state.reset(true,"はじめ","終わり")
        state.committed("本文")
        assertEquals("はじめ本文",state.facts(text,true).before)
        assertTrue(state.facts(text,true).composing)
        assertNull(state.facts(privateField,true).before)
        assertNull(state.facts(privateField,true).after)
        state.clear()
        state.committed("hidden")
        assertNull(state.facts(text,false).before)
        state.reset(false,"hidden","hidden")
        state.committed("hidden")
        assertNull(state.facts(text,false).after)
        assertNull(state.facts(text,false).before)
    }

    @Test fun safeTrimmingAndInsertion() {
        state.reset(true,"🍣"+"a".repeat(159),"b".repeat(19)+"🌸")
        assertEquals(159,state.facts(text,false).before!!.length)
        assertEquals(19,state.facts(text,false).after!!.length)
        state.committed("「」",1)
        assertTrue(state.facts(text,true).before!!.endsWith("「"))
        assertTrue(state.facts(text,true).after!!.startsWith("」"))
        assertEquals(160,state.facts(text,true).before!!.length)
        assertEquals(20,state.facts(text,true).after!!.length)
    }

    @Test fun onlyCurrentSessionCommitsAreUsedOnOlderDevices() {
        state.reset(true,null,null)
        assertNull(state.facts(text,false).before)
        state.committed("hello ")
        assertEquals("hello ",state.facts(text,false).before)
        state.invalidate()
        assertNull(state.facts(text,false).before)
        state.committed("new")
        assertEquals("new",state.facts(text,false).before)
    }
}
