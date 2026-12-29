// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import app.meltype.keyboard.dictionary.*
import java.util.concurrent.Executors

internal class DictionaryActivity : Screen() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var reading: EditText
    private lateinit var word: EditText
    private lateinit var save: TextView
    private lateinit var cancel: TextView
    private lateinit var error: TextView
    private lateinit var list: LinearLayout
    private var target: UserWord? = null
    private var busy = false

    // Drafts can survive rotation and a theme change, but never enter saved instance state.
    private data class Draft(val reading: String, val word: String, val target: UserWord?)
    override fun onRetainNonConfigurationInstance(): Any? =
        if (busy && !save.isEnabled && target != null) null
        else Draft(reading.text.toString(),word.text.toString(),target)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("ユーザー辞書")
        body.add(card {
            add(row().apply {
                add(MatrixTile(context,true,p),44,28)
                add(label("単語の登録・編集",17,p.text,true),0,WRAP,1f,left=12)
            },bottom=18)
            add(label("読み",14,p.text,true))
            reading = editor("例　あわい / awai").apply {
                // Accept raw romaji for conversion by TypedReading. Other IMEs may paste hiragana.
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_NEXT or
                    android.view.inputmethod.EditorInfo.IME_FLAG_FORCE_ASCII
                contentDescription = "読み。ひらがな、またはローマ字"
            }
            add(reading,top=8)
            add(label("変換したい言葉",14,p.text,true),top=15)
            word = editor("例　あわいキーボード")
            word.contentDescription = "変換したい言葉"
            add(word,top=8)
            error = label("",14,p.danger).apply { visibility=View.GONE; accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE }
            add(error,top=9)
            save = cta("単語を登録") { store() }
            add(save,top=16)
            cancel = cta("編集をやめる",false) { clear() }
            cancel.visibility = View.GONE
            add(cancel,top=8)
        })
        (lastNonConfigurationInstance as? Draft)?.let { draft ->
            reading.setText(draft.reading)
            word.setText(draft.word)
            target = draft.target
            if (target != null) {
                save.text = "変更を保存"
                cancel.visibility = View.VISIBLE
            }
        }
        note("読みはひらがなかローマ字で入力します。単語はこの端末だけに保存されます。登録した言葉をタップして編集できます。")
        section("登録した言葉")
        list = column()
        list.add(label("辞書を読み込んでいます…",14,p.sub))
        body.add(list)
        request(clearForm=false) { CoreUserDictionary.list(this) }
    }

    private fun store() {
        val chars = reading.text.toString().trim()
        val value = word.text.toString().trim()
        val editing = target
        if (chars.isEmpty() || value.isEmpty()) {
            showError("読みと言葉の両方を入力してください。")
            return
        }
        request {
            val normalized = TypedReading.toHiragana(this,chars)
            if (normalized == null) UserDictionaryResult(null,"読みを確認してください。")
            else if (editing == null) CoreUserDictionary.add(this,normalized,value)
            else CoreUserDictionary.edit(this,editing,normalized,value)
        }
    }

    private fun showError(text: String) {
        error.text = text
        error.visibility = View.VISIBLE
    }

    private fun request(clearForm: Boolean = true, call: () -> UserDictionaryResult) {
        if (busy) return
        busy = true
        save.isEnabled = false
        save.alpha = .5f
        worker.execute {
            val result = try { call() } catch (_: Exception) {
                UserDictionaryResult(null, CoreUserDictionary.UNAVAILABLE)
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                busy = false
                save.isEnabled = true
                save.alpha = 1f
                if (result.error != null || result.words == null) {
                    showError(result.error ?: CoreUserDictionary.UNAVAILABLE)
                    if (result.words == null) list.removeAllViews()
                } else {
                    if (clearForm) clear()
                    redraw(result.words)
                }
            }
        }
    }

    private fun clear() {
        reading.text.clear()
        word.text.clear()
        error.visibility = View.GONE
        target = null
        save.text = "単語を登録"
        cancel.visibility = View.GONE
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(word.windowToken,0)
        reading.clearFocus()
        word.clearFocus()
    }

    private fun redraw(words: List<UserWord>) {
        list.removeAllViews()
        if (words.isEmpty()) {
            list.add(label("登録した言葉はまだありません。",14,p.sub).apply {
                pad(14,22)
                gravity = Gravity.CENTER
                background = shape(p.paper,21)
            })
        }
        for (item in words) list.add(row().apply {
            background = shape(p.paper,21)
            add(column().apply {
                pad(16,14)
                background = touch(p.paper,21,p.ripple)
                add(label(item.word,17,p.text,true))
                add(label(item.reading,14,p.sub),top=3)
                tappable {
                    if (busy) return@tappable
                    target = item
                    reading.setText(item.reading)
                    word.setText(item.word)
                    save.text = "変更を保存"
                    error.visibility = View.GONE
                    cancel.visibility = View.VISIBLE
                    scroll.smoothScrollTo(0,0)
                }
            },0,WRAP,1f)
            add(tool(Symbol.TRASH,"${item.word}を削除",p.danger) {
                if (busy) return@tool
                AlertDialog.Builder(this@DictionaryActivity)
                    .setTitle("「${item.word}」を削除しますか？")
                    .setNegativeButton("キャンセル",null)
                    .setPositiveButton("削除") { _,_ -> request(clearForm = target == item) {
                        CoreUserDictionary.remove(this@DictionaryActivity,item)
                    } }.show()
            },48,48,right=6)
        },bottom=8)
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
