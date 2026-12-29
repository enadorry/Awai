// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Run separately from keyboard tests. Data is generated only from the bundled inputs. */
class CorpusTest {
    @Test fun fixedExamples() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val suite = InstrumentationRegistry.getArguments().getString("suite") ?: "samples"
        val size = mapOf("samples" to 151,"controls" to 36,"spacing" to 72,"boundaries" to 32,"holdout" to 60).getValue(suite)
        val examples = if (suite == "samples") Example.load(app)
            else Example.load(InstrumentationRegistry.getInstrumentation().context, "$suite.tsv")
        assertEquals(size, examples.size)
        assertEquals(examples.size, examples.map { it.id }.toSet().size)
        val rows = mutableListOf<Outcome>()
        val engine = Engine.get(app, samples = true)
        val target = File(app.filesDir, "$suite.jsonl")
        target.bufferedWriter().use { sink ->
            Replay(engine).use { run ->
                examples.forEach { example ->
                    val steps = JSONArray()
                    val atKey = JSONArray()
                    val outcome = run.run(example) { keys, shown, view ->
                        atKey.put(JSONObject().put("waiting", view?.awaitingConversion == true)
                            .put("candidates", JSONArray(view?.candidates?.items.orEmpty().take(12))))
                        steps.put(JSONArray().put(keys).put(shown))
                    }
                    val line = JSONObject().put("id", example.id).put("group", example.group)
                        .put("field", example.field).put("keys", example.keys)
                        .put("expected", example.expected).put("live", outcome.live)
                        .put("actual", outcome.actual).put("candidates", JSONArray(outcome.candidates))
                        .put("route", if (example.route.direct) "direct" else "engine")
                        .put("steps", steps).put("atKey",atKey)
                    sink.write(line.toString())
                    sink.newLine()
                    sink.flush()
                    rows.add(outcome)
                }
            }
        }
        when (suite) {
            "samples" -> {
                assertTrue(rows.take(3).all { it.matches })
                assertTrue("Score " + rows.count { it.matches },rows.count { it.matches } >= 146)
                assertEquals(9,rows.count { it.example.route.direct })
            }
            "controls" -> assertTrue("Score " + rows.count { it.matches },rows.count { it.matches } >= 34)
            "spacing" -> {
                assertTrue(rows.take(40).all { it.matches })
                assertTrue(rows.drop(40).all { it.actual.none { ch -> ch in 'a'..'z' || ch in 'A'..'Z' } })
            }
            "boundaries" -> {
                assertTrue(rows.take(24).all { it.matches })
                assertTrue(rows.drop(24).take(4).all { it.actual.none { ch -> ch in 'a'..'z' || ch in 'A'..'Z' } })
            }
        }
        assertTrue(rows.all { it.actual.isNotEmpty() })
        assertTrue(rows.filter { it.example.route.direct }.all { it.matches })
    }
}
