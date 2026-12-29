// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.text.InputType.*
import android.view.inputmethod.EditorInfo
import app.meltype.keyboard.core.ImeFieldFacts
import app.meltype.keyboard.core.ImeJson
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RouteTest {
    @Test fun passwordFieldsAreLiteralBeforeOpeningEngine() {
        listOf(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_PASSWORD,
            TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_WEB_PASSWORD,
            TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            TYPE_CLASS_NUMBER or TYPE_NUMBER_VARIATION_PASSWORD).forEach {
            val policy = Route.of(it)
            assertTrue(policy.direct)
            assertTrue(policy.sensitive)
            assertFalse(policy.canRead)
        }
    }

    @Test fun preserveIdentifiersAndNumericInput() {
        for (type in listOf(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_URI, TYPE_CLASS_PHONE, TYPE_CLASS_NUMBER,
            TYPE_CLASS_DATETIME, TYPE_NULL)) {
            assertTrue(Route.of(type).direct)
            assertFalse(Route.of(type).canRead)
        }
        assertTrue(Route.of(TYPE_CLASS_TEXT,EditorInfo.IME_FLAG_FORCE_ASCII).direct)
        assertTrue(Route.of(TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_SIGNED).signed)
        assertTrue(Route.of(TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_DECIMAL).decimal)
        assertFalse(Route.of(TYPE_CLASS_NUMBER).decimal)
    }

    @Test fun privateTextAllowsOfflineConversionButNoContext() {
        val policy = Route.of(TYPE_CLASS_TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertFalse(policy.direct)
        assertFalse(policy.canRead)
        assertTrue(policy.sensitive)
    }

    @Test fun noSuggestionTextCanStillUseJapanese() {
        assertFalse(Route.of(TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_NO_SUGGESTIONS).direct)
        assertFalse(Route.of(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_WEB_EDIT_TEXT).direct)
    }

    @Test fun pressAndCandidateProtocol() {
        val field = ImeFieldFacts(null, null, false, listOf("Private"))
        val press = JSONObject(ImeJson.characterKey('A'.code, true, field))
        assertTrue(press.getJSONObject("key").getBoolean("shift"))
        assertFalse(press.getJSONObject("field").has("before"))
        assertFalse(press.getJSONObject("field").has("after"))
        assertFalse(press.getJSONObject("field").has("app"))
        val tap = JSONObject(ImeJson.candidateClicked(3, field))
        assertEquals(3,tap.getInt("index"))
        assertTrue(tap.getBoolean("commitThroughClause"))
    }

    @Test fun protectedCorpus() {
        val data = File("src/main/assets/cases.tsv").readLines().drop(1).map { it.split('\t') }
        assertEquals(151,data.map { it.first() }.distinct().size)
        assertEquals(8,data.map { it[1] }.distinct().size)
        data.forEach {
            assertEquals(5,it.size)
            assertTrue(it.all { cell -> cell.isNotBlank() && cell.trim()==cell })
            assertTrue(it[3].all { ch -> ch.code in 32..126 })
            if (it[2] !in listOf("text","private")) assertEquals(it[3],it[4])
        }
    }
}
