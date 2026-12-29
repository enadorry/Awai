// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import androidx.test.platform.app.InstrumentationRegistry
import app.meltype.keyboard.core.*
import app.meltype.keyboard.dictionary.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Only run on a dedicated test emulator, as a separate instrumentation invocation. */
class DictionaryTest {
    @Test fun registrations() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(app.packageName == "jp.awai.ime.debug")
        val keys = "awaikenshou"
        val yomi = "あわいけんしょう"
        val words = listOf("淡井検証A","淡井検証B")
        val before = checkNotNull(CoreUserDictionary.list(app).words)
        check(before.none { it.reading == yomi })
        val log = File(app.filesDir, "dictionary.tsv")
        log.writeText("operation\tpassed\n")
        fun checkCase(name: String, ok: Boolean) {
            log.appendText("$name\t$ok\n")
            assertTrue(name, ok)
        }
        checkCase("romaji", TypedReading.toHiragana(app, keys) == yomi)
        try {
            val added = CoreUserDictionary.add(app,yomi,words[0])
            val first = added.words?.singleOrNull { it.reading==yomi && it.word==words[0] }
            checkCase("add", added.error==null && first!=null)
            val edited = CoreUserDictionary.edit(app,checkNotNull(first),yomi,words[1])
            val second = edited.words?.singleOrNull { it.reading==yomi && it.word==words[1] }
            checkCase("edit", edited.error==null && second!=null && first !in checkNotNull(edited.words))
            checkCase("reload", second in checkNotNull(CoreUserDictionary.list(app).words))
            val engine = Engine.get(app)
            val host = engine.open()
            try {
                var view: ImeView? = null
                fun facts() = ImeFieldFacts("", "", !view?.text.isNullOrEmpty())
                fun send(event: String) { view = ImeJson.parse(checkNotNull(host.handle(event))).view }
                send(ImeJson.focusEntered(facts()))
                for (c in keys) {
                    send(ImeJson.characterKey(c.code,false,facts()))
                    send(ImeJson.keyReleased(0,false,0,facts()))
                }
                send(ImeJson.characterKey(32,false,facts()))
                send(ImeJson.keyReleased(0,false,0,facts()))
                val end = android.os.SystemClock.uptimeMillis()+5000
                var found = false
                while (!found && android.os.SystemClock.uptimeMillis()<end) {
                    send(ImeJson.conversionFinished(facts()))
                    found = view?.text == words[1] || words[1] in view?.candidates?.items.orEmpty()
                    if (!found) android.os.SystemClock.sleep(150)
                }
                checkCase("candidate",found)
                send(ImeJson.committedByApp(null,focusLeft=true))
            } finally { host.close() }
            val removed = CoreUserDictionary.remove(app,checkNotNull(second))
            checkCase("delete",removed.error==null && removed.words==before)
        } finally {
            // Only this test's explicit registrations may be removed.
            CoreUserDictionary.list(app).words?.filter { it.reading==yomi && it.word in words }?.forEach {
                CoreUserDictionary.remove(app,it)
            }
        }
        checkCase("original-state",CoreUserDictionary.list(app).words == before)
    }
}
