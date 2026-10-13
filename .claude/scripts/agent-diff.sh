#!/usr/bin/env bash
# Task-scoped diff for the multi-agent workflow (see the multi-agent section of CLAUDE.md).
# Snapshots the working tree (tracked + untracked, honoring .gitignore) into a git tree object through a
# throwaway index, so changes in untracked files show up too. Never touches HEAD, the real index or files.
#
#   bash .claude/scripts/agent-diff.sh start           # record the baseline before the coder starts
#   bash .claude/scripts/agent-diff.sh files           # files changed since the baseline (A/M/D)
#   bash .claude/scripts/agent-diff.sh diff [args...]  # full diff since the baseline; extra args go to git diff
set -euo pipefail

script_dir=$(cd "$(dirname "$0")" && pwd)
cd "$script_dir"
root=$(git rev-parse --show-toplevel)
git_dir=$(git rev-parse --absolute-git-dir)
baseline_file="$git_dir/agent-diff-baseline"

# Writes the current working tree as a tree object and prints its id.
snapshot() {
  local idx="$git_dir/agent-diff.index"
  # Seed from the real index so unchanged tracked files are not re-hashed.
  cp "$git_dir/index" "$idx" 2>/dev/null || rm -f "$idx"
  (cd "$root" && GIT_INDEX_FILE="$idx" git add -A . >/dev/null 2>&1)
  GIT_INDEX_FILE="$idx" git write-tree
  rm -f "$idx"
}

# Prints the saved baseline tree id, or fails with a hint when there is none.
baseline() {
  if [[ ! -s "$baseline_file" ]]; then
    echo "No baseline yet - run: bash .claude/scripts/agent-diff.sh start" >&2
    exit 1
  fi
  cat "$baseline_file"
}

case "${1:-}" in
  start) snapshot > "$baseline_file" && echo "Baseline saved: $(cat "$baseline_file")" ;;
  files) base=$(baseline); git -C "$root" diff --name-status "$base" "$(snapshot)" ;;
  diff)  shift; base=$(baseline); git -C "$root" diff "$base" "$(snapshot)" "$@" ;;
  *)     sed -n '6,8p' "$script_dir/$(basename "$0")"; exit 1 ;;
esac
