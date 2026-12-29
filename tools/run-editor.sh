#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Keep the real keyboard in a separate, non-instrumented process. The target app
# is a local synthetic editor. Its SEND action only increments an integer.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated test emulator}"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || {
  echo 'Use a dedicated emulator.' >&2; exit 2;
}
active=$(adb shell settings get secure default_input_method | tr -d '\r')
[[ "$active" == jp.awai.ime/* || "$active" == jp.awai.ime.debug/* ]] || {
  echo 'Enable and select Awai in this test emulator first.' >&2; exit 2;
}
out="${AWAI_RESULT_DIR:-build/results/$ANDROID_SERIAL}"
mkdir -p "$out"
if [[ "${AWAI_SKIP_INSTALL:-0}" != 1 ]]; then
  adb install -r -t editor-test/build/outputs/apk/debug/editor-test-debug.apk
  adb install -r -t editor-test/build/outputs/apk/androidTest/debug/editor-test-debug-androidTest.apk
fi
adb shell am instrument -w -r -e class jp.awai.editor.EditorFlowTest \
  jp.awai.editor.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/editor.txt"
adb exec-out run-as jp.awai.editor cat files/editor-flow.tsv > "$out/editor.tsv"
cat "$out/editor.tsv"
grep -q 'OK (1 test)' "$out/editor.txt"
awk -F '\t' 'NR > 1 && ($2 != $3 || NF != 4) { fail=1 } END {exit (NR != 29 || fail)}' "$out/editor.tsv"
