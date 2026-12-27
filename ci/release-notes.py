"""Prints the release description for a version from CHANGELOG.md: "What's New" and "Fixed", and nothing else.

The app shows only those two sections, and copies installed before 2.5.0 show the whole description, so it stays short.
"""
import re
import sys

version = sys.argv[1].lstrip("v").split("-")[0]
text = open("CHANGELOG.md", encoding="utf-8").read()
found = re.search(rf"^## {re.escape(version)}\b[^\n]*\n(.*?)(?=^## |\Z)", text, re.M | re.S)
notes = found.group(1).strip() if found else ""
parts = re.fullmatch(r"What's new:\n(.+?)\n+Fixed:\n(.+)", notes, re.S)
if not parts:
    sys.exit(f"CHANGELOG.md needs a section for {version} with \"What's new:\" and then \"Fixed:\"")
print(f"## What's New\n\n{parts[1].strip()}\n\n## Fixed\n\n{parts[2].strip()}")
