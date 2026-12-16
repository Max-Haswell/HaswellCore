#!/usr/bin/env python3
"""Emit detailed javac diagnostics as GitHub Actions annotations."""

from pathlib import Path
import re
import sys


JAVA_ERROR = re.compile(r"\.java:\d+:\s+error:")


def annotations_from_log(log_text):
    """Build one bounded Actions annotation for each Java compiler error."""
    lines = log_text.splitlines()
    annotations = []
    for index, line in enumerate(lines):
        if not JAVA_ERROR.search(line):
            continue
        context = " | ".join(part.strip() for part in lines[index:index + 6] if part.strip())
        # Escape workflow-command control characters before writing to stdout.
        context = (
            context.replace("%", "%25")
            .replace("\r", "%0D")
            .replace("\n", "%0A")
            .replace("::", "%3A%3A")
        )
        annotations.append(
            "::error title=javac diagnostic::" + context[:3000]
        )
    return annotations


def main(argv=None):
    argv = sys.argv[1:] if argv is None else argv
    if len(argv) != 1:
        print("usage: report_javac_diagnostics.py <gradle-log>", file=sys.stderr)
        return 2
    for annotation in annotations_from_log(
        Path(argv[0]).read_text(encoding="utf-8", errors="replace")
    ):
        print(annotation)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
