# あわい 0.2.0　変更点とライセンス

## 0.2.0（2026年12月29日）

- ホーム、初期設定、試し書き、辞書、変換チェック、ヘルプを共通の配色とドットの図柄で統一しました。例文は左右のスワイプまたは矢印で切り替えられます。
- 文字キーの角を丸め、操作キーをカプセル形にしました。キーの間の余白もタップ領域に含めています。右下の赤いキーは、入力中には確定、確定後には改行・検索・送信など、その欄に合った動作を示します。
- ホームとキーボードの配色を連動させました。入力設定のプレビューはキーボード本体と同じレイアウトを使います。Android 15以降で3ボタン表示の領域を確保する場合、システムのボタンの背景は端末の配色を使います。
- キーボードツールから数字の行、キーの背景、振動を切り替えられます。新しい初期設定では数字の行はオフです。数字の行を隠していても最上段の文字キーを長押しして数字を入力できます。
- 候補の更新と文字種や文節のボタン操作が重なるとタップが取り消される問題を修正しました。候補一覧を開閉する矢印も更新時に残ります。
- アプリアイコンや記号はこのプロジェクト用に作成しました。NothingやGboardの配布物やロゴは使用していません。
- アプリID、署名証明書、辞書の形式、変換エンジン、権限は維持しました。前版の配布APKからは設定とユーザー辞書を残して更新できます。

## 0.1.0（2026年12月28日）

2026年12月28日の非公式派生版です。アプリ名は「あわい」、リリース用パッケージは `jp.awai.ime`、デバッグ用は `jp.awai.ime.debug` です。Meltypeの公式版と同じアプリを上書きすることはありません。公式開発元による配布、承認、動作保証はありません。

12月29日に別の場所での再ビルド用に `tools/build-engine.sh` の仮想パスを固定し、`tools/verify-rebuild.py` で署名前後のAPKの内容を照合できるようにしました。0.1.0の変換記録は初回の測定値として保持し、0.2.0の再測定分は別に収録しています。

## 由来と版の固定

| 部分 | 出典と識別子 |
| --- | --- |
| 日英判定、変換セッション、語彙、Android連携、Mozcの呼び出し | [Meltypeの公開ソース](https://github.com/meltype/Meltype/tree/25f4a1f91c0fea1f25644b5b2d8d18b59966aae9)　`25f4a1f91c0fea1f25644b5b2d8d18b59966aae9`。コアのビルド用表記は 1.9.0-rc.2 |
| 参考比較用Androidプレビュー | [android-v0.1.0-preview.1](https://github.com/meltype/Meltype/releases/tag/android-v0.1.0-preview.1)　`d5c8e4d89a65fce9c980dec235001e00fb7fbf30`。アプリID `app.meltype.keyboard`、versionCode 3511 |
| Mozcエンジンと辞書 | [Mozcのソース](https://github.com/google/mozc/tree/a069a88d4cb5c011de0f9aebb6c149a1c808d904)　`a069a88d4cb5c011de0f9aebb6c149a1c808d904`。公開プレビューに含まれるOSS版の2つの libmozc.so、mozc.data、MOZC_NOTICES.txt を同一のまま使用 |
| Android向けの先行実装 | [試作PR #621](https://github.com/meltype/Meltype/pull/621) と [統合PR #1149](https://github.com/meltype/Meltype/pull/1149)。由来は上流リポジトリに記載 |

参考APKの SHA-256 は `a4e46a6cbae6d0e70cd1867e2964cee48876813e01d97b1c9b9a38ee6ee5fe73` です。参考APKの署名証明書 SHA-256 は `78449db8f2e32c737c60ed75da3f285638f5e8b06387613326a6dbbf819c6533` です。これはあわいの署名とは異なります。あわいの署名とファイルのハッシュは [apk.json](../verification/apk.json) を参照してください。

[出典と取得先の記録](../verification/provenance.json) と、[比較したファイルの一覧](../verification/upstream-files.tsv) も同梱しています。一覧は上流から取り込んだ部品を対象にしています。アプリ独自の画面や検証コードは別に作成しています。

## この配布物の範囲

- `app/src/main/kotlin/jp/awai/ime` のAndroidサービス、表示、独自のキー操作、オンボーディング、設定、ユーザー辞書画面、プライバシー説明、固定例チェックとその管理を新規に作成しました。アイコン、配色、名前とアプリIDも独立しています。
- 上流のAndroidアプリから、コアとの通信、入力欄・編集・キー割り当て、Mozcとの接続など、必要な部品を取り込みました。上流のアプリ本体、設定画面、アップデーター、クリップボード履歴を組み込んでいません。
- `engine/src` のC#コアとC API、`engine/android` のJNIブリッジからAndroid向けライブラリを再ビルドしました。公式プレビューの libMeltypeNative.so と libmeltype_jni.so は、別プロジェクトでの比較にのみ用いました。
- `engine/dictionaries`、`engine/native/mozc` とMozcのプロトコル定義を同梱しています。Mozcの独立した上流リポジトリとBazel依存物は、ソースからの再ビルド時にスクリプトが取得します。
- `editor-test` の独立した入力欄、計測用テスト、例文、記録、集計・配布用ツールを追加しました。テスト用アプリ、計測用の打鍵収集処理、開発用コマンドラインプログラムはリリースAPKに含めません。

## 上流コードを変更した主な箇所

すべて2026年12月28日の変更です。変更内容を該当ファイルのコメントにも記しています。

| ディレクトリまたはファイル | 主な変更点 |
| --- | --- |
| Meltype.Core/Detection/ReadingLattice.cs | 日本語の助詞に接する長い固有名詞が、同じコストの分割で崩れる場合を調整 |
| Meltype.Core/Conversion/KeyReader.cs | アポストロフィを伴う「ん」の判定を追加 |
| Meltype.Core/Conversion/TypedEnglish.cs、TextEnv.cs、JapaneseProductNames.cs | 英語の文脈を守りながら、隣接する日本語と辞書条件からソフトウェア名の追加補正を選択 |
| Meltype.Core/Composition/TypingKeys.cs、CompositionContext.cs、CompositionScene.cs、TypingPresentation.cs | 未確定の行頭語と空白の再判定。日本語の助詞と英単語の始まりが重なる場合を保留 |
| Meltype.Core/Conversion/LiveConversion.cs、ConversionEnv.cs、Composition/CompositionOutput.cs、CompositionView.cs、SessionResult.cs | ライブ変換が未完了かをAndroid側へ伝え、直後の確定を制御 |
| Meltype.Core/Config/Settings.cs | 追加の判定設定、入力ログ・学習・履歴などの無効化 |
| Meltype.Core.DevTools/Program.cs、Quality.cs | 表記補正をオフにした試験と、詳細行の出力。上流の期待値は維持 |
| app/meltype/keyboard/core の CoreConfig、CoreInputAdapter、CoreMozcCallbacks、CaretWatch、ImeJson | 設定、入力先への反映、選択位置の追跡、変換待ちの読取、アプリ固有の依存関係を整理 |
| mozc の MozcEngine.kt | 初回コピー、端末内の通常用と固定例用の領域を分離 |
| tools/build-mozc.sh、Gradle定義、AndroidManifestなど | 配置に合わせて参照パス、モジュール、アプリID、権限、配布設定を変更 |

## 再配布と表示

本プログラムは [GNU General Public License v3 以降](../LICENSE) で提供します。無保証です。バイナリを再配布する場合は、この版に対応するソース、ビルドおよびインストールに関する情報、著作権、変更点、各依存ライセンスの条件も確認してください。署名用の秘密鍵は含めていません。独自の鍵によるビルドとインストールの手順は [BUILD.md](BUILD.md) にあります。

- Meltype, Copyright (C) 2026 雪代 / Yukishiro and Meltype Contributors. Android版には ninjin0802、KoheiTakada ほかの貢献が含まれます。
- [あわいの表示](../app/src/main/assets/AWAI.txt)、[Androidの第三者表示](../app/src/main/assets/THIRD-PARTY-NOTICES.md)、[コアと辞書の第三者表示](../app/src/main/assets/CORE-NOTICES.md)
- [Mozcのライセンスとクレジット](../mozc/src/main/assets/MOZC_NOTICES.txt)。BSD 3-Clauseのほか、辞書の一部にNAISTとICOTの条件があります。
- [ランタイムライセンス](../app/src/main/assets/LICENSE.txt)、[第三者ライセンス](../app/src/main/assets/ThirdPartyNotices.txt)、[Apache License 2.0](../app/src/main/assets/APACHE.txt)。Gradle Wrapperも同梱します。

上流の表示は原文を保っているため、本アプリに含めない他OSや任意機能の記載を含む場合があります。
