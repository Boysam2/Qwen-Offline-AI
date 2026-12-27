#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/third_party/llama.cpp"
PIN="3c13a6e30951f860e91391cc898ed1407daa3c73" # upstream b13731 snapshot
mkdir -p "$ROOT/third_party"
if [[ -d "$DEST/.git" ]]; then
  git -C "$DEST" fetch --depth 1 origin "$PIN"
  git -C "$DEST" checkout --detach "$PIN"
else
  git clone --filter=blob:none https://github.com/ggml-org/llama.cpp.git "$DEST"
  git -C "$DEST" fetch --depth 1 origin "$PIN"
  git -C "$DEST" checkout --detach "$PIN"
fi
printf '\nllama.cpp pinned commit: '
git -C "$DEST" rev-parse HEAD
