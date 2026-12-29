// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import androidx.test.platform.app.InstrumentationRegistry
import app.meltype.keyboard.core.*
import java.io.File
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Diagnostic probes for corrections, segment boundaries and ambiguous romanization.
 * Fixed synthetic inputs only. The test emits the full trace regardless of the preferred answer.
 */
class InteractionTest {
    @Test fun corrections() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val followUp = InstrumentationRegistry.getArguments().getString("suite") == "repairs"
        val fileName = if (followUp) "repairs.jsonl" else "interactions.jsonl"
        val engine = Engine.get(app, samples = true)
        val signal = Semaphore(0)
        val host = engine.open()
        engine.ready = { signal.release() }
        var committed = ""
        var view: ImeView? = null
        fun facts() = ImeFieldFacts(committed.takeLast(160), "", view != null)
        fun send(event: String): Boolean {
            val result = ImeJson.parse(checkNotNull(host.handle(event)))
            for (edit in result.commits) {
                check(edit.moveCaretBack == 0)
                committed += edit.text
            }
            view = result.view
            return result.consumed
        }
        fun settle() {
            val end = System.nanoTime() + 3_000_000_000L
            while (view != null && System.nanoTime() < end && signal.tryAcquire(230,TimeUnit.MILLISECONDS)) {
                signal.drainPermits()
                send(ImeJson.conversionFinished(facts()))
            }
            if (view != null) send(ImeJson.conversionFinished(facts()))
        }
        fun letter(c: Char, shift: Boolean = c.isUpperCase()) {
            if (!send(ImeJson.characterKey(c.code,shift,facts()))) committed += c
            send(ImeJson.keyReleased(0,false,0,facts()))
        }
        fun key(vk: Int, shift: Boolean = false) {
            send(ImeJson.virtualKey(vk,facts(),shift))
            send(ImeJson.keyReleased(vk,false,0,facts()))
        }
        try {
            File(app.filesDir, fileName).bufferedWriter().use { sink ->
                fun probe(keys: String, vararg actions: String) {
                    committed = ""
                    view = null
                    signal.drainPermits()
                    send(ImeJson.focusEntered(facts()))
                    for (c in keys) letter(c)
                    val steps = JSONArray()
                    fun record(name: String) {
                        settle()
                        steps.put(JSONObject().put("action",name).put("committed",committed)
                            .put("active",view?.text.orEmpty()).put("selected",view?.selectedClause ?: -1)
                            .put("clauses",JSONArray(view?.clauses.orEmpty()))
                            .put("candidates",JSONArray(view?.candidates?.items.orEmpty().take(40))))
                    }
                    record("入力")
                    for (action in actions) {
                        when (action) {
                            "変換" -> letter(' ',true)
                            "空白" -> letter(' ')
                            "前" -> key(ImeJson.VK_LEFT)
                            "次" -> key(ImeJson.VK_RIGHT)
                            "縮" -> key(ImeJson.VK_LEFT,true)
                            "伸" -> key(ImeJson.VK_RIGHT,true)
                            "確定" -> key(ImeJson.VK_RETURN)
                            "ひらがな" -> key(0x75)
                            "カタカナ" -> key(0x76)
                            "英字" -> key(0x79)
                            "削除" -> key(8)
                            else -> {
                                if (action.startsWith("入力　")) {
                                    action.substringAfter("　").forEach { letter(it) }
                                    record(action)
                                    continue
                                }
                                val at = view?.candidates?.items?.indexOf(action) ?: -1
                                if (at < 0) { record("候補なし　$action"); continue }
                                send(ImeJson.candidateClicked(at,facts()))
                            }
                        }
                        record(action)
                    }
                    if (view != null) {
                        send(ImeJson.commitRequested(facts()))
                        record("確定要求")
                    }
                    sink.write(JSONObject().put("keys",keys).put("steps",steps).toString())
                    sink.newLine()
                    sink.flush()
                    send(ImeJson.committedByApp(null,focusLeft=true))
                }
                // Examined only after fixing the 60 inputs and collecting their
                // primary scores. These separate traces never change those scores.
                if (followUp) {
                    probe("ittekimasu","行ってきます")
                    probe("lunchnoatode","後で")
                    probe("ame ga furu","降る")
                    probe("ato5hunn","空白","あと")
                    probe("ato5hunn","空白","あと5分")
                    probe("imaekinituita","空白","次","駅に","着いた")
                    probe("imaekinituita","空白","駅に","着いた")
                    probe("imaekinituita","空白","今","駅に","着いた")
                    probe("imaekinituita","空白","縮","次","駅に","着いた")
                    probe("ima","確定","入力　ekinituita","空白","駅に","着いた")
                    probe("ato","ひらがな","確定","入力　5hunn")
                    assertTrue(committed.isNotEmpty())
                    return@use
                }
                probe("TypeScriptnokata","空白","次","縮","次","型")
                probe("TypeScriptnokata","次","縮","次","型")
                probe("TypeScriptnokata","空白","次","縮","縮","次","型")
                probe("TypeScriptnokata","次","次","縮","縮","次","型")
                probe("TypeScriptnokata","変換","縮","次","型")
                probe("kinounomeeting","昨日の")
                probe("USBwosasu","挿す")
                probe("kitte","切手")
                probe("annai","確定")
                probe("annnai","確定")
                probe("an'nai","確定")
                probe("hashi","空白","橋")
                probe("nihongo","英字","確定")
                probe("kana","カタカナ","確定")
                probe("kanji","ひらがな","確定")
                probe("helloworld","英字","確定")
                probe("androidnoapuri","英字","確定")
                probe("nihongox","削除","確定")
                probe("arigatou","空白","確定")
                probe("ohayou","変換","確定")
                probe("githubdekanri","次","次","前","確定")
                probe("neko","確定")
                assertTrue(committed.isNotEmpty())
            }
        } finally {
            engine.ready = null
            host.close()
        }
    }
}
