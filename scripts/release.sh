#!/usr/bin/env bash
# Usage: scripts/release.sh <version> "<one-line user-facing note>" ["more lines"...]
set -euo pipefail
V="$1"; shift
NOTE="$1"; shift
sed -i "s/^APP_VERSION = .*/APP_VERSION = \"$V\"/" src/version.py
sed -i "0,/^version = .*/s//version = \"$V\"/" pyproject.toml
python3 - "$V" "$NOTE" "$@" <<'PY'
import sys
v, lines = sys.argv[1], sys.argv[2:]
s = open("CHANGELOG.md").read()
entry = f"## {v}\n" + "".join(f"- {l}\n" for l in lines) + "\n"
s = s.replace("# Changelog\n\n", "# Changelog\n\n" + entry, 1)
open("CHANGELOG.md", "w").write(s)
PY
python3 -m pytest -q
git add -A
git -c user.name="EmotionalLeaves" -c user.email="EmotionalLeaves@users.noreply.github.com" commit -q -m "Game Library $V: $NOTE

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01L2awDHtSmvAb65vXywdGoc"
git -c push.negotiate=true push -q origin main 2>&1 | grep -v -i moved || true
