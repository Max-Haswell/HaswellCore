import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
LOCALE_SENSITIVE_CASE_CONVERSION = re.compile(r"\.(?:toLowerCase|toUpperCase)\s*\(\s*\)")
IGNORED_DIRECTORIES = {".git", "build", "out", "target", "node_modules"}


class LocaleCaseConversionTests(unittest.TestCase):
    def test_java_case_conversions_do_not_use_the_process_default_locale(self):
        findings = []
        for source in ROOT.rglob("*.java"):
            if IGNORED_DIRECTORIES.intersection(source.relative_to(ROOT).parts):
                continue
            for line_number, line in enumerate(source.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
                if LOCALE_SENSITIVE_CASE_CONVERSION.search(line):
                    findings.append(f"{source.relative_to(ROOT)}:{line_number}: {line.strip()}")

        for patch in (ROOT / "patches").rglob("*.patch"):
            for line_number, line in enumerate(patch.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
                if line.startswith("+++") or not (line.startswith("+") or line.startswith(" ")):
                    continue
                if LOCALE_SENSITIVE_CASE_CONVERSION.search(line[1:]):
                    findings.append(f"{patch.relative_to(ROOT)}:{line_number}: {line[1:].strip()}")

        self.assertEqual([], findings, "Use Locale.ROOT for stable case normalization:\n" + "\n".join(findings))


if __name__ == "__main__":
    unittest.main()
