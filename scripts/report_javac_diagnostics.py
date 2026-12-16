#!/usr/bin/env python3
"""Emit detailed javac diagnostics as GitHub Actions annotations."""

from pathlib import Path
import re
import sys


JAVA_DIAGNOSTIC = re.compile(r"\.java:\d+:\s+(?:error|warning):")
JAVA_ERROR = re.compile(r"\.java:\d+:\s+error:")
WORKSPACE_PREFIX = "/home/runner/work/HaswellCore/HaswellCore/"
ANNOTATION_BATCH_SIZE = 6
MAX_ANNOTATION_LENGTH = 3000


def _diagnostics_from_log(log_text):
    lines = log_text.splitlines()
    diagnostics = []
    for index, line in enumerate(lines):
        if not JAVA_ERROR.search(line):
            continue

        block = [line.strip()]
        for following in lines[index + 1:index + 8]:
            if JAVA_DIAGNOSTIC.search(following):
                break
            stripped = following.strip()
            if stripped:
                block.append(stripped)

        # Keep the repository-relative generated-source path and compiler context,
        # but discard the long and runner-specific workspace prefix.
        block = [part.replace(WORKSPACE_PREFIX, "") for part in block]
        diagnostics.append(" | ".join(block))
    return diagnostics


def annotations_from_log(log_text):
    """Build bounded Actions annotations containing every Java compiler error.

    GitHub limits the number of workflow-command annotations emitted by one step,
    so errors are grouped into small batches instead of generating one annotation
    per javac message.
    """
    diagnostics = _diagnostics_from_log(log_text)
    annotations = []
    for start in range(0, len(diagnostics), ANNOTATION_BATCH_SIZE):
        batch = "\n".join(diagnostics[start:start + ANNOTATION_BATCH_SIZE])
        # Escape workflow-command control characters before writing to stdout.
        batch = (
            batch.replace("%", "%25")
            .replace("\r", "%0D")
            .replace("\n", "%0A")
            .replace("::", "%3A%3A")
        )
        annotations.append(
            "::error title=javac diagnostics::" + batch[:MAX_ANNOTATION_LENGTH]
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
