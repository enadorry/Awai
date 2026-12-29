// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.*
import android.graphics.*
import android.os.Bundle
import android.provider.Settings
import android.text.*
import android.text.style.ForegroundColorSpan
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*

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
    private val examples = listOf(
        "kyouhagoogledekensaku" to "今日はGoogleで検索",
        "ashitanomeetingwotsuika" to "明日のmeetingを追加",
        "I want to go to the park" to "I want to go to the park"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        header.add(ImageView(this).apply {
            setImageResource(R.drawable.mark)
            background = shape(getColor(R.color.logo_back),13)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
        },40,40,left=8)
        header.add(label("あわい",23,p.text,true).apply { letterSpacing = .045f },0,FILL,1f,left=10)
        header.add(tool(Symbol.SETTINGS,"入力設定",p.text) { open(OptionsActivity::class.java) },48,48)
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
        last = state
        writingCard = null
        body.removeAllViews()
        example()
        if (state == Setup.READY) writingPad() else setupCard(state)
        section("ツール")
        body.add(entry(Symbol.BOOK,"ユーザー辞書","よく使う名前や言葉を登録") { open(DictionaryActivity::class.java) })
        body.add(entry(Symbol.LAB,"変換チェック","151件の例文を端末内でテスト") { open(CheckActivity::class.java) },top=9)
        body.add(entry(Symbol.INFO,"使い方とプライバシー") { open(AboutActivity::class.java) },top=9)
        if (state == Setup.READY) {
            body.add(label("ほかのキーボードを選ぶ",14,p.primary,true).apply {
                gravity = Gravity.CENTER
                tappable { picker() }
            },FILL,50,top=8)
        }
        scroll.scrollTo(0,0)
    }

    private fun example() {
        val frame = FrameLayout(this)
        frame.background = shape(p.mint,23)
        frame.clipToOutline = true
        frame.addView(object : View(this) {
            private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.primary
                alpha = if (p.dark) 35 else 25
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            override fun onDraw(c: Canvas) {
                for (i in 0..5) c.drawCircle(width+dp(4).toFloat(), -dp(7).toFloat(), dp(42+i*11).toFloat(),brush)
            }
        },FrameLayout.LayoutParams(FILL,FILL))
        val panel = column().apply { pad(18,15) }
        val counter = label("",13,p.primary,true)
        val typed = label("",15,p.sub).apply {
            typeface = Typeface.MONOSPACE
            setAutoSizeTextTypeUniformWithConfiguration(11,16,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            isSingleLine = true
        }
        val output = label("",23,p.text,true).apply {
            setAutoSizeTextTypeUniformWithConfiguration(13,25,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            isSingleLine = true
        }
        fun showExample() {
            val (keys, text) = examples[exampleNumber]
            counter.text = getString(R.string.count_pair, exampleNumber+1, examples.size)
            typed.text = keys
            output.text = SpannableString(text).also { rich ->
                for (span in Regex("[a-zA-Z]+").findAll(text))
                    rich.setSpan(ForegroundColorSpan(p.primary),span.range.first,span.range.last+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        panel.add(row().apply {
            add(View(context).apply { background=shape(p.coral,5) },9,9,right=8)
            add(label("日英自動入力",14,p.primary,true),0,WRAP,1f)
            add(counter,WRAP,WRAP,right=8)
            add(tool(Symbol.NEXT,"次の入力例",p.primary) {
                exampleNumber = (exampleNumber + 1) % examples.size
                showExample()
            }.apply { background=touch(p.paper,20,p.ripple) },38,38)
        })
        panel.add(typed,FILL,27,top=6)
        panel.add(output,FILL,40,top=1)
        showExample()
        frame.addView(panel,FrameLayout.LayoutParams(FILL,WRAP))
        body.add(frame)
    }

    private fun setupCard(state: Setup) {
        section("使い始める")
        body.add(card {
            fun step(number: Int, text: String, done: Boolean, active: Boolean) {
                add(row().apply {
                    val badge = if (done) icon(Symbol.CHECK,p.primary,18) else label(number.toString(),14,
                        if (active) p.onPrimary else p.sub,true).apply { gravity=Gravity.CENTER }
                    badge.background = shape(if (active) p.primary else if (done) p.mint else p.subtle,18)
                    add(badge,30,30)
                    add(label(text,16,if (active) p.text else p.sub,active),0,WRAP,1f,left=12)
                },top=if (number == 2) 14 else 0)
            }
            step(1,"設定で「あわい」をオンにする",state == Setup.CHOOSE,state == Setup.ENABLE)
            step(2,"入力方法で「あわい」を選ぶ",false,state == Setup.CHOOSE)
            val first = state == Setup.ENABLE
            add(cta(if (first) "キーボード設定を開く" else "キーボードを選ぶ") {
                if (first) {
                    try { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                    catch (_: ActivityNotFoundException) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                } else picker()
            },top=18)
            add(row().apply {
                add(icon(Symbol.LOCK,p.sub,16),18,24)
                add(label("通信権限なし。入力は端末内で処理。",12,p.sub),0,WRAP,1f,left=7)
            },top=12)
        })
    }

    private fun writingPad() {
        val edit = editor("ここでローマ字や英語を入力",multi = true)
        edit.contentDescription = "試し書き"
        body.add(card {
            add(row().apply {
                add(label("試し書き",18,p.text,true),0,WRAP,1f)
                add(label("消去",14,p.primary,true).apply {
                    gravity = Gravity.CENTER
                    background = touch(Color.TRANSPARENT,12,p.ripple)
                    tappable { edit.text.clear() }
                },52,38)
            })
            add(edit,top=8)
            add(label("候補の右端の矢印で英字やかなに戻せます。",13,p.sub),top=12)
        }.also { writingCard = it },top=16)
    }

    private fun picker() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()
}
