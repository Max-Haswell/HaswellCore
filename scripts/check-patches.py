#!/usr/bin/env python3
"""Structural sanity check for every .patch under patches/.

The build applies these patches with a contextual patcher that derives hunks from the " ", "+"
and "-" body markers rather than trusting the "@@ -a,b +c,d @@" counts - this patch lineage
carries hundreds of headers whose counts disagree with their bodies and applies fine, so the
counts are deliberately NOT validated here. What a careless hand-edit does break, though, is
the structure: a body line that lost its diff marker, a malformed "@@" header, junk where the
diff preamble belongs. Those would surface only deep inside an expensive build step; this
script catches them in a second.

Usage: python3 scripts/check-patches.py [patches-dir]
Exit code 1 on the first inconsistency.
"""
import os
import re
import sys

HUNK = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")
PREAMBLE_OK = ("diff ", "index ", "--- ", "+++ ", "@@")


def check(path):
    errors = []
    with open(path, encoding="utf-8", errors="replace") as handle:
        lines = handle.read().splitlines()
    total = len(lines)
    hunks = 0
    i = 0
    while i < total and not lines[i].startswith("@@"):
        line = lines[i]
        if line.strip() and not line.startswith(PREAMBLE_OK):
            errors.append("%s:%d: unexpected preamble line: %r" % (path, i + 1, line))
        i += 1
    if i >= total:
        errors.append("%s: no hunk headers found" % path)
        return errors, 0
    while i < total:
        if not HUNK.match(lines[i]):
            if lines[i].startswith("@@"):
                errors.append("%s:%d: malformed hunk header: %r" % (path, i + 1, lines[i]))
            i += 1
            continue
        hunks += 1
        i += 1
        # A hunk body runs until the next header; every line must carry a diff
        # marker (" ", "+", "-") or be the "\\" no-newline-at-eof marker.
        # Even an empty unmarked line is invalid: ForgeGradle's contextual patcher
        # treats it as end-of-patch and silently skips all later hunks.
        while i < total and not lines[i].startswith("@@"):
            body = lines[i]
            if body == "":
                errors.append("%s:%d: empty hunk line without a diff marker" % (path, i + 1))
            elif body.strip() and body[0] not in " -+\\" and not body.startswith("diff ") \
                    and not body.startswith("index ") and not body.startswith("--- ") \
                    and not body.startswith("+++ "):
                errors.append("%s:%d: body line without a diff marker: %r" % (path, i + 1, body))
            i += 1
    return errors, hunks


def main():
    root = sys.argv[1] if len(sys.argv) > 1 else "patches"
    checked = 0
    hunks = 0
    problems = 0
    for dirpath, _, filenames in os.walk(root):
        for name in sorted(filenames):
            if not name.endswith(".patch"):
                continue
            checked += 1
            errors, count = check(os.path.join(dirpath, name))
            hunks += count
            for error in errors:
                print("::error::" + error)
                problems += 1
    print("checked %d patch files (%d hunks), %d problem(s)" % (checked, hunks, problems))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
