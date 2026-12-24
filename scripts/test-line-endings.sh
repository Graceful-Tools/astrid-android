#!/usr/bin/env bash
# ADEV-1197: every text file is stored with LF, whatever .gitattributes writes on checkout. One stored
# with CRLF under `eol=crlf` (gradlew.bat was) shows as modified in every fresh checkout, and an agent
# that commits everything sweeps it into an unrelated PR. Reads the index only.
set -euo pipefail
cd "$(dirname "$0")/.."

# "i/crlf  w/crlf  attr/text eol=crlf <tab>path": the first column is what the repository holds.
files="$(git ls-files --eol)"
[[ -n "$files" ]] || { echo "✗ git ls-files --eol listed nothing" >&2; exit 1; }
bad="$(grep -E '^i/(crlf|mixed)' <<<"$files" | grep -v 'attr/-text' || true)"
if [[ -n "$bad" ]]; then
  printf '✗ stored with CRLF; run git add --renormalize <file> and commit it:\n%s\n' "$bad" >&2
  exit 1
fi

echo "✓ text files are stored with LF (ADEV-1197)"
