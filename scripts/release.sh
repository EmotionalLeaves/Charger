#!/usr/bin/env bash
# Usage: scripts/release.sh <version> "<one-line user-facing note>" ["more lines"...]
set -euo pipefail
V="$1"; shift
NOTE="$1"; shift
sed -i "s/^VERSION_NAME=.*/VERSION_NAME=$V/" version.properties
python3 - "$V" "$NOTE" "$@" <<'PY'
import sys
v, lines = sys.argv[1], sys.argv[2:]
s = open("CHANGELOG.md").read()
entry = f"## {v}\n" + "".join(f"- {l}\n" for l in lines) + "\n"
s = s.replace("# Changelog\n\n", "# Changelog\n\n" + entry, 1)
open("CHANGELOG.md", "w").write(s)
import os
os.makedirs("app/src/main/assets", exist_ok=True)
open("app/src/main/assets/whatsnew.txt", "w").write(v + "\n" + "\n".join(lines[1:] or lines) + "\n")
# The recent history ships too, so the app can show everything new since you last looked (not just this version).
open("app/src/main/assets/changelog.md", "w").write("\n## ".join(s.split("\n## ")[:13]))
PY
git add -A
git -c user.name="EmotionalLeaves" -c user.email="EmotionalLeaves@users.noreply.github.com" commit -q -m "Game Library $V: $NOTE

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01L2awDHtSmvAb65vXywdGoc"
git -c push.negotiate=true push -q origin main 2>&1 | grep -v -i moved || true
# Pushes from this environment sometimes don't start a build; if none appears for this commit, start one by hand.
sha=$(git rev-parse HEAD)
n=0
for i in 1 2 3 4 5 6; do
  sleep 30
  n=$(gh api "repos/EmotionalLeaves/Charger/actions/runs?head_sha=$sha" -q '.total_count' 2>/dev/null || echo 1)
  [ "$n" != "0" ] && break
done
if [ "$n" = "0" ]; then gh workflow run android.yml --ref main >/dev/null 2>&1 && echo "Started the build by hand."; fi
