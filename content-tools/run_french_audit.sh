#!/usr/bin/env bash
set -euo pipefail
if [[ $# -lt 1 || $# -gt 2 ]]; then echo "usage: $0 OUT [WORKERS]" >&2; exit 2; fi
out=$1 workers=${2:-3}
[[ $workers =~ ^[1-9][0-9]*$ ]] || { echo "WORKERS must be a positive integer" >&2; exit 2; }
script_dir=$(cd "$(dirname "$0")" && pwd)
pids=()
for ((i=0;i<workers;i++)); do
  python3 "$script_dir/audit_persian_dictionary.py" review "$out" --shard "$i/$workers" >"$out/worker-$i.log" 2>&1 &
  pids+=("$!")
done
rc=0
for pid in "${pids[@]}"; do wait "$pid" || rc=1; done
[[ $rc -eq 0 ]] || exit "$rc"
python3 "$script_dir/audit_persian_dictionary.py" apply "$out"
