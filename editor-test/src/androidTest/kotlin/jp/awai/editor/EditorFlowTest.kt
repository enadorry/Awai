// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.editor

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.text.InputType.*
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Exercise the installed service over a real EditText. Only run in an isolated test emulator. */
class EditorFlowTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private lateinit var ui: UiAutomation
    private lateinit var activity: EditorTestActivity
    private lateinit var imePackage: String
    private var lastState = ""
    private val positions = mutableMapOf<String,Rect>()
    private val results = File(app.filesDir,"editor-flow.tsv")
    private fun main(task: () -> Unit) = inst.runOnMainSync(task)
    private fun content(): String {
        var output = ""
        main { output = activity.field.text.toString() }
        return output
    }
    private fun await(message: String, limit: Long = 50000, test: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + limit
        while (!test()) {
            if (SystemClock.uptimeMillis() >= until) throw AssertionError("$message. IME status $lastState")
            SystemClock.sleep(110)
        }
    }
    private fun targets(): Map<String,Rect> {
        // AOSP 8 caches descendants across IME toolbar replacements. setServiceInfo
        // clears the AccessibilityInteractionClient cache before API 33.
        if (android.os.Build.VERSION.SDK_INT >= 33) ui.clearCache() else ui.serviceInfo = ui.serviceInfo
        val windows = ui.windows
        val result = sortedMapOf<String,Rect>()
        var inspected = 0
        fun visit(node: AccessibilityNodeInfo) {
            val name = (node.contentDescription ?: node.text)?.toString()
            if (node.packageName == imePackage) {
                inspected++
                if (name != null && node.isClickable) {
                    val bounds = Rect().apply { node.getBoundsInScreen(this) }
                    if (!bounds.isEmpty) result[name] = bounds
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it) }
        }
        val types = windows.map { it.type }
        for (window in windows.sortedBy { it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
            window.root?.let { it.refresh(); visit(it) }
            if (result.isNotEmpty()) break
        }
        val state = "windows=$types nodes=$inspected keys=${result.size} letters=${result.containsKey("q")} auto=${result.keys.any { it.startsWith("日英自動") }}"
        if (state != lastState) android.util.Log.i("AwaiUiCheck", state)
        lastState = state
        return result
    }
    private fun locate(name: String): Rect {
        var pos: Rect? = null
        await("Key missing: $name") {
            val found = targets()
            pos = found[name]
            if (pos != null) positions.putAll(found)
            pos != null
        }
        return checkNotNull(pos)
    }
    private fun awaitInitialLayout() {
        // After a day/night change the IME can report its keys before Android
        // has applied the navigation bar inset. Do not cache a moving window.
        val anchors = listOf("q", "p", "a", "m", "送信")
        var previous = emptyList<Rect?>()
        var stableFrom = 0L
        await("Automatic input layout never settled") {
            val all = targets()
            val bounds = anchors.map { all[it] }
            val ready = bounds.none { it == null } && all.keys.any { it.startsWith("日英自動") }
            val now = SystemClock.uptimeMillis()
            if (!ready || bounds != previous) {
                previous = if (ready) bounds else emptyList()
                stableFrom = now
                false
            } else if (now - stableFrom < 400) {
                false
            } else {
                positions.clear()
                positions.putAll(all)
                true
            }
        }
    }
    private fun tap(name: String, cached: Boolean = true) {
        val rect = (if (cached) positions[name] else null) ?: locate(name)
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, rect.exactCenterX(),rect.exactCenterY(),0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(ui.injectInputEvent(event,true)) } finally { event.recycle() }
        }
    }
    private fun type(keys: String) {
        for (key in keys) {
            if (key.isUpperCase()) tap("シフト")
            tap(if (key==' ') "空白、左右に動かしてカーソル移動" else key.toString())
        }
    }
    private fun reset(type: Int = TYPE_CLASS_TEXT, options: Int = 0) {
        main { activity.reset(type, options) }
        positions.clear()
        SystemClock.sleep(650)
    }
    private fun expect(id: String, wanted: String, committed: Boolean = true) {
        var actual = ""
        var composing = -1
        try {
            await("Unexpected field for $id",24000) {
                main {
                    actual = activity.field.text.toString()
                    composing = BaseInputConnection.getComposingSpanStart(activity.field.editableText)
                }
                actual == wanted && if (committed) composing < 0 else composing >= 0
            }
        } finally {
            results.appendText("$id\t$wanted\t$actual\t$composing\n")
        }
    }

    @Test fun screenKeys() {
        val ime = android.provider.Settings.Secure.getString(app.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
        assertTrue("Select Awai in this test emulator", ime.substringBefore('/') in listOf("jp.awai.ime", "jp.awai.ime.debug"))
        imePackage = ime.substringBefore('/')
        ui = inst.uiAutomation
        ui.serviceInfo = ui.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        results.writeText("case\texpected\tactual\tcomposingStart\n")
        activity = inst.startActivitySync(Intent(app, EditorTestActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as EditorTestActivity
        try {
            awaitInitialLayout()
            type("kyouhagoogledekensaku")
            expect("live","今日はGoogleで検索",false)
            tap("確定",false)
            expect("commit","今日はGoogleで検索")
            assertEquals(0,activity.submitted)
            tap("送信",false)
            await("Editor action not delivered") { activity.submitted == 1 }
            results.appendText("send\t1\t${activity.submitted}\t-1\n")
            reset()
            type("ashitanomeetingwotsuika")
            // Same button position as the editor action, without waiting for the background converter.
            tap("送信")
            expect("immediate","明日のmeetingを追加")
            reset()
            type("hello world")
            await("English composition missing") { content() == "hello world" }
            var pending = false
            main { pending = BaseInputConnection.getComposingSpanStart(activity.field.editableText) >= 0 }
            if (pending) tap("送信") // The action key stays put when its label changes to 確定.
            expect("english","hello world")
            assertEquals(0,activity.submitted)
            tap("削除")
            expect("erase","hello worl")
            reset()
            type("nihongo")
            expect("before-restore","日本語",false)
            tap("候補を広げる・文字種・文節",false)
            tap("英字",false)
            tap("確定",false)
            expect("restore","nihongo")
            reset()
            type("kana")
            tap("候補を広げる・文字種・文節",false)
            tap("カタカナ",false)
            tap("確定",false)
            expect("katakana","カナ")
            reset()
            type("hashi")
            tap("空白、左右に動かしてカーソル移動")
            tap("候補を広げる・文字種・文節",false)
            tap("橋",false)
            expect("candidate","橋")
            reset()
            type("nihongo")
            main { activity.field.setText("") }
            SystemClock.sleep(650)
            type("neko")
            tap("確定",false)
            expect("external-clear","猫")
            reset(TYPE_CLASS_TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
            type("nihongo")
            tap("確定",false)
            expect("private","日本語")
            reset(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_PASSWORD)
            type("nihongo")
            expect("password","nihongo")
            assertTrue(targets().keys.none { it.startsWith("候補") })
            reset(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
            type("taro@example.com")
            expect("email","taro@example.com")
            reset(TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_URI)
            type("google.com")
            expect("url","google.com")
            reset(TYPE_CLASS_NUMBER or TYPE_NUMBER_VARIATION_PASSWORD)
            type("0123")
            expect("pin","0123")
            reset(TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_DECIMAL)
            type("12.34")
            expect("decimal","12.34")
            reset(TYPE_CLASS_PHONE)
            type("09012345678")
            expect("phone","09012345678")
            reset()
            tap("日英自動、タップで英数を固定",false)
            // Do not wait for a redraw. A mode change must not drop the next letter.
            type("nihongo")
            expect("literal","nihongo")
            tap("シフト")
            tap("a") // cached letter position, now capitalized
            type("bc")
            tap(",",false)
            tap(".")
            expect("shift-once","nihongoAbc,.")
            tap("英数、タップで日英自動に戻る",false)
            type("neko")
            tap("確定",false)
            expect("toggle-back","nihongoAbc,.猫")
            assertEquals(0,activity.submitted)
            reset()
            locate("日英自動、タップで英数を固定")
            tap("シフト")
            tap("i")
            type(" want to go to the park")
            await("English sentence missing") { content() == "I want to go to the park" }
            main { pending = BaseInputConnection.getComposingSpanStart(activity.field.editableText) >= 0 }
            if (pending) tap("確定",false)
            expect("english-sentence","I want to go to the park")
            assertEquals(0,activity.submitted)
            reset()
            tap("日英自動、タップで英数を固定",false)
            type("abc")
            expect("literal-before-reset","abc")
            val cases = listOf(
                Triple("english-after-space","take a break","take a break"),
                Triple("japanese-particle","take wo","竹を"),
                Triple("japanese-continuation","sore deii","それでいい"),
                Triple("english-word","a world away","a world away"),
                Triple("mixed-application","figmadedezain","Figmaでデザイン")
            )
            for ((id, keys, wanted) in cases) {
                reset()
                locate("日英自動、タップで英数を固定")
                type(keys)
                await("No composing span for $id") {
                    main { pending = BaseInputConnection.getComposingSpanStart(activity.field.editableText) >= 0 }
                    pending
                }
                tap("確定",false)
                expect(id,wanted)
                assertEquals(0,activity.submitted)
            }
        } finally {
            main {
                activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .hideSoftInputFromWindow(activity.field.windowToken,0)
                activity.finish()
            }
        }
    }
}
