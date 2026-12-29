// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import org.junit.Assert.*
import org.junit.Test

class StartupTextTest {
    @Test fun noReplayAfterFieldChangeOrCursorMove() {
        val startup = StartupText()
        assertTrue(startup.append("ka",7))
        assertNull(startup.ready())
        startup.selection(9,9,7,9)
        assertEquals(7 to "ka",startup.ready())
        startup.selection(8,8,7,9)
        assertNull(startup.ready())
        startup.clear()
        startup.selection(9,9,7,9)
        assertNull(startup.ready())
    }

    @Test fun lateEditorCallbacksCannotReinsertDeletedLetters() {
        val startup = StartupText()
        assertTrue(startup.append("go",0))
        startup.selection(2,2,0,2)
        assertTrue(startup.append("o",2))
        startup.selection(2,2,0,2)
        assertNull(startup.ready())
        startup.erase()
        startup.selection(3,3,0,3)
        assertNull(startup.ready())
        startup.selection(2,2,0,2)
        assertEquals(0 to "go",startup.ready())
        startup.erase()
        startup.erase()
        assertFalse(startup.active)
    }

    @Test fun onlyShortWordsAtKnownPositions() {
        val startup = StartupText()
        assertFalse(startup.append("word",-1))
        assertFalse(startup.append("word@",1))
        assertFalse(startup.append("a".repeat(49),1))
        assertTrue(startup.append("OpenAI",1))
    }
}
