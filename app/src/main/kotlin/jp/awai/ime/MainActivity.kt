// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.*
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlin.math.abs

internal enum class Setup { ENABLE, CHOOSE, READY }

internal fun setup(context: Context): Setup {
    val manager = context.getSystemService(InputMethodManager::class.java)
    val target = manager.enabledInputMethodList.firstOrNull { it.packageName == context.packageName }
        ?: return Setup.ENABLE
    val current = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
    return if (target.id == current) Setup.READY else Setup.CHOOSE
}

internal class MainActivity : Screen() {
    private var last: Setup? = null
    private var exampleNumber = 0
    private var pad: EditText? = null
    private val examples = listOf(
        "kyouhagoogledekensaku" to "今日はGoogleで検索",
        "ashitanomeetingwotsuika" to "明日のmeetingを追加",
        "I want to go to the park" to "I want to go to the park",
        "take a break" to "take a break",
        "take wo" to "竹を"
    )
    private data class Preview(val index: Int, val draft: String, val cursor: Int)
    // Retain the draft for theme and orientation changes only, never saved instance state.
    override fun onRetainNonConfigurationInstance(): Any =
        Preview(exampleNumber,pad?.text?.toString().orEmpty(),pad?.selectionStart ?: 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        exampleNumber = (lastNonConfigurationInstance as? Preview)?.index ?: 0
        header.add(Wordmark(this,p),116,32,left=3)
        header.stretch()
        header.add(roundTool(if (p.dark) Symbol.SUN else Symbol.MOON,
            if (p.dark) "ライトに切り替える" else "ダークに切り替える") {
            prefs().edit().putInt("tone", if (p.dark) 1 else 2).apply()
            recreate()
        },44,44)
        header.add(roundTool(Symbol.SETTINGS,"入力設定") { open(OptionsActivity::class.java) },44,44,left=9)
    }

    override fun onResume() {
        super.onResume()
        update()
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) update()
    }

    private fun update() {
        val state = setup(this)
        if (state == last) return
        val retained = if (last == null) lastNonConfigurationInstance as? Preview else null
        last = state
        writingCard = null
        pad = null
        body.removeAllViews()
        example()
        if (state == Setup.READY) writingPad(retained) else setupCard(state)
        section("ツール",20)
        val dictionary = tile(true,"ユーザー辞書","単語を登録・編集") { open(DictionaryActivity::class.java) }
        val check = tile(false,"変換チェック","151件の例文でテスト") { openCheck() }
        if (resources.configuration.fontScale > 1.28f || resources.configuration.screenWidthDp < 335) {
            body.add(entry(Symbol.BOOK,"ユーザー辞書","単語を登録・編集") { open(DictionaryActivity::class.java) })
            body.add(entry(Symbol.LAB,"変換チェック","151件の例文でテスト") { openCheck() },top=10)
        } else {
            body.add(row().apply {
                add(dictionary,0,WRAP,1f)
                gap(11)
                add(check,0,WRAP,1f)
            })
        }
        body.add(entry(Symbol.INFO,"使い方とプライバシー") { open(AboutActivity::class.java) },top=11)
        if (state == Setup.READY) {
            body.add(label("ほかのキーボードを選ぶ",14,p.sub,true).apply {
                gravity = Gravity.CENTER
                background = touch(Color.TRANSPARENT,24,p.ripple)
                tappable { picker() }
            },FILL,50,top=6)
        }
        scroll.scrollTo(0,0)
    }

    private fun tile(dictionary: Boolean, name: String, detail: String, action: () -> Unit) = column().apply {
        background = touch(p.paper,23,p.ripple)
        setPadding(dp(16),dp(16),dp(14),dp(15))
        add(row().apply {
            add(MatrixTile(context,dictionary,p),50,31)
            stretch()
            add(icon(Symbol.EXPAND,p.sub,19),22,31)
        })
        add(label(name,16,p.text,true),top=14)
        add(label(detail,12,p.sub),top=4)
        contentDescription = "$name、$detail"
        tappable(action)
    }

    // The isolated sample runner must not depend on a stale preferences cache.
    private fun openCheck() {
        startActivity(Intent(this,CheckActivity::class.java).putExtra("tone",prefs().getInt("tone",0)))
    }

    private fun example() {
        val frame = Ribbon(this)
        frame.background = shape(p.hero,26,if (p.dark) p.line else 0)
        frame.clipToOutline = true
        val panel = column().apply { setPadding(dp(19),dp(18),dp(15),dp(16)) }
        val counter = mono("",11,0xffbdbdbf.toInt())
        fun display(low: Int,high: Int,mono: Boolean = false) =
            (if (mono) mono("",14,0xffc5c5c8.toInt()) else label("",23,Color.WHITE,true)).apply {
                isSingleLine = true
                setAutoSizeTextTypeUniformWithConfiguration(low,high,1,TypedValue.COMPLEX_UNIT_SP)
                ellipsize = TextUtils.TruncateAt.END
            }
        val typed = display(10,15,true)
        val output = display(12,24).apply { accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE }
        fun cycle(delta: Int) {
            exampleNumber = (exampleNumber + delta + examples.size) % examples.size
            val (keys, text) = examples[exampleNumber]
            counter.text = String.format(java.util.Locale.ROOT,"%02d / %02d",exampleNumber+1,examples.size)
            typed.text = keys
            output.text = text
            if (delta != 0) {
                for (v in listOf(typed,output)) {
                    v.animate().cancel()
                    v.translationX = dp(9)*delta.toFloat()
                    v.alpha = .56f
                    v.animate().translationX(0f).alpha(1f).setDuration(170).start()
                }
            }
        }
        panel.add(row().apply {
            add(View(context).apply { background=shape(p.signal,5) },8,8,right=7)
            add(label("日英自動入力",13,Color.WHITE,true),WRAP,WRAP)
            add(counter,WRAP,WRAP,left=12)
        })
        panel.add(row().apply {
            add(column().apply {
                add(typed,FILL,25)
                add(output,FILL,37,top=1)
            },0,WRAP,1f,right=7)
            add(tool(Symbol.RIGHT,"次の入力例",p.hero) { cycle(1) }.apply {
                background = touch(Color.WHITE,24,0x30000000)
            },44,44,top=5)
        },top=36)
        cycle(0)
        frame.addView(panel,FrameLayout.LayoutParams(FILL,WRAP))
        frame.tappable { cycle(1) }
        var x = 0f
        var y = 0f
        frame.setOnTouchListener { v,event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x = event.x; y = event.y; v.isPressed = true }
                MotionEvent.ACTION_CANCEL -> v.isPressed = false
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    val dx = event.x - x
                    val dy = event.y - y
                    if (abs(dx)>dp(36) && abs(dx)>abs(dy)) cycle(if (dx<0) 1 else -1)
                    else if (abs(dx)<dp(16) && abs(dy)<dp(16)) v.performClick()
                }
            }
            true
        }
        body.add(frame)
    }

    private fun setupCard(state: Setup) {
        val first = state == Setup.ENABLE
        fun next() {
            if (first) {
                try { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                catch (_: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            } else picker()
        }
        body.add(card {
            add(label("キーボードを設定",20,p.text,true))
            fun step(number: Int, text: String, done: Boolean, active: Boolean) {
                add(row().apply {
                    val badge = if (done) icon(Symbol.CHECK,p.onPrimary,17) else
                        mono("0$number",13,if (active) p.onPrimary else p.sub).apply { gravity=Gravity.CENTER }
                    badge.background = shape(if (active || done) p.primary else p.subtle,18)
                    add(badge,32,32)
                    add(label(text,15,if (active) p.text else p.sub,active),0,WRAP,1f,left=12)
                    minimumHeight = dp(45)
                    if (active) tappable { next() }
                },top=if (number==1) 10 else 0)
            }
            step(1,"設定で「あわい」をオンにする",!first,first)
            step(2,"入力方法で「あわい」を選ぶ",false,!first)
            add(cta(if (first) "キーボード設定を開く" else "キーボードを選ぶ") { next() },top=14)
            add(row().apply {
                gravity = Gravity.CENTER
                add(icon(Symbol.LOCK,p.sub,15),16,22)
                add(label("通信権限なし・端末内で変換",12,p.sub),WRAP,WRAP,left=6)
            },top=12)
        },top=12)
    }

    private fun writingPad(retained: Preview?) {
        val edit = editor("ローマ字や英語で入力",multi = true).apply {
            contentDescription = "試し書き"
            background = null
            minHeight = dp(80)
            pad(1,10)
            textSize = 21f
            if (!retained?.draft.isNullOrEmpty()) {
                setText(retained?.draft)
                setSelection((retained?.cursor ?: 0).coerceIn(0,length()))
            }
        }
        pad = edit
        body.add(column().apply {
            setPadding(dp(18),dp(9),dp(15),dp(13))
            background = shape(p.paper,24)
            add(row().apply {
                add(label("試し書き",16,p.text,true),0,WRAP,1f)
                add(tool(Symbol.CLEAR,"消去",p.sub) { edit.text.clear() },40,40)
            })
            add(edit)
            add(View(context).apply { setBackgroundColor(p.line) },FILL,1,bottom=11,right=4)
            add(row().apply {
                add(icon(Symbol.LOCK,p.sub,14),16,20)
                add(label("ここに入力した文章は保存されません",12,p.sub),0,WRAP,1f,left=5)
            })
            setOnClickListener {
                edit.requestFocus()
                getSystemService(InputMethodManager::class.java).showSoftInput(edit,0)
            }
        }.also { writingCard = it },top=12)
    }

    private fun picker() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()
}
