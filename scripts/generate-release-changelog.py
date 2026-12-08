#!/usr/bin/env python3
"""Render release commits as a numbered Russian change table."""

import argparse
import re
import subprocess
import sys

PREFIX = re.compile(
    r"^(feat|fix|docs|ci|perf|refactor|test|build|chore|revert)(?:\([^)]*\))?!?:\s*",
    re.IGNORECASE,
)
TRAILER = re.compile(r"^(?:Co-authored-by|Signed-off-by):\s*", re.IGNORECASE)
CHANGE_TYPES = {
    "feat": "Добавлено",
    "fix": "Исправлено",
    "revert": "Отменено",
}
DEFAULT_CHANGE_TYPE = "Изменено"
AUTO_TRANSLATED_SUBJECTS = {
    # GitHub's web upload UI writes this fixed English subject for uploaded files.
    "add files via upload": "Загружены файлы через интерфейс GitHub",
}


def read_commits(revision_range, fallback_limit):
    command = [
        "git",
        "log",
        "-z",
        "--no-decorate",
        "--format=%H%x1f%s%x1f%b",
    ]
    if revision_range:
        command.append(revision_range)
    else:
        command.extend(("-n", str(fallback_limit)))

    output = subprocess.check_output(command, text=True)
    commits = []
    for record in output.split("\0"):
        if not record:
            continue
        fields = record.split("\x1f", 2)
        if len(fields) != 3:
            continue
        full_hash, subject, body = fields
        commits.append((full_hash, subject, body.strip()))
    return commits


def _description_text(subject, body):
    match = PREFIX.match(subject)
    if match:
        category = match.group(1).lower()
        display_subject = subject[match.end():].strip() or subject.strip()
    else:
        category = "other"
        display_subject = subject.strip()
    display_subject = AUTO_TRANSLATED_SUBJECTS.get(display_subject.casefold(), display_subject)

    body_lines = [line.rstrip() for line in body.splitlines()]
    while body_lines and not body_lines[-1].strip():
        body_lines.pop()
    body_lines = [line for line in body_lines if not TRAILER.match(line.strip())]
    while body_lines and not body_lines[-1].strip():
        body_lines.pop()

    escaped_subject = display_subject.replace("|", "\\|")
    description = f"**{escaped_subject}**"
    if body_lines:
        details = "<br>".join(line.strip().replace("|", r"\|") for line in body_lines)
        if details:
            description += f" — {details}"
    return category, description


def render(commits, base_url, max_commits, compare_base):
    base_url = base_url.rstrip("/")
    visible = commits[:max_commits]
    rows = [
        "| # | Тип | Описание изменения |",
        "|---:|---|---|",
    ]

    if not visible:
        rows.append("| — | — | Нет изменений с предыдущего релиза. |")
        return "\n".join(rows)

    for number, commit in enumerate(visible, 1):
        if len(commit) == 2:
            full_hash, subject = commit
            body = ""
        else:
            full_hash, subject, body = commit
        category, description = _description_text(subject, body)
        change_type = CHANGE_TYPES.get(category, DEFAULT_CHANGE_TYPE)
        short_hash = full_hash[:7]
        description += f"<br>[{short_hash}]({base_url}/commit/{full_hash})"
        rows.append(f"| {number} | {change_type} | {description} |")

    overflow = len(commits) - len(visible)
    if overflow:
        if compare_base:
            detail = (
                f"Скрыто коммитов: {overflow}. "
                f"[Полное сравнение]({base_url}/compare/{compare_base}...HEAD)."
            )
        else:
            detail = f"Скрыто коммитов: {overflow}."
        rows.append(f"| … | Изменено | {detail} |")

    return "\n".join(rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", required=True, help="GitHub repository URL")
    parser.add_argument("--revision-range", help="git log revision range, e.g. v1..HEAD")
    parser.add_argument("--compare-base", help="previous release tag for the overflow link")
    parser.add_argument("--max-commits", type=int, default=60)
    parser.add_argument("--fallback-limit", type=int, default=15)
    args = parser.parse_args()
    if args.max_commits < 1 or args.fallback_limit < 1:
        parser.error("commit limits must be positive")

    try:
        commits = read_commits(args.revision_range, args.fallback_limit)
    except subprocess.CalledProcessError as exc:
        print(f"git log failed with exit code {exc.returncode}", file=sys.stderr)
        return exc.returncode or 1

    print(render(commits, args.base_url, args.max_commits, args.compare_base))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
