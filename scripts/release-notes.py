#!/usr/bin/env python3
"""Print release notes for one CHANGELOG section: each bullet's bolded headline only.

    scripts/release-notes.py 0.2.1 [CHANGELOG.md]

Exits non-zero if the version has no section.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

REPO = "https://github.com/chornge/halotap"


def section(changelog: str, version: str) -> list[str]:
    """The lines of one `## [version]` section, excluding its heading."""
    out: list[str] = []
    found = False
    for line in changelog.splitlines():
        if re.match(rf"^## \[{re.escape(version)}\]", line):
            found = True
            continue
        if found and line.startswith("## ["):
            break
        if found:
            out.append(line)
    if not found:
        raise SystemExit(f"release-notes: no '## [{version}]' section in the changelog")
    return out


def unwrap(lines: list[str]) -> list[tuple[str, str]]:
    """Join each wrapped bullet onto one line, tagged with the `###` heading it sits under."""
    items: list[tuple[str, str]] = []
    heading = ""
    current: str | None = None

    def flush() -> None:
        nonlocal current
        if current is not None:
            items.append((heading, " ".join(current.split())))
            current = None

    for line in lines:
        if line.startswith("### "):
            flush()
            heading = line[4:].strip()
        elif line.startswith("- "):
            flush()
            current = line[2:]
        elif current is not None and line.strip():
            current += " " + line.strip()
        else:
            flush()
    flush()
    return items


def headline(bullet: str) -> str:
    """The bolded lead if there is one, else the first sentence, so no bullet is dropped."""
    bold = re.match(r"^\*\*(.+?)\*\*", bullet)
    if bold:
        return bold.group(1).rstrip(".")
    # A sentence end, but not the dot inside a version like 0.2.1 or a path like a.md.
    sentence = re.split(r"(?<=[a-z)`])\.\s", bullet, maxsplit=1)[0]
    return sentence.rstrip(".")


def lead(lines: list[str]) -> str:
    """Any prose before the first `###`, which is the author's own summary of the release."""
    text: list[str] = []
    for line in lines:
        if line.startswith("###"):
            break
        text.append(line)
    return "\n".join(text).strip()


def main() -> None:
    version = sys.argv[1] if len(sys.argv) > 1 else sys.exit("usage: release-notes.py VERSION")
    path = Path(sys.argv[2]) if len(sys.argv) > 2 else Path("CHANGELOG.md")

    lines = section(path.read_text(encoding="utf-8"), version)

    parts: list[str] = []
    summary = lead(lines)
    if summary:
        parts.append(summary)

    last_heading = None
    for heading, bullet in unwrap(lines):
        if heading != last_heading:
            parts.append(f"\n### {heading}" if heading else "")
            last_heading = heading
        parts.append(f"- {headline(bullet)}")

    parts.append(
        f"\nFull detail for every line above is in "
        f"[CHANGELOG.md]({REPO}/blob/v{version}/CHANGELOG.md)."
    )
    print("\n".join(p for p in parts if p is not None).strip() + "\n")


if __name__ == "__main__":
    main()
