# ビルドと再検証

## まず実行する

ソースZIPを展開し、`settings.gradle.kts` のある `Awai` をAndroid Studioで開きます。JDK 17、Android SDK Platform 36、Build Tools 36.0.0、Platform Toolsを用意し、SDKの場所をAndroid Studioで設定するか `ANDROID_HOME` で指定します。以降はこのディレクトリを起点とするLinuxの例です。WindowsでのGradleコマンドは `gradlew.bat` に置き換えます。

```sh
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/36.0.0:$PATH"
./gradlew --version
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleRelease
```

Gradle 8.14.3、Android Gradle Plugin 8.13.0、Kotlin 2.2.20、Protobuf 4.36.2を使用します。初回のGradleと依存物の取得にはネットワークを使います。ランタイムのライブラリと辞書はソースZIPに同梱したため、この手順だけならNDKや.NET SDKは不要です。アプリの実行時には通信権限を使いません。

| ファイル | 用途 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | 自分のデバッグ用キーストアで署名されるデバッグ版。ID末尾は .debug |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | R8による最適化と縮小を行った未署名版。インストール前に署名が必要 |
| `app/build/reports/tests/testDebugUnitTest/index.html` | Kotlin/JVMの単体試験結果 |
| `app/build/reports/lint-results-debug.txt` | Android Lintの出力 |

検証対象はAndroid 8.0以降（API 26以上）で、arm64-v8a または x86_64 の64ビットアプリを実行できる端末です。compileSdk と targetSdk は36です。配布APKはプロジェクト用の鍵で署名済みです。再ビルド時は自分の鍵を使います。

### ソースZIPから配布APKの内容を照合する

配布APKとソースZIPを同じ場所に置き、ZIPを展開した直後の `Awai` で実行します。検証用スクリプトにはPython 3.10以降を使います。APKを端末にインストールせずに検査できます。

```sh
./gradlew :app:assembleRelease :app:testDebugUnitTest :app:lintDebug
python3 tools/inspect-apk.py ../Awai-0.2.0.apk
python3 tools/verify-rebuild.py ../Awai-0.2.0.apk
```

`inspect-apk.py` は配布APKの署名・権限・メタデータ・辞書・ライブラリと16 KBの配置条件を検査します。`verify-rebuild.py` は配布APKのSHA-256を版の記録と照合し、未署名のビルドで生成した全ファイルを展開後のバイト列で比較します。署名ブロックやZIPの圧縮表現は比較対象に含めず、配布APKだけにある3つの署名ファイルを除いています。テストの名前・成否・Lint結果も照合します。

0.2.0では、Gitの有無で変わるリビジョン情報の自動埋め込みをオフにしました。展開直後の再ビルドでは56ファイルが一致し、単体テスト73件が成功しました。`bash tools/measure-core.sh` の後に `verify-rebuild.py` に `--core` を付けると開発用試験の6ファイルも比較できます。[照合記録](../verification/evidence/rebuild.json) に各ハッシュを収録しました。同梱済みライブラリを使うGradleビルドと、次節のライブラリ自体の再生成は別の手順です。

### 自分の鍵で署名する

```sh
mkdir -p build/signed
keytool -genkeypair -keystore "$HOME/awai-test.p12" -storetype PKCS12 \
  -alias awai-test -keyalg RSA -keysize 3072 -validity 10000
zipalign -P 16 -f 4 app/build/outputs/apk/release/app-release-unsigned.apk build/signed/aligned.apk
apksigner sign --ks "$HOME/awai-test.p12" --ks-key-alias awai-test \
  --out build/signed/Awai-test.apk build/signed/aligned.apk
python3 tools/inspect-apk.py build/signed/Awai-test.apk
```

鍵の新規作成は初回だけです。パスワードはコマンドの問い合わせに入力し、鍵やパスワードをソースに置かないでください。署名が違う同一IDのアプリには上書きできません。別のエミュレーター、またはIDが異なるデバッグ版を使えます。登録済みの辞書がある端末では、アンインストールでデータが失われることに注意してください。

`inspect-apk.py` は署名v2/v3、ZIPとネイティブライブラリの16KB境界、2 ABIのライブラリ6本、SDK、権限、IME保護、バックアップ設定、辞書と同梱表示を検査します。実際の16KBページ端末での動作は別の試験です。通常は読み取り専用で、`--save` を付けた場合のみ同梱の検査結果を更新します。

## 変換エンジンを変更する場合

検証環境ではLinux x86_64、.NET SDK 11.0.101、Android NDK r28c（28.2.13676358）を使用しました。JNIブリッジはC++17、コアはNativeAOTで共有ライブラリにします。ネイティブのビルドに必要なLLVMツールはNDKに含まれます。NuGet依存物を取得できる環境で実行します。

```sh
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
dotnet --version
bash tools/build-engine.sh
./gradlew :app:assembleRelease :app:assembleDebug
bash tools/measure-core.sh
```

`tools/build-engine.sh` は `engine/android/tools/build-meltype-native.sh` からコアをビルドし、JNIをリンクして両ABIの `app/src/main/jniLibs` に配置します。C#を編集した場合は必ずこちらも実行してください。通常のGradleビルドは同梱済みバイナリの存在を検査して利用します。

2026年12月29日に別のディレクトリへソースZIPを展開して再検証しました。既定のC#コンパイラはソースファイルのパスを記録するため、展開場所を変えた最初の試行では2本の libMeltypeNative.so のハッシュが異なりました。ビルドスクリプトで Roslyn の `PathMap` を使って配布版と同じ仮想パスに統一したところ、ARM64とx86_64のコア・JNIの4ファイルすべてが配布版とバイト単位で一致しました。仮想パスへの書き込みはありません。再現時は独自の `PathMap` を設定せず、上記のSDKとNDKの版を使ってください。環境が異なる場合のバイト一致は保証されません。

`tools/measure-core.sh` はコアの開発用回帰試験を実行し、表記補正をオフにした比較と空白・境界の判定器テストも `build/results/core` に出力します。開発用の模擬変換器などを使うため、Androidでのかな漢字変換の成績とは別に扱います。元の判定器を比較するには、[対象リビジョン](https://github.com/meltype/Meltype/tree/25f4a1f91c0fea1f25644b5b2d8d18b59966aae9) を別ディレクトリに展開し、変更前の `src/Meltype.Core.DevTools` を同様にビルドします。比較対象は `--eval` と `--judge-only --repro` です。後者の標準入力は `verification/spaces.tsv` の第2列のうち、見出しを除いた72行です。

### Mozcの再取得

Mozcのバージョンは [MOZC_COMMIT](../mozc/MOZC_COMMIT) に固定しました。次のうちどちらかを使います。通常のビルドではこの手順も不要です。

- 署名版と同じ入力物を用意するには `python3 tools/prepare-mozc.py` を使います。公開APKのSHA-256を検査し、libmozc.so 2本、mozc.data、MOZC_NOTICES.txt だけを取り出します。検証済みのAPKが手元にあれば、そのパスを引数に指定できます。[入力物のハッシュ](../verification/mozc.sha256) を保存しています。
- 独立してソースから生成するには `bash tools/build-mozc.sh` を使います。Linux x86_64、git、curl、Python 3、C++コンパイラと十分な空き容量が必要です。Bazelisk、Mozc、NDK r29、依存物を取得し、辞書データも生成します。今回の配布物は上記のハッシュ照合済みの公開バイナリを使いました。Bazelからの全再生成は未検証です。独自ビルドの出力が同一バイト列にならない場合、配布時の入力物検査が不一致になるため、差分を精査してください。

## エミュレーターでの試験

初期設定のままの、試験専用のエミュレーターを使用します。試験中はほかの操作や同じ端末への別のinstrumentationを並行させないでください。実際の普段の入力や登録語を採取する必要はありません。例では `ANDROID_SERIAL` を試験機の値に読み替えます。

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest \
  :editor-test:assembleDebug :editor-test:assembleDebugAndroidTest
adb devices -l
export ANDROID_SERIAL=emulator-5554
adb install -r build/signed/Awai-test.apk
adb shell ime enable jp.awai.ime/.AwaiService
adb shell ime set jp.awai.ime/.AwaiService
adb shell settings put secure show_ime_with_hard_keyboard 1
bash tools/run-editor.sh
bash tools/run-emulator-checks.sh
AWAI_SKIP_INSTALL=1 bash tools/run-emulator-checks.sh appearance
python3 tools/check-sample-storage.py
AWAI_SKIP_INSTALL=1 AWAI_RESULT_DIR=build/results/second \
  bash tools/run-emulator-checks.sh samples controls spacing boundaries holdout
python3 tools/compare-run.py build/results/second
```

配布済みAPKを使う場合は、`adb install` の引数をそのファイルに変更します。インストールやIME選択は試験用エミュレーター内で行います。上記スクリプトは `ro.kernel.qemu` が1の端末に限定しています。テスト専用アプリは署名済みリリースに含まれません。

- `run-editor.sh` は選択中のあわいと別アプリのEditTextを使います。開始時は「日英自動」と送信キーを確認し、各行のキーの座標が400ミリ秒以上安定してから画面に押下・解放を送ります。配色切り替えや初回表示の途中に測った座標を使い続けるのを防ぎます。未確定範囲、確定、候補、文字種、削除、アプリ側の消去、各入力欄、英数固定から復帰、空白後の判定などを照合します。送信のテストはアプリ内の整数を1増やすだけです。IMEのUIテストではデバッグ版も選べます。
- `run-emulator-checks.sh` はデバッグ用IMEのテストプロセスを毎回起動するため、デバッグ版をIMEに選んだ状態では実行しません。引数を省くと全8組を実行します。出力は既定で `build/results/$ANDROID_SERIAL` に作ります。`AWAI_SKIP_INSTALL=1` はテストAPKが同じ版で、すでにインストール済みの場合だけ指定します。
- Kotlinの入力経路、非同期の確定、カーソル、英数配置、物理キーの割り当てなどはJUnitでも検査しています。実機での物理キーボード操作を網羅するものではありません。
- ユーザー向けアプリの「変換チェック」でも基本151件を実行できます。試験用プロセスで初期設定と同梱例文だけを使います。端末の負荷や変換が届く順序で表示や結果が変化する場合があります。

- 応用例で誤った漢字を候補から直す操作は、別途 `AWAI_SKIP_INSTALL=1 bash tools/run-emulator-checks.sh repairs` で確認できます。実行時は追加試験を含めた最新版のテストAPKを使います。打ち込んだ元のキー列と実際の手順を記録し、元の自動判定の成績には加えません。
- `tools/check-sample-storage.py` は試験後のデバッグ版の検証専用ディレクトリだけを参照します。コアのファイル名が設定スキーマのみであることと、指定版のMozcで作られる3ファイルの先頭12バイト以降に0以外のバイトがないことを調べます。テストが意図的に出力するJSONLやTSVとは別の領域です。通常用のプロファイル、入力欄やユーザー辞書は読みません。これだけで全ファイルやOS全体の保存動作を判断することはできません。

### 配布版の試験記録について

- 0.2.0のAndroid 8での測定は [初回](../verification/update-26-first/) と [最終](../verification/update-26/) の両方を保存しました。`compare-run.py` の比較対象は0.1.0のAndroid 8初回です。各例の `v020Actual26` と `v020Live26` は順に0.2.0最終の確定結果と確定直前の表示です。初回は `v020FirstActual26` と `v020FirstLive26` です。レポートの各例で「打鍵を比較する」から測定回を選べます。
- `appearance` は試験専用の設定領域に限定し、キーボードのビューを320 × 568、384 × 800、740 × 360、820 × 1150 dpの各条件で生成します。ライトとダークでキー高さ、数字の行、ツールの切り替え、辞書と設定への操作、パスワード欄の表示を照合します。`formatRefresh` は「カタカナ」を押している間に候補を更新し、ボタンを離したときにタップが1回だけ届くかを確かめます。候補を開閉する矢印も更新前後で同じビューか確認します。記録は [Android 8](../verification/results/appearance-26.tsv) と [Android 15](../verification/results/appearance-35.tsv) で確認できます。

- API 26では縦画面の試験に加え、エミュレーターを横向き（1240 × 640）にして同じ `run-editor.sh` を実行しました。[横画面の記録](../verification/results/editor-26-landscape.tsv) は未確定部分の開始位置を含めて縦画面の全28項目と一致しました。
- 0.1.0のAPI 26の初回とAPI 35の例文試験では、試験中に起動用シェルを更新したため、全5組の書き出し後にシェル末尾でエラーが出ました。各組のAndroidJUnitRunnerの成功、全行のキー列・期待表記・打鍵数と固定ファイルのハッシュは別途照合しています。更新後のシェルでもAPI 26で5組を再実行し、すべて同じ確定文字列になりました。
- `comparison.tsv` の correction は不一致になった例を直せた手順です。同じ順序の打鍵で候補選択に失敗した操作を含まず、確定文字列が期待表記と一致した試行だけから作っています。目標表記と比較する自動判定には使いません。

### プレビューのエンジンとの比較

```sh
python3 tools/reference/prepare.py
./gradlew -p build/reference :app:assembleDebug :app:assembleDebugAndroidTest
bash tools/reference/run.sh
```

準備スクリプトはタグのコミットとAPKのハッシュを照合します。オフラインの場合は、`reference.zip` と `reference.apk` を含むディレクトリを引数に指定します。ソースZIPはGitHubのcodeloadでコミットを指定したアーカイブです。run.sh の引数を省くと5組全部を検査します。個別に `samples`、`controls`、`spacing`、`boundaries`、`holdout` も指定できます。

このテストは公開プレビューの変換ライブラリ、タグ版のアダプター、テスト用のBaseInputConnectionを使います。公開当時の画面キーに合わせてキー解放通知を送りません。学習をオフにして同じ例文を再生します。あわいではキー解放も送り、直接入力の分岐を自前で行います。試験実装や辞書の時点に差があるため、公式製品全体の精度比較や、独自変更だけの因果効果を示す数値には使えません。

## データ形式と集計

```sh
python3 tools/report.py
```

Python 3.10以降の標準ライブラリのみで、同梱済みの記録を照合して `verification/report.html`、`comparison.tsv`、`metrics.json` を作り直します。再試験後は `python3 tools/compare-run.py build/results/second` で同梱版と比較できます。試行のフォルダー内に run-comparison.tsv と run-metrics.json が作られます。別の試行を基準にするには `--reference` にその出力フォルダーを指定します。誤って配布時の記録を上書きしないよう、新たな試験結果を自動で取り込む処理はありません。

| データ | 用途 |
| --- | --- |
| [基本](../app/src/main/assets/cases.tsv) | 151件。公式例3、日英混在48、日本語24、英語20、曖昧語16、数字混在12、文字列16、各種入力欄12 |
| [追加](../app/src/androidTest/assets/controls.tsv) | 36件。英語の普通名詞、記号など、アプリ名の再判定 |
| [空白](../app/src/androidTest/assets/spacing.tsv) | 英語40件は全文一致、日本語32件はASCII英字が残らないことだけを確認 |
| [境界](../app/src/androidTest/assets/boundaries.tsv) | 32件。英単語や助詞の曖昧性、「ん」とアポストロフィ。集計表では全件を全文一致で評価 |
| [応用](../app/src/androidTest/assets/holdout.tsv) | 60件。判定の調整後に作った新規のキー列。事前に入力と期待表記を固定し、得点のしきい値は設けず全文一致を記録 |
| `verification/results` | API 26の初回試行、試作段階の比較、署名版の両OSでのUI試験、コアの詳細データ |
| `verification/evidence` | instrumentationのログ、単体テスト、Lint、APK検査、開発用回帰試験 |
| `verification/repeat-26`、`replication-35` | API 26での反復とAPI 35での同一例文の再生 |
| `verification/development` | 開発中の別の試行。確定待ちや英数固定の修正前、同時にテストを行ったときの失敗など |

テストの `samples.jsonl` が同梱の `results/awai-26.jsonl` に対応します。その他の例文は `組名-26.jsonl` です。1行が1例です。id、group、field、keys、expected は固定入力の内容です。route が engine なら変換を使用し、direct なら分類後に打鍵をそのまま返します。directでは打鍵履歴や候補を作りません。直接入力の実際の編集は画面試験でも別に扱います。

- 比較表の passed と previewPassed は、それぞれあわいとプレビューの変換部が rule の基準を満たしたかを1または0で表します。different は確定文字列が違えば1、同じなら0です。直接入力9件はプレビューと比較せず、previewPassed と different は空欄にしています。組ごとの結果は `metrics.json` の paired にID別に保存します。
- steps は各打鍵の直後に得た「そこまでのキー列」と「確定部分を含む表示」の対です。atKey は対応する時点の変換待ちフラグと候補（上限12件）です。初期の試作とプレビューにはこの詳細欄がありません。
- live は最後の打鍵後に変換の通知が160ミリ秒途切れるまで、最長3秒待ち、もう一度更新したときの表示です。candidates はその時点の候補です。actual はEnter、必要に応じて残りの確定要求を送った最終結果です。これは [Replay.kt](../app/src/main/kotlin/jp/awai/ime/Replay.kt) のテスト手順で、画面キーでの確定保留のタイマーとは別です。
- editor の composingStart が0以上なら未確定、−1なら未確定領域なしです。Android 8.0/API 26と15/API 35のx86_64 AOSPエミュレーターで、ハードウェア仮想化を使わず試験しました。API 35はソフトウェア実行用に仮想時計を調整しています。実機の遅延や電力消費のベンチマークには使えません。

複数の組に同じ入力があるため、単純合算して利用者全体の正答率とすることはできません。成績には想定と違う同音語や表記ゆれも含みます。実機、サードパーティのすべてのエディター、16KBページ環境での互換性は継続して確認が必要です。


## 出典を照合し、配布物を再構成する

[出典ファイル一覧](../verification/provenance.json) には、公開ソースのコミット、タグ、公開APK、各ファイルのハッシュと取得先を記載しています。3ファイルを記載の名前でそろえた場合は `python3 tools/origins.py 入力ファイルのあるディレクトリ` で照合できます。コア、辞書、Android連携部など対象範囲の比較結果は [上流との差分一覧](../verification/upstream-files.tsv) にあります。あわい独自の画面など、対応する上流部品がないディレクトリは比較の対象外です。

署名済みの配布APKがあれば `python3 tools/package.py --apk 配布APKのパス` でハッシュを確認し、対応ソースZIP、ガイド、検証データZIP、比較表とハッシュ一覧を `build/package` に作ります。`--source-only` は署名なしでソースZIPとガイドを作る検査用のオプションです。ガイドのハッシュは常に verification/apk.json の版に対応します。自分の鍵で異なる版を配布する場合、古い版のデータを流用せず、署名、再試験、バージョン情報、表示の更新を先に行ってください。
