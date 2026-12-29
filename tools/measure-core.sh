#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# All files go into a new measurement directory, never over release evidence.
set -euo pipefail
cd "$(dirname "$0")/.."
dir=engine/src/Meltype.Core.DevTools
dst="${1:-build/results/core}"
mkdir -p "$dst"
dotnet build -c Release "$dir"
core="$dir/bin/Release/net11.0/Meltype.Core.DevTools.dll"
dotnet "$core" --eval > "$dst/awai-core.txt"
dotnet "$core" --eval-preserve-case > "$dst/preserve-core.txt"
dotnet "$core" --eval-rows > "$dst/awai-core.jsonl"
dotnet "$core" --eval-rows --preserve-case > "$dst/preserve-core.jsonl"
tail -n+2 verification/spaces.tsv | cut -f2 | dotnet "$core" --judge-only --repro > "$dst/awai-spaces.txt"
tail -n+2 app/src/androidTest/assets/boundaries.tsv | cut -f4 | dotnet "$core" --judge-only --repro > "$dst/awai-boundaries.txt"
head -1 "$dst/awai-core.txt"
head -1 "$dst/preserve-core.txt"
wc -l "$dst"/{awai,preserve}-core.jsonl
