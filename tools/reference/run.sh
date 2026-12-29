#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${ANDROID_SERIAL:?Set ANDROID_SERIAL to the dedicated test emulator}"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || {
  echo 'Use a dedicated emulator.' >&2; exit 2;
}
out="${AWAI_RESULT_DIR:-build/results/preview-$ANDROID_SERIAL}"
mkdir -p "$out"
if [[ "${AWAI_SKIP_INSTALL:-0}" != 1 ]]; then
  adb install -r -t build/reference/app/build/outputs/apk/debug/app-debug.apk
  adb install -r -t build/reference/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
fi
if [[ "$#" == 0 ]]; then set -- samples controls spacing boundaries holdout; fi
for suite in "$@"; do
  case "$suite" in
    samples) name=preview; count=151 ;;
    controls) name=preview-controls; count=36 ;;
    spacing) name=preview-spacing; count=72 ;;
    boundaries) name=preview-boundaries; count=32 ;;
    holdout) name=preview-holdout; count=60 ;;
    *) echo "Unknown suite $suite" >&2; exit 2 ;;
  esac
  echo "Running $name on $ANDROID_SERIAL"
  adb shell am instrument -w -r -e suite "$suite" -e class jp.awai.previewcheck.PreviewTest \
    jp.awai.previewcheck.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/$name.txt"
  grep -q 'OK (1 test)' "$out/$name.txt"
  adb exec-out run-as jp.awai.previewcheck cat "files/$name.jsonl" > "$out/$name.jsonl"
  [[ "$(wc -l < "$out/$name.jsonl")" == "$count" ]]
done
