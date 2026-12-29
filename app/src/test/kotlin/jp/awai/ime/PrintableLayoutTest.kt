// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import org.junit.Assert.*
import org.junit.Test

class PrintableLayoutTest {
    private fun checkRows(tall: Boolean) {
        val rows = listOf(false,true).flatMap { more ->
            val sheet = PrintableLayout.rows(more,tall)
            assertEquals(if (tall) 3 else 2, sheet.size)
            assertTrue(sheet.dropLast(1).all { it.length == 10 })
            assertEquals(7, sheet.last().length)
            sheet
        }
        val all = rows.joinToString("")
        for (c in '!'..'~') if (!c.isLetterOrDigit()) assertTrue("Missing $c",c in all)
    }

    @Test fun compact() = checkRows(false)
    @Test fun fullHeight() = checkRows(true)
}
