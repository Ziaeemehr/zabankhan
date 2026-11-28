#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VENDOR="$ROOT/iosApp/Vendor/onnxruntime"
HASH_FILE="$ROOT/iosApp/onnxruntime-ios.sha256"
TEMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TEMP_DIR"' EXIT

fetch_archive() {
  local component="$1"
  local url="https://download.onnxruntime.ai/pod-archive-onnxruntime-${component}-1.24.3.zip"
  local destination="$VENDOR/$component"
  local archive="$TEMP_DIR/onnxruntime-${component}-1.24.3.zip"

  local needs_fetch=0
  if [[ "$component" == c ]]; then
    [[ -d "$destination/onnxruntime.xcframework" ]] || needs_fetch=1
  else
    find "$destination/objectivec" -type f \( -name '*.m' -o -name '*.mm' \) -print -quit 2>/dev/null | grep -q . || needs_fetch=1
  fi

  if [[ "$needs_fetch" == 1 ]]; then
    curl -fL "$url" -o "$archive"
    mkdir -p "$TEMP_DIR/extracted-$component"
    unzip -q "$archive" -d "$TEMP_DIR/extracted-$component"
    mkdir -p "$(dirname "$destination")"
    rm -rf "$destination"
    mv "$TEMP_DIR/extracted-$component" "$destination"
  fi
  if [[ "$component" == c ]]; then
    [[ -d "$destination/onnxruntime.xcframework" && -d "$destination/Headers" ]] || { echo "Invalid extracted ONNX Runtime C archive" >&2; exit 1; }
  else
    [[ -d "$destination/objectivec" ]] || { echo "Invalid extracted ONNX Runtime ObjC archive" >&2; exit 1; }
  fi
}

fetch_archive c
fetch_archive objc

if [[ -f "$HASH_FILE" ]]; then
  for component in c objc; do
    expected="$(awk -v name="onnxruntime-${component}-1.24.3.zip" '$2 == name {print $1}' "$HASH_FILE")"
    [[ -n "$expected" ]] || { echo "Missing checksum for $component in $HASH_FILE" >&2; exit 1; }
    if [[ -f "$TEMP_DIR/onnxruntime-${component}-1.24.3.zip" ]]; then
      actual="$(shasum -a 256 "$TEMP_DIR/onnxruntime-${component}-1.24.3.zip" | awk '{print $1}')"
      [[ "$actual" == "$expected" ]] || { echo "Checksum mismatch for $component archive" >&2; exit 1; }
    fi
  done
else
  for component in c objc; do
    [[ -f "$TEMP_DIR/onnxruntime-${component}-1.24.3.zip" ]] || { echo "Both archives must be fetched before creating the pin file." >&2; exit 1; }
  done
  (cd "$TEMP_DIR" && shasum -a 256 onnxruntime-c-1.24.3.zip onnxruntime-objc-1.24.3.zip) > "$HASH_FILE"
  echo "Pinned ONNX Runtime archive SHA-256 values in $HASH_FILE:"
  cat "$HASH_FILE"
fi
