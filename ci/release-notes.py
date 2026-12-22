"""Prints the CHANGELOG section for a version, which becomes the release notes the app shows."""
import re
import sys

version = sys.argv[1].lstrip("v").split("-")[0]
text = open("CHANGELOG.md", encoding="utf-8").read()
found = re.search(rf"^## {re.escape(version)}\b[^\n]*\n(.*?)(?=^## |\Z)", text, re.M | re.S)
notes = found.group(1).strip() if found else ""
if "What's new:" not in notes or "Fixed:" not in notes:
    sys.exit(f"CHANGELOG.md needs a section for {version} with \"What's new:\" and \"Fixed:\"")
print(notes)
