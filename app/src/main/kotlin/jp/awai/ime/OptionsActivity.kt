// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.text.InputType
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.graphics.Color
import android.os.Bundle
import android.widget.*
import app.meltype.keyboard.core.CoreConfig
import app.meltype.keyboard.core.coreDataDirectory

internal class OptionsActivity : Screen() {
    private lateinit var preview: KeyboardPreview
    private val config by lazy { CoreConfig(coreDataDirectory(this)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("入力設定")
        preview = KeyboardPreview(this,p)
        body.add(preview)
        body.add(card {
            add(label("アプリとキーボードの配色",16,p.text,true))
            segment("tone",0,listOf("端末に合わせる","ライト","ダーク"))
            add(label("キーの高さ",16,p.text,true),top=20)
            segment("height",1,listOf("低め","標準","高め"))
            rule(16)
            fun setting(key: String, title: String, hint: String, initial: Boolean) {
                toggle(title,hint,prefs().getBoolean(key,initial)) {
                    prefs().edit().putBoolean(key,it).apply()
                    preview.refresh()
                    true
                }
            }
            setting("digits","数字の行","オフのときは最上段の文字を長押し。横画面や低い画面では常に非表示",false)
            rule()
            setting("keyFaces","キーの背景","文字ごとにキーの形を表示",true)
            rule()
            setting("haptic","キーの振動","タップしたときに軽く振動",true)
        },top=12)
        section("変換",20)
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
        body.add(entry(Symbol.BOOK,"ユーザー辞書") { open(DictionaryActivity::class.java) },top=15)
        body.add(entry(Symbol.INFO,"使い方とプライバシー") { open(AboutActivity::class.java) },top=9)
        note("設定は次にキーボードを開くと反映されます。検証用の「変換チェック」は常に初期設定で実行します。")
    }

    private fun LinearLayout.segment(key: String, initial: Int, names: List<String>) {
        val row = row().apply { background = shape(p.subtle,28); pad(4,4) }
        fun draw(active: Int) {
            row.removeAllViews()
            names.forEachIndexed { index, name ->
                val current = index == active
                row.add(label(name,13,if (current) p.onPrimary else p.sub, true).apply {
                    gravity = Gravity.CENTER
                    isSelected = current
                    background = touch(if (current) p.primary else Color.TRANSPARENT,24,0x40888888)
                    minimumHeight = dp(42)
                    pad(1,6)
                    tappable {
                        prefs().edit().putInt(key,index).apply()
                        if (key=="tone" && p.dark!=Palette.of(this@OptionsActivity).dark) {
                            recreate()
                        } else {
                            draw(index)
                            preview.refresh()
                        }
                    }
                },0,WRAP,if (key=="tone" && index==0) 1.55f else 1f)
            }
        }
        draw(prefs().getInt(key,initial))
        add(row,top=11)
    }

    private fun LinearLayout.option(name: String, note: String, key: String, default: Boolean) =
        toggle(name,note,config.boolean(key) ?: default) { config.set(key,it) }

    private fun LinearLayout.rule(space: Int = 7) = add(android.view.View(this@OptionsActivity).apply { setBackgroundColor(p.line) },FILL,1,top=space,bottom=7)

    private fun LinearLayout.toggle(name: String, note: String, active: Boolean, update: (Boolean) -> Boolean) {
        var checked = active
        val thumb = View(this@OptionsActivity)
        val control = FrameLayout(this@OptionsActivity).apply {
            addView(thumb,FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER_VERTICAL or Gravity.START))
        }
        fun paint(animate: Boolean) {
            control.background = shape(if (checked) p.accent else if (p.dark) p.utility else p.line,20)
            thumb.background = shape(if (checked || p.dark) Color.WHITE else p.sub,14)
            val offset = dp(if (checked) 23 else 3).toFloat()
            thumb.animate().cancel()
            if (animate) thumb.animate().translationX(offset).setDuration(140).start()
            else thumb.translationX = offset
        }
        paint(false)
        add(row().apply {
            background = touch(Color.TRANSPARENT,8,p.ripple)
            pad(0,7)
            add(column().apply {
                add(label(name,16,p.text,true))
                add(label(note,13,p.sub),top=4)
            },0,WRAP,1f,right=12)
            add(control,48,28)
            contentDescription = "$name、$note"
            isFocusable = true
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host,info)
                    info.className = Switch::class.java.name
                    info.isCheckable = true
                    if (android.os.Build.VERSION.SDK_INT >= 36) {
                        info.setChecked(if (checked) AccessibilityNodeInfo.CHECKED_STATE_TRUE
                                        else AccessibilityNodeInfo.CHECKED_STATE_FALSE)
                    } else {
                        @Suppress("DEPRECATION")
                        info.isChecked = checked
                    }
                }
            }
            setOnClickListener {
                if (update(!checked)) {
                    checked = !checked
                    paint(true)
                } else message("設定を保存できませんでした")
            }
        })
    }
}

/** Use the actual IME layout, scaled to fit. It holds no native engine or editable field. */
@android.annotation.SuppressLint("ViewConstructor")
private class KeyboardPreview(context: Context, p: Palette) : FrameLayout(context) {
    private val panel = KeyboardPanel(context) {}
    init {
        background = context.shape(p.keyboard,24)
        clipToOutline = true
        panel.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        contentDescription = "キーボードのプレビュー"
        panel.setOnApplyWindowInsetsListener(null)
        panel.setPadding(context.dp(5),0,context.dp(5),context.dp(8))
        panel.pivotX = 0f
        panel.pivotY = 0f
        addView(panel)
        refresh()
    }

    fun refresh() {
        panel.reset(Route.of(InputType.TYPE_CLASS_TEXT),EditorInfo.IME_ACTION_NONE)
        panel.present(null,emptyList(),null,false,false,false,false)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast(1)
        val full = context.dp(resources.configuration.screenWidthDp).coerceAtLeast(w)
        val scale = w.toFloat()/full
        panel.measure(MeasureSpec.makeMeasureSpec(full,MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED))
        panel.scaleX=scale
        panel.scaleY=scale
        setMeasuredDimension(w,(panel.measuredHeight*scale+.5f).toInt())
    }
    override fun dispatchTouchEvent(ev: MotionEvent) = false
}
