"""Print the CHANGELOG section for a version (first line is the one-line note)."""
import sys

version = sys.argv[1]
lines, on = [], False
for line in open("CHANGELOG.md", encoding="utf-8"):
    if line.startswith("## "):
        if on:
            break
        on = line.strip("# \n").startswith(version)
        continue
    if on and line.strip():
        lines.append(line.rstrip())
print("\n".join(lines) or f"Game Library {version}")
