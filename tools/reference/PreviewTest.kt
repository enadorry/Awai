// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.previewcheck

import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ninjin0802.keyboard.app.core.*
import io.github.ninjin0802.keyboard.app.input.fieldPolicy
import io.github.ninjin0802.keyboard.mozc.MozcConverter
import io.github.ninjin0802.keyboard.mozc.MozcEngine
import java.io.File
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import kotlin.math.min

/** Mirrors the preview's software-key path (which did not emit key-up events). */
class PreviewTest {
    @Test fun replay() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val path = File(app.noBackupFilesDir, "preview")
        check(CoreConfig(path).set("LearningEnabled", false))
        val converter = MozcConverter(checkNotNull(MozcEngine.open(app)))
        val signal = Semaphore(0)
        val callbacks = CoreMozcCallbacks(lazyOf(converter)) { signal.release() }
        val suite = InstrumentationRegistry.getArguments().getString("suite") ?: "samples"
        val size = mapOf("samples" to 151,"controls" to 36,"spacing" to 72,"boundaries" to 32,"holdout" to 60).getValue(suite)
        val input = if (suite == "samples") app.assets.open("cases.tsv")
                    else InstrumentationRegistry.getInstrumentation().context.assets.open("$suite.tsv")
        val lines = input.bufferedReader().use { it.readLines() }.drop(1)
        check(lines.size == size)
        val name = if (suite == "samples") "preview" else "preview-$suite"
        File(app.filesDir, "$name.jsonl").bufferedWriter().use { sink ->
            MeltypeCoreHost.open(path, callbacks).use { host ->
                for (line in lines) {
                    val (id, group, kind, keys, expected) = line.split('\t')
                    val text = InputType.TYPE_CLASS_TEXT
                    val number = InputType.TYPE_CLASS_NUMBER
                    val inputType = when (kind) {
                        "email" -> text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        "uri" -> text or InputType.TYPE_TEXT_VARIATION_URI
                        "password" -> text or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        "number" -> number
                        "phone" -> InputType.TYPE_CLASS_PHONE
                        "numberPassword" -> number or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                        else -> text
                    }
                    val policy = fieldPolicy(inputType, if (kind == "private") EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0)
                    val editor = BaseInputConnection(View(app), true)
                    val adapter = CoreInputAdapter { editor }
                    fun facts() = adapter.field(policy.traits, "jp.awai.ime.samples", !policy.isPassword)
                    fun send(event: String) = adapter.apply(checkNotNull(host.handle(event)))
                    signal.drainPermits()
                    send(ImeJson.focusEntered(facts()))
                    val steps = JSONArray()
                    keys.forEachIndexed { i, ch ->
                        if (signal.drainPermits() > 0 && adapter.composing) send(ImeJson.conversionFinished(facts()))
                        if (!send(ImeJson.characterKey(ch.code, ch.isUpperCase(), facts()))) editor.commitText(ch.toString(), 1)
                        steps.put(JSONArray().put(keys.take(i + 1)).put(editor.editable.toString()))
                    }
                    val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(3000)
                    while (adapter.composing) {
                        val timeout = min(TimeUnit.MILLISECONDS.toNanos(160), until - System.nanoTime())
                        if (timeout <= 0 || !signal.tryAcquire(timeout, TimeUnit.NANOSECONDS)) break
                        signal.drainPermits()
                        send(ImeJson.conversionFinished(facts()))
                    }
                    if (adapter.composing) send(ImeJson.conversionFinished(facts()))
                    val live = editor.editable.toString()
                    val candidates = adapter.view?.candidates?.items.orEmpty().take(12)
                    if (adapter.composing) send(ImeJson.virtualKey(ImeJson.VK_RETURN, facts()))
                    if (adapter.composing) send(ImeJson.commitRequested(facts()))
                    val actual = editor.editable.toString()
                    val row = JSONObject().put("id",id).put("keys",keys).put("field",kind).put("group",group)
                        .put("expected",expected).put("live",live).put("actual",actual).put("steps",steps)
                        .put("candidates", JSONArray(candidates))
                    sink.write(row.toString())
                    sink.newLine()
                    sink.flush()
                    send(ImeJson.committedByApp(null, focusLeft = true))
                }
            }
        }
    }
}
