// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.app.AlertDialog
import android.os.Bundle
import android.widget.ScrollView

internal class AboutActivity : Screen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title("使い方とプライバシー")
        fun part(heading: String, text: String, expanded: Boolean = false) {
            body.add(disclosure(heading,expanded=expanded) {
                add(label(text,14,p.sub).apply { setLineSpacing(dp(4).toFloat(),1.03f) },
                    left=18,right=18,bottom=18)
            },bottom=8)
        }
        body.add(card {
            add(Wordmark(context,p),105,30)
            add(label("日本語も英語も同じキーで",19,p.text,true),top=13)
            add(mono("kyouhagoogledekensaku",14,p.sub),top=17)
            add(label("今日はGoogleで検索",21,p.text,true),top=4)
        },bottom=12)
        part("日英自動の使い方",
            "「日英自動」のままローマ字と英語を続けて打ちます。英語の後の空白は単語の区切り、日本語の後の空白は変換になります。「確定」を押すと文が決まります。",expanded=true)
        part("空白の後で英語を再判定",
            "行頭で take と打って空白を押すと「竹」と出ることがあります。そのまま a break と続けると英語に戻ります。日本語の候補を先に確定したいときは「確定」を押してください。この再判定は入力設定でオフにできます。")
        part("誤変換を直す",
            "候補は左右にスクロールできます。右端の下向き矢印をタップすると、ひらがな・カタカナ・英字を選べます。英語のまま入れたいときは、入力前に「日英自動」をタップして英数に固定できます。")
        part("文節を調整する",
            "空白を長押しすると、英単語で終わる文も変換できます。変換中は候補を広げて「前の文節」「次の文節」で移動し、「縮める」「伸ばす」で範囲を調整します。候補の選択でその文節まで確定します。")
        part("見た目とツールを変える",
            "文字を打ち始める前に、左上の四つの四角をタップします。数字の行、キーの背景、振動をすぐ切り替えられます。入力設定では高さを調整し、ライトとダークをプレビューできます。ホーム右上の月や太陽で配色を切り替えることもできます。")
        part("片手で操作する",
            "空白を左右に滑らせると、入力前はカーソルが動き、入力中は文節の長さが変わります。シフトの連続タップで大文字を固定、削除の長押しで連続削除できます。数字の行を隠したときは、最上段の文字を長押しして数字を入れられます。")
        part("キーボードを戻す",
            "入力中でなければ、地球儀のボタンか空白の長押しでAndroidのキーボード選択画面を開けます。Androidの設定からも変更できます。")
        section("データの扱い",12)
        part("入力内容を送信しません",
            "通信権限はありません。通常欄では文脈判定のため、未確定の文字と、直前の最大160文字・直後の最大20文字を一時的に使います。Android 8〜10では自分で確定した文だけを文脈にします。学習禁止の指定がある欄では周辺の文字を取得しません。",expanded=true)
        part("入力履歴は保存しません",
            "自動学習、打鍵ログ、クリップボード履歴はありません。設定と自分で登録した辞書はアプリ専用の領域に保存し、Androidのバックアップから除外します。パスワード、数値、メールアドレス、URLの指定がある欄は直接入力です。")
        part("検証は固定の例文だけ",
            "「変換チェック」は同梱の例文で初期設定の変換を試します。通常の入力、試し書き、登録した辞書は使いません。結果は画面を閉じると破棄します。")
        section("ソフトウェア情報")
        @Suppress("DEPRECATION")
        val version = packageManager.getPackageInfo(packageName,0).versionName
        part("あわい  $version",
            "Meltypeの公開ソースを利用した非公式の派生版です。日英判定にはMeltype Core、かな漢字変換にはMozcを使用します。\n\nMeltype © 2026 雪代 / Yukishiro、Meltype Contributors ほか。GPL v3以降。無保証です。",expanded=true)
        listOf(
            "あわいと同梱物" to "AWAI.txt",
            "GNU GPL v3" to "LICENSE",
            "Android向けライセンス" to "THIRD-PARTY-NOTICES.md",
            "Mozcと辞書" to "MOZC_NOTICES.txt",
            "Meltype Core" to "CORE-NOTICES.md",
            ".NET" to "LICENSE.txt",
            ".NETの第三者ライセンス" to "ThirdPartyNotices.txt",
            "Apache License 2.0" to "APACHE.txt"
        ).forEach { (name,asset) ->
            body.add(entry(Symbol.LINES,name) {
                val content = assets.open(asset).bufferedReader().use { it.readText() }
                val text = label(content,13,p.text).apply { pad(18,12); setTextIsSelectable(true) }
                AlertDialog.Builder(this).setTitle(name)
                    .setView(ScrollView(this).apply { setBackgroundColor(p.paper); addView(text) })
                    .setPositiveButton("閉じる",null).show()
            },bottom=7)
        }
    }
}
