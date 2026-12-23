#!/usr/bin/env python3

import hashlib
from pathlib import Path
import re
import subprocess
import sys

CHANGELOG_PATH = (
    "mobile/android/geckoview/src/main/java/org/mozilla/geckoview/doc-files/CHANGELOG.md"
)
API_PATH = "mobile/android/geckoview/api.txt"
START_MARKER = "<!-- chaifox-changelog-start -->"
END_MARKER = "<!-- chaifox-changelog-end -->"

CHAIFOX_BLOCK_RE = re.compile(
    rf"{re.escape(START_MARKER)}\n.*?{re.escape(END_MARKER)}\n*",
    re.DOTALL,
)
VERSION_HEADING_RE = re.compile(r"^## v\d+\b", re.MULTILINE)
API_VERSION_RE = re.compile(r"^\[api-version\]: [a-f0-9]{40}$", re.MULTILINE)


def run_git(*args: str) -> str:
    result = subprocess.run(
        ["git", *args],
        check=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    return result.stdout.decode("utf-8").replace("\r\n", "\n")


def unmerged_files() -> set[str]:
    out = run_git("diff", "--name-only", "--diff-filter=U")
    return {line.strip() for line in out.splitlines() if line.strip()}


def compute_api_sha1() -> str:
    with Path(API_PATH).open("r", encoding="utf-8") as fh:
        content = fh.read()
    return hashlib.sha1(content.encode("utf-8")).hexdigest()


def update_api_version(changelog_text: str, api_sha1: str) -> str:
    updated, count = API_VERSION_RE.subn(
        f"[api-version]: {api_sha1}",
        changelog_text,
        count=1,
    )
    if count != 1:
        raise RuntimeError(f"Could not find [api-version] line in {CHANGELOG_PATH}")
    return updated


def merge_chaifox_block(ours: str, theirs: str) -> str:
    match = CHAIFOX_BLOCK_RE.search(ours)
    if not match:
        raise RuntimeError(
            f"Could not find {START_MARKER}..{END_MARKER} block in ours {CHANGELOG_PATH}"
        )
    chaifox_block = match.group(0).rstrip("\n") + "\n\n"
    cleaned_theirs = CHAIFOX_BLOCK_RE.sub("", theirs)
    heading = VERSION_HEADING_RE.search(cleaned_theirs)
    if not heading:
        raise RuntimeError(
            f"Could not find version heading in upstream {CHANGELOG_PATH}"
        )
    return (
        cleaned_theirs[: heading.start()]
        + chaifox_block
        + cleaned_theirs[heading.start() :]
    )


def main() -> int:
    conflicts = unmerged_files()
    if conflicts and CHANGELOG_PATH not in conflicts:
        return 0
    if API_PATH in conflicts:
        print(
            f"Cannot auto-resolve {CHANGELOG_PATH} while {API_PATH} has conflicts.",
            file=sys.stderr,
        )
        return 1

    api_sha1 = compute_api_sha1()

    if CHANGELOG_PATH in conflicts:
        ours = run_git("show", f":2:{CHANGELOG_PATH}")
        theirs = run_git("show", f":3:{CHANGELOG_PATH}")
        merged = merge_chaifox_block(ours, theirs)
        merged = update_api_version(merged, api_sha1)
        with Path(CHANGELOG_PATH).open("w", encoding="utf-8", newline="\n") as fh:
            fh.write(merged)
        subprocess.run(["git", "add", CHANGELOG_PATH], check=True)
        print(
            f"Auto-resolved {CHANGELOG_PATH} and updated [api-version] to {api_sha1}."
        )
        return 0

    changelog_file = Path(CHANGELOG_PATH)
    current = changelog_file.read_text(encoding="utf-8").replace("\r\n", "\n")
    updated = update_api_version(current, api_sha1)
    if updated != current:
        with changelog_file.open("w", encoding="utf-8", newline="\n") as fh:
            fh.write(updated)
        subprocess.run(["git", "add", CHANGELOG_PATH], check=True)
        print(f"Updated [api-version] in {CHANGELOG_PATH} to {api_sha1}.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
