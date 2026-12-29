// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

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
    private lateinit var progress: ProgressBar
    private lateinit var results: LinearLayout
    private lateinit var filter: CheckBox
    private lateinit var examples: List<Example>
    private var running = false
    private var matches = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("変換チェック")
        examples = Example.load(this)
        body.add(card {
            add(label("例文と同じ表記になった件数",14,p.sub,true))
            score = label("未実行",28,p.text,true)
            add(score,top=9)
            progress = ProgressBar(this@CheckActivity,null,android.R.attr.progressBarStyleHorizontal).apply {
                max = examples.size
                progressTintList = android.content.res.ColorStateList.valueOf(p.primary)
            }
            add(progress,FILL,14,top=10)
            detail = label("変換142件と直接入力の判定9件",13,p.sub)
            add(detail,top=6)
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
            textSize = 14f
            setOnCheckedChangeListener { _,_ -> summary() }
            visibility = View.GONE
        }
        body.add(filter,top=14)
        results = column()
        body.add(results,top=5)
        examples.take(3).forEach { e ->
            results.add(card {
                add(label(e.keys,14,p.sub))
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
        progress.progress = 0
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
        progress.progress = rows.size
        detail.text = getString(R.string.check_progress, rows.size, examples.size, record.example.group)
        results.removeAllViews()
        show(results,record)
    }

    private fun show(parent: LinearLayout, row: Outcome) {
        parent.add(card {
            add(label(row.example.id+"   "+row.example.keys,13,p.sub))
            add(label(row.actual.ifEmpty { "（空）" },17,if (row.matches) p.primary else p.text,true),top=6)
            if (!row.matches) add(label("想定　"+row.example.expected,14,p.danger),top=5)
            if (row.example.route.direct) add(label("直接入力の判定",12,p.sub),top=4)
        },bottom=7)
    }

    private fun summary() {
        results.removeAllViews()
        for ((name, items) in rows.groupBy { it.example.group }) {
            val shown = items.filter { !filter.isChecked || !it.matches }
            if (shown.isEmpty()) continue
            val panel = column().apply { visibility = View.GONE }
            val count = items.count { it.matches }
            val heading = entry(Symbol.LAB,name,"一致  $count / ${items.size} 件") {
                if (panel.childCount == 0) shown.forEach { show(panel,it) }
                panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
            results.add(heading,bottom=7)
            results.add(panel)
        }
    }

    override fun onDestroy() {
        stop.set(true)
        super.onDestroy()
    }
    companion object { private val worker = Executors.newSingleThreadExecutor() }
}
