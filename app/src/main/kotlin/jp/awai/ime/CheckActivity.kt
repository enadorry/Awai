// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs in :samples, never in the IME. A single worker prevents overlapping native sessions,
 * even when the user rotates the device or immediately reopens the screen.
 */
internal class CheckActivity : Screen() {
    private val stop = AtomicBoolean(false)
    private val rows = mutableListOf<Outcome>()
    private lateinit var runButton: TextView
    private lateinit var score: TextView
    private lateinit var detail: TextView
    private lateinit var progress: DotMeter
    private lateinit var results: LinearLayout
    private lateinit var filter: CheckBox
    private lateinit var examples: List<Example>
    private var running = false
    private var matches = 0

    override fun palette() = Palette.of(this,intent.getIntExtra("tone",0))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("変換チェック")
        examples = Example.load(this)
        body.add(card {
            background = shape(p.hero,24,if (p.dark) p.line else 0)
            val dim = 0xffcacacf.toInt()
            add(row().apply {
                add(View(context).apply { background = shape(p.signal,5) },8,8,right=7)
                add(label("例文と表記が一致した件数",14,Color.WHITE,true),0,WRAP,1f)
            })
            score = label("未実行",30,Color.WHITE,true).apply {
                isSingleLine = true
                setAutoSizeTextTypeUniformWithConfiguration(16,32,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            add(score,FILL,46,top=9)
            progress = DotMeter(this@CheckActivity,p).apply { set(0,examples.size) }
            add(progress,FILL,14,top=8)
            detail = label("変換142件と直接入力の判定9件",13,dim)
            add(detail,top=7)
            runButton = cta("${examples.size}件をチェック") {
                if (running) {
                    stop.set(true)
                    runButton.isEnabled = false
                    runButton.text = "停止中…"
                } else begin()
            }
            add(runButton,top=15)
        })
        note("同梱の例文だけを初期設定で変換します。試し書きや普段の入力、ユーザー辞書は使いません。画面を閉じると結果は消えます。")
        note("表記の違いや別の意味の語も不一致に含みます。直接入力9件は入力欄の判定だけを確認します。実際のアプリでの正解率を示すものではありません。",9)
        filter = CheckBox(this).apply {
            text = "異なる結果だけ表示"
            setTextColor(p.text)
            minHeight = dp(48)
            textSize = 15f
            setOnCheckedChangeListener { _,_ -> summary() }
            visibility = View.GONE
        }
        body.add(filter,top=14)
        results = column()
        body.add(results,top=5)
        results.add(label("チェックする例文",15,p.text,true),top=14,left=4)
        examples.take(3).forEach { e ->
            results.add(card {
                add(mono(e.keys,13,p.sub))
                add(label(e.expected,17,p.text,true),top=5)
            },top=8)
        }
    }

    private fun begin() {
        results.removeAllViews()
        filter.visibility = View.GONE
        rows.clear()
        matches = 0
        running = true
        stop.set(false)
        progress.set(0,examples.size)
        score.text = "0 件"
        detail.text = "辞書を準備しています…"
        runButton.text = "停止"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        worker.execute {
            val success = try {
                Replay(Engine.get(applicationContext,true)).use { runner ->
                    for (example in examples) {
                        if (stop.get()) break
                        val record = runner.run(example)
                        runOnUiThread { if (!isDestroyed && !isFinishing) addResult(record) }
                    }
                }
                true
            } catch (_: Exception) { false } catch (_: LinkageError) { false }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                running = false
                runButton.text = "もう一度チェック"
                runButton.isEnabled = true
                detail.text = when {
                    !success -> "変換を開始できませんでした。再度お試しください。"
                    stop.get() -> "${rows.size} 件で停止しました"
                    else -> "完了　表記の違いが ${rows.size-matches} 件"
                }
                filter.visibility = View.VISIBLE
                summary()
            }
        }
    }

    private fun addResult(record: Outcome) {
        rows.add(record)
        if (record.matches) matches++
        score.text = getString(R.string.n_matches, matches, rows.size)
        progress.set(rows.size,examples.size)
        detail.text = getString(R.string.check_progress, rows.size, examples.size, record.example.group)
        results.removeAllViews()
        show(results,record)
    }

    private fun show(parent: LinearLayout, row: Outcome) {
        parent.add(card {
            background = shape(p.subtle,16)
            add(mono(row.example.id+"   "+row.example.keys,13,p.sub))
            add(label(row.actual.ifEmpty { "（空）" },17,p.text,true),top=6)
            if (!row.matches) add(label("想定　"+row.example.expected,14,p.danger),top=5)
            if (row.example.route.direct) add(label("直接入力の判定",12,p.sub),top=4)
        },bottom=7)
    }

    private fun summary() {
        results.removeAllViews()
        if (filter.isChecked && rows.isNotEmpty() && matches==rows.size) {
            results.add(label("異なる結果はありません。",14,p.sub),top=8,left=4)
        }
        for ((name, items) in rows.groupBy { it.example.group }) {
            val shown = items.filter { !filter.isChecked || !it.matches }
            if (shown.isEmpty()) continue
            val count = items.count { it.matches }
            results.add(disclosure(name,"一致  $count / ${items.size} 件") {
                setPadding(dp(9),0,dp(9),dp(3))
                shown.forEach { show(this,it) }
            },bottom=8)
        }
    }

    override fun onDestroy() {
        stop.set(true)
        super.onDestroy()
    }
    companion object { private val worker = Executors.newSingleThreadExecutor() }
}
