// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import androidx.test.platform.app.InstrumentationRegistry
import app.meltype.keyboard.core.CoreConfig
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Exercise nondefault settings on a clean sample profile in a fresh process. */
class SettingsTest {
    @Test fun optionalFormatting() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(app.packageName == "jp.awai.ime.debug")
        val config = CoreConfig(File(app.noBackupFilesDir,"sample_core"))
        check(!config.file.exists()) { "This test requires the default, isolated sample profile." }
        try {
            assertTrue(config.set(CoreConfig.ENGLISH_AFTER_SPACE,false))
            assertTrue(config.set(CoreConfig.SOFTWARE_NAMES,false))
            assertTrue(config.set(CoreConfig.LIVE_CONVERSION,false))
            val engine = Engine.get(app,true)
            val out = File(app.filesDir,"settings.tsv")
            out.writeText("keys\tlive\tactual\n")
            Replay(engine).use { runner ->
                fun run(keys:String): Outcome {
                    val row = runner.run(Example("check","設定","text",keys,"unused"))
                    out.appendText("$keys\t${row.live}\t${row.actual}\n")
                    return row
                }
                val mixed = run("slackdeokuru")
                val word = run("take a break")
                val kana = run("nihongo")
                assertTrue(mixed.live.startsWith("slack"))
                assertFalse(word.actual.startsWith("take "))
                assertEquals("にほんご",kana.live)
            }
        } finally {
            if (config.file.exists()) check(config.file.delete())
        }
    }
}
