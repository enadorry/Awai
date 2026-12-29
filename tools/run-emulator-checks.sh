#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Run the fixed inputs on an isolated Android emulator only. The active IME
# must not be jp.awai.ime.debug, which instrumentation restarts between runs.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated test emulator}"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || {
  echo 'Use an emulator dedicated to testing.' >&2; exit 2;
}
current=$(adb shell settings get secure default_input_method |tr -d '\r')
[[ "$current" != jp.awai.ime.debug/* ]] || {
  echo 'Select the system keyboard or the release build before this test.' >&2; exit 2;
}
out="${AWAI_RESULT_DIR:-build/results/$ANDROID_SERIAL}"
mkdir -p "$out"
if [[ "${AWAI_SKIP_INSTALL:-0}" != 1 ]]; then
  adb install -t -r app/build/outputs/apk/debug/app-debug.apk
  adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
fi
if [[ "$#" == 0 ]]; then set -- samples controls spacing boundaries holdout interactions dictionary settings; fi
failed=0
for suite in "$@"; do
  case "$suite" in
    samples|controls|spacing|boundaries|holdout) klass=CorpusTest; file="$suite.jsonl" ;;
    interactions|repairs) klass=InteractionTest; file="$suite.jsonl" ;;
    dictionary) klass=DictionaryTest; file=dictionary.tsv ;;
    settings) klass=SettingsTest; file=settings.tsv ;;
    appearance) klass=AppearanceTest; file=appearance.tsv ;;
    *) echo "Unknown suite $suite" >&2; exit 2 ;;
  esac
  echo "Running $suite on $ANDROID_SERIAL"
  adb shell am instrument -w -r -e suite "$suite" -e class "jp.awai.ime.$klass" \
    jp.awai.ime.debug.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/$suite.txt"
  adb exec-out run-as jp.awai.ime.debug cat "files/$file" > "$out/$file"
  wc -l "$out/$file"
  if ! grep -q 'OK (1 test)' "$out/$suite.txt"; then failed=1; fi
done
exit "$failed"
