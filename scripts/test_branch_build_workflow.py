import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
WORKFLOW_PATH = ROOT / ".github/workflows/branch-build.yml"


class BranchBuildWorkflowTests(unittest.TestCase):
    def setUp(self):
        self.workflow = WORKFLOW_PATH.read_text(encoding="utf-8")

    def test_versioned_release_builds_are_serialized_across_branches(self):
        self.assertRegex(
            self.workflow,
            re.compile(
                r"(?m)^concurrency:\n"
                r"\s+group: branch-build-versioned-release\n"
                r"\s+cancel-in-progress: false$"
            ),
        )

    def test_release_has_corretto_jdk_fallback_on_linux_and_windows(self):
        for runner in ("linux", "windows"):
            self.assertIn(
                f"id: setup-temurin-{runner}\n"
                "      continue-on-error: true\n"
                "      uses: actions/setup-java@v5\n"
                "      with:\n"
                "        java-version: '8'\n"
                "        distribution: 'temurin'",
                self.workflow,
            )
            self.assertIn(
                f"if: steps.setup-temurin-{runner}.outcome == 'failure'\n"
                "      uses: actions/setup-java@v5\n"
                "      with:\n"
                "        java-version: '8'\n"
                "        distribution: 'corretto'",
                self.workflow,
            )

    def test_manual_dispatch_cannot_publish_from_staging_or_a_tag(self):
        build_job = re.search(
            r"(?ms)^  build:\n(?P<body>.*?)(?=^  windows-smoke:)", self.workflow
        )
        self.assertIsNotNone(build_job, "branch-build workflow must define its build job")
        self.assertIn(
            "if: github.ref_type == 'branch' && github.ref != 'refs/heads/staging'",
            build_job.group("body"),
        )


if __name__ == "__main__":
    unittest.main()
