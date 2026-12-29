// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.platform.app.InstrumentationRegistry
import app.meltype.keyboard.core.CoreChoice
import app.meltype.keyboard.core.ImeView
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Exercise real panel views with isolated preferences and no connection to a user's editor. */
class AppearanceTest {
    private fun find(view: View, name: String): View? {
        if (view.contentDescription?.toString() == name) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            find(view.getChildAt(i), name)?.let { return it }
        }
        return null
    }

    @Test fun toolbarAndLayout() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        check(app.packageName == "jp.awai.ime.debug")
        val storage = "appearance_test"
        val prefs = app.getSharedPreferences(storage, Context.MODE_PRIVATE)
        val results = mutableListOf("widthDp\theightDp\ttone\tkeyHeightDp\tdigitRow\ttools\tpassword\tformatRefresh")
        try {
            for ((w,h) in listOf(320 to 568, 384 to 800, 740 to 360, 820 to 1150)) {
                for (tone in listOf(1,2)) {
                    val config = Configuration(app.resources.configuration).apply {
                        screenWidthDp = w
                        screenHeightDp = h
                        fontScale = if (w == 320) 1.35f else 1f
                        orientation = if (w > h) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    }
                    val ctx = object : ContextWrapper(app.createConfigurationContext(config)) {
                        override fun getSharedPreferences(name: String?, mode: Int) = prefs
                    }
                    check(prefs.edit().clear().putInt("tone",tone).commit())
                    inst.runOnMainSync {
                        val events = arrayListOf<KeyAction>()
                        val panel = KeyboardPanel(ctx) { events.add(it) }
                        fun layout() {
                            panel.measure(View.MeasureSpec.makeMeasureSpec(ctx.dp(w),View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                            panel.layout(0,0,panel.measuredWidth,panel.measuredHeight)
                        }
                        fun tap(label: String) {
                            assertTrue("Missing $label", find(panel,label)?.performClick() == true)
                        }
                        fun reset(type: Int) {
                            panel.reset(Route.of(type),0)
                            panel.present(null,emptyList(),null,false,false,false,false)
                            layout()
                        }
                        reset(InputType.TYPE_CLASS_TEXT)
                        val keyHeight = if (w>h) 38 else 56
                        assertEquals(ctx.dp(keyHeight),find(panel,"q")?.height)
                        assertEquals(Palette(tone==2).keyboard,(panel.background as ColorDrawable).color)
                        assertNull(find(panel,"1"))
                        val initial = panel.height
                        tap("キーボードツール")
                        tap("数字の行、オフ")
                        tap("キーの背景、オン")
                        tap("キーの振動、オン")
                        assertNotNull(find(panel,"数字の行、オン"))
                        assertNotNull(find(panel,"キーの背景、オフ"))
                        assertNotNull(find(panel,"キーの振動、オフ"))
                        assertTrue(events.isEmpty())
                        tap("ユーザー辞書")
                        tap("入力設定")
                        assertEquals(listOf(KeyAction.Dictionary,KeyAction.Options),events)
                        tap("キーボードに戻る")
                        layout()
                        val digits = h >= 550
                        assertEquals(digits,find(panel,"1") != null)
                        assertEquals(digits,panel.height>initial)
                        assertNotNull(find(panel,"q"))
                        // A conversion result can arrive between DOWN and UP. Only the
                        // candidate list should change underneath the fixed controls.
                        val pending = ImeView("かな",false,null,typedKeys="kana",awaitingConversion=true)
                        panel.present(pending.copy(text="か",typedKeys="ka"),emptyList(),null,false,false,false,false)
                        layout()
                        val expand = checkNotNull(find(panel,"候補を広げる・文字種・文節"))
                        panel.present(pending,emptyList(),null,false,false,false,false)
                        assertSame(expand,find(panel,"候補を広げる・文字種・文節"))
                        tap("候補を広げる・文字種・文節")
                        layout()
                        val collapse = checkNotNull(find(panel,"キーボードに戻る"))
                        val target = checkNotNull(find(panel,"カタカナ"))
                        val rect = Rect(0,0,target.width,target.height)
                        panel.offsetDescendantRectToMyCoords(target,rect)
                        val start = SystemClock.uptimeMillis()
                        fun touch(action: Int) {
                            val e = MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,
                                rect.exactCenterX(),rect.exactCenterY(),0)
                            try { panel.dispatchTouchEvent(e) } finally { e.recycle() }
                        }
                        touch(MotionEvent.ACTION_DOWN)
                        assertTrue(target.isPressed)
                        panel.present(pending.copy(awaitingConversion=false),listOf(CoreChoice("仮名",0)),
                            0,false,false,false,false)
                        layout()
                        assertNotNull(find(panel,"仮名"))
                        assertSame(collapse,find(panel,"キーボードに戻る"))
                        assertSame(target,find(panel,"カタカナ"))
                        touch(MotionEvent.ACTION_UP)
                        assertEquals("Tap lost during candidate refresh",KeyAction.Format(0x76),events.last())
                        assertEquals(3,events.size)
                        assertNotNull(find(panel,"q"))
                        reset(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
                        assertNotNull(find(panel,"パスワード"))
                        assertNull(find(panel,"絵文字"))
                        assertNull(find(panel,"日英自動、タップで英数を固定"))
                        results.add("$w\t$h\t$tone\t$keyHeight\t$digits\tPASS\tPASS\tPASS")
                    }
                }
            }
            File(app.filesDir,"appearance.tsv").writeText(results.joinToString("\n",postfix="\n"))
        } finally {
            app.deleteSharedPreferences(storage)
        }
    }
}
