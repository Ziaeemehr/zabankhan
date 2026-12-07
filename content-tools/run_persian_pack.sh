#!/usr/bin/env bash
set -euo pipefail
if [[ $# -ne 4 ]]; then echo "usage: $0 SOURCE OUT RANK_START RANK_END" >&2; exit 2; fi
source=$1 out=$2 rank_start=$3 rank_end=$4
script_dir=$(cd "$(dirname "$0")" && pwd)
python3 "$script_dir/improve_persian_pack.py" prepare "$source" "$out" "$rank_end" "$rank_start"
pids=()
for i in 0 1 2; do
  python3 "$script_dir/improve_persian_pack.py" worker "$out" "$i" >"$out/worker-$i.log" 2>&1 &
  pids+=("$!")
done
rc=0
for pid in "${pids[@]}"; do wait "$pid" || rc=1; done
[[ $rc -eq 0 ]] || exit "$rc"
python3 "$script_dir/improve_persian_pack.py" merge "$out"
