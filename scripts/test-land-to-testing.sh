#!/usr/bin/env bash
# ADEV-789 (the Android half of web ADEV-783, Jon 2026-12-10: "Same rule across project. Humans can
# move to done."): landed work moves to Testing and only a person moves it to Done. The rule is
# stated once, in astrid-web docs/FIXALL_WORKFLOW.md -> "Work on `main` moves to Testing".
#
# Nothing in this repo moves a task out of Doing: the session hands off with AWAITING-MERGE, and
# astrid-web's ship bot (`land-and-deploy.ts --merge-repo`, SweepApi.moveToTesting) merges the PR and
# moves the task to Testing, waking what waits on it. So this test pins the two things that live
# here: no script or agent instruction completes a task, and the adapters point at the shared rule.
# Reads files only.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
fail() { echo "✗ $*" >&2; exit 1; }

# ADEV-789: never completes. Every way a script or an instruction here could complete a board task.
# (`CompleteTask` is the app's core command for a user's own task, not a board move, so it is allowed.)
patterns=(
  'complete-task-oauth'
  '["'"'"']?completed["'"'"']?[[:space:]]*:[[:space:]]*true'
  'complete the task'
  'complete it\.'
  '→ complete\.'
  'completeTask\(.*(taskId|task_id)'
)
# ADEV-795: .claude/commands/ too, the instructions a /fixall or /fixstuff session actually reads.
files=$(ls scripts/*.sh scripts/*.mjs scripts/*.ts CLAUDE.md AGENTS.md docs/AUTOMATION.md .claude/commands/*.md 2>/dev/null \
  | grep -v '^scripts/test-land-to-testing.sh$' || true)
for pattern in "${patterns[@]}"; do
  # shellcheck disable=SC2086
  if hits=$(grep -n -i -E "$pattern" $files 2>/dev/null); then
    fail "ADEV-789: an agent never completes a task (a person moves it to Done); found:
$hits"
  fi
done

# ADEV-789: the adapters point at the one statement of the rule.
for f in CLAUDE.md AGENTS.md; do
  grep -q 'Testing' "$f" || fail "ADEV-789: $f does not say landed work moves to Testing"
  grep -q 'FIXALL_WORKFLOW.md' "$f" || fail "ADEV-789: $f does not point at astrid-web docs/FIXALL_WORKFLOW.md"
  grep -q -i 'person moves it to Done' "$f" || fail "ADEV-789: $f does not say only a person moves a task to Done"
done

# ADEV-795: the slash commands say it too, and hand off with the marker the ship bot's merge loop reads.
for f in .claude/commands/fixall.md .claude/commands/fixstuff.md; do
  grep -q 'Testing' "$f" || fail "ADEV-795: $f does not say landed work moves to Testing"
  grep -q -i 'person moves it to Done' "$f" || fail "ADEV-795: $f does not say only a person moves a task to Done"
  grep -q 'AWAITING-MERGE: Graceful-Tools/astrid-android#' "$f" || fail "ADEV-795: $f does not hand off with AWAITING-MERGE: Graceful-Tools/astrid-android#<n> <sha>"
done
if grep -n 'AWAITING-DEPLOY' .claude/commands/*.md; then
  fail "ADEV-795: an Android PR hands off with AWAITING-MERGE; the ship bot's merge loop ignores AWAITING-DEPLOY"
fi

# ADEV-789: the loop's after-run release touches Doing only (release-stuck-doing.ts), so it leaves a
# Testing task alone; it must not grow a status move of its own.
if grep -n -E 'set-task-status|statusRole' scripts/fixall-loop.sh; then
  fail "ADEV-789: scripts/fixall-loop.sh moves a task's status itself; the ship bot does that"
fi

echo "✓ landed work moves to Testing; nothing here completes a task (ADEV-789)"
