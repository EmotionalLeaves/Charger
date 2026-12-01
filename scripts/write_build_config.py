"""Write src/gamelib/_build_config.py at build time. Never commit the output."""
import os
import sys

repo = sys.argv[1] if len(sys.argv) > 1 else "EmotionalLeaves/Charger"
token = os.environ.get("UPDATE_TOKEN", "").strip()
path = os.path.join(os.path.dirname(__file__), "..", "src", "gamelib", "_build_config.py")
with open(path, "w", encoding="utf-8") as f:
    f.write("# Generated in CI. Do not commit.\n")
    f.write(f"REPO = {repo!r}\n")
    f.write(f"UPDATE_TOKEN = {token!r}\n")
print(f"build config written for {repo} (update key: {'yes' if token else 'no'})")
