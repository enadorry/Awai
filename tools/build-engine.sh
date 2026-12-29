#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Awai, 2026-12-28. Rebuild the isolated Meltype runtime and the JNI wrapper.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?$ANDROID_NDK_HOME must point to NDK r28c}"
# Roslyn includes document paths in the portable PDB and deterministic module ID.
# Map source paths to the 0.1.0 reference prefix regardless of the checkout location.
# The right side is a virtual path. No files are read from it or written to it.
canonical_root=/workspace/Awai
if [[ -z "${PathMap:-}" && "$PWD" != "$canonical_root" ]]; then
  source_root="${PWD//=/==}"
  export PathMap="${source_root//,/,,}=$canonical_root"
fi
bash engine/android/tools/build-meltype-native.sh
case "$(uname -s)" in
  Linux) host=linux-x86_64 ;;
  Darwin) host=darwin-x86_64 ;;
  *) echo 'Linux or macOS required' >&2; exit 1 ;;
esac
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$host/bin"
for item in arm64-v8a:aarch64-linux-android x86_64:x86_64-linux-android; do
  abi=${item%:*}
  triple=${item#*:}
  dest="app/src/main/jniLibs/$abi"
  mkdir -p "$dest"
  cp "engine/android/app/prebuilt/$abi/libMeltypeNative.so" "$dest/"
  "$bin/${triple}26-clang++" -std=c++17 -O2 -shared -fPIC -static-libstdc++ -fvisibility=hidden \
    -Wl,-z,max-page-size=16384,-z,common-page-size=16384,-z,relro,-z,now,-soname,libmeltype_jni.so,--no-undefined \
    engine/android/app/src/main/cpp/meltype_jni.cpp -L"$dest" -lMeltypeNative -o "$dest/libmeltype_jni.so"
  "$bin/llvm-strip" --strip-unneeded "$dest/libmeltype_jni.so"
done
