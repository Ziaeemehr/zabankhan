#!/usr/bin/env bash
# Start or resume docs/LESSONS-B1-PLAN.md. Clones the content repos next to this one when missing.
set -euo pipefail
cd "$(dirname "$0")/.."
for tool in git uv ffmpeg codex claude; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 1; }
done
for repo in zabankhan-learn zabankhan-langs; do
  if [ -d "../$repo" ]; then git -C "../$repo" fetch --prune
  else git clone "https://github.com/Ziaeemehr/$repo.git" "../$repo"; fi
done
exec claude --add-dir ../zabankhan-learn ../zabankhan-langs -- \
  "Read docs/LESSONS-B1-PLAN.md, check PROGRESS.md in both content repos, and carry the plan on from the first unfinished step to the end. Reply in Persian."
