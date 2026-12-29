// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import app.meltype.keyboard.core.CoreConfig
import app.meltype.keyboard.core.coreDataDirectory

internal class OptionsActivity : Screen() {
    private val config by lazy { CoreConfig(coreDataDirectory(this)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("入力設定")
        section("変換",4)
        body.add(card {
            option("ライブ変換","入力中にかなを漢字に変換",CoreConfig.LIVE_CONVERSION,true)
            rule()
            option("空白の後で英語を再判定","行頭で take a break などと打つと、未確定の先頭の単語を英字に戻す",CoreConfig.ENGLISH_AFTER_SPACE,true)
            rule()
            option("アプリ名などの表記を整える","日本語と混ぜて打った android や slack を Android や Slack にする",CoreConfig.SOFTWARE_NAMES,true)
            rule()
            option("英単語の前後に空白","「今日は Google で検索」のように区切る",CoreConfig.SPACE_AROUND_ENGLISH,false)
            rule()
            option("数字の前後に空白","「明日 10 時」のように区切る",CoreConfig.SPACE_AROUND_NUMBERS,false)
            rule()
            toggle("全角スペース","日本語で空白を入れるときに使う",
                config.string(CoreConfig.SPACE_WIDTH) == CoreConfig.SPACE_WIDTH_FULL) {
                config.set(CoreConfig.SPACE_WIDTH, if (it) CoreConfig.SPACE_WIDTH_FULL else CoreConfig.SPACE_WIDTH_STANDARD)
            }
        })
        section("キーと表示")
        body.add(card {
            add(label("キーボードの色",16,p.text,true))
            segment("tone",0,listOf("端末に合わせる","ライト","ダーク"))
            add(label("キーの高さ",16,p.text,true),top=20)
            segment("height",1,listOf("低め","標準","高め"))
            add(android.view.View(this@OptionsActivity).apply { setBackgroundColor(p.line) },FILL,1,top=18,bottom=7)
            toggle("数字の行","横画面や高さの小さい画面では非表示",prefs().getBoolean("digits",true)) {
                prefs().edit().putBoolean("digits",it).apply()
                true
            }
            rule()
            toggle("キーの振動","タップしたときに軽く振動",prefs().getBoolean("haptic",true)) {
                prefs().edit().putBoolean("haptic",it).apply()
                true
            }
        })
        body.add(entry(Symbol.BOOK,"ユーザー辞書") { open(DictionaryActivity::class.java) },top=15)
        body.add(entry(Symbol.INFO,"使い方とプライバシー") { open(AboutActivity::class.java) },top=9)
        note("設定は次にキーボードを開くと反映されます。検証用の「変換チェック」は常に初期設定で実行します。")
    }

    private fun LinearLayout.segment(key: String, initial: Int, names: List<String>) {
        val row = row().apply { background = shape(p.subtle,14); pad(4,4) }
        fun draw(active: Int) {
            row.removeAllViews()
            names.forEachIndexed { index, name ->
                val current = index == active
                row.add(label(name,13,if (current) p.onPrimary else p.sub, true).apply {
                    gravity = Gravity.CENTER
                    isSelected = current
                    background = touch(if (current) p.primary else Color.TRANSPARENT,11,p.ripple)
                    minimumHeight = dp(42)
                    pad(1,6)
                    tappable {
                        prefs().edit().putInt(key,index).apply()
                        draw(index)
                    }
                },0,WRAP,if (key=="tone" && index==0) 1.55f else 1f)
            }
        }
        draw(prefs().getInt(key,initial))
        add(row,top=11)
    }

    private fun LinearLayout.option(name: String, note: String, key: String, default: Boolean) =
        toggle(name,note,config.boolean(key) ?: default) { config.set(key,it) }

    private fun LinearLayout.rule() = add(android.view.View(this@OptionsActivity).apply { setBackgroundColor(p.line) },FILL,1,top=7,bottom=7)

    private fun LinearLayout.toggle(name: String, note: String, active: Boolean, update: (Boolean) -> Boolean) {
        val control = Switch(this@OptionsActivity).apply {
            isChecked = active
            isClickable = false
            isFocusable = false
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val states = arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf())
            thumbTintList = ColorStateList(states,intArrayOf(p.primary,p.sub))
            trackTintList = ColorStateList(states,intArrayOf(p.pressed,p.line))
        }
        add(row().apply {
            background = touch(Color.TRANSPARENT,8,p.ripple)
            pad(0,6)
            add(column().apply {
                add(label(name,16,p.text,true))
                add(label(note,13,p.sub),top=4)
            },0,WRAP,1f,right=10)
            add(control,WRAP,WRAP)
            fun describe() { contentDescription = "$name、$note、" + if (control.isChecked) "オン" else "オフ" }
            describe()
            tappable {
                if (update(!control.isChecked)) {
                    control.isChecked = !control.isChecked
                    describe()
                } else message("設定を保存できませんでした")
            }
        })
    }
}
