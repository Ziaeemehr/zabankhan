#!/usr/bin/env bash
# Generate a level's versioned lesson MP3s against the running XTTS service.
set -euo pipefail

if [[ $# -lt 3 || ${1:-} == --help ]]; then
    echo "Usage: $0 LEVEL PACK_OR_INDEX.json OUTPUT_DIR [--index] [--rate-percent N] [--url URL]"
    [[ ${1:-} == --help ]] && exit 0
    exit 2
fi

level=$1
input=$2
output=$3
shift 3
case "$level" in
    A1) rate=-5 ;;
    A2) rate=-3 ;;
    B1|B2|C1|C2) rate=0 ;;
    *) echo "Unsupported level: $level" >&2; exit 2 ;;
esac

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
exec "${PYTHON:-python3}" "$script_dir/synth_audio.py" "$input" "$output" \
    --level "$level" --varied --rate-percent "$rate" "$@"
