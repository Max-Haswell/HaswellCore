import importlib.util
import unittest
from pathlib import Path


SCRIPT = Path(__file__).with_name("generate-release-changelog.py")
SPEC = importlib.util.spec_from_file_location("generate_release_changelog", SCRIPT)
CHANGELOG = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CHANGELOG)


class ReleaseChangelogTests(unittest.TestCase):
    def test_renders_description_and_eight_character_commit_link_in_separate_columns(self):
        output = CHANGELOG.render(
            [
                (
                    "deadbeef1234567890",
                    "fix(cache): keep profiles separate",
                    "Prevent cross-world collisions.\n\n"
                    "Co-authored-by: Agent <agent@example.invalid>",
                )
            ],
            "https://github.com/example/project/",
            60,
            "v7",
        )

        self.assertEqual(
            "| # | Описание изменения | Коммит |\n"
            "|---:|---|---|\n"
            "| 1 | keep profiles separate — Prevent cross-world collisions. | "
            "[deadbeef](https://github.com/example/project/commit/deadbeef1234567890) |",
            output,
        )

    def test_maps_feature_and_escapes_table_pipes(self):
        output = CHANGELOG.render(
            [("1234567890", "feat(cli)!: add status | overview", "Shows the server status.")],
            "https://github.com/example/project",
            60,
            None,
        )

        self.assertIn("| 1 | add status \\| overview — Shows the server status.", output)
        self.assertIn("[12345678](https://github.com/example/project/commit/1234567890)", output)

    def test_unprefixed_commit_uses_subject_fallback(self):
        output = CHANGELOG.render(
            [("abcdef012345", "refresh release metadata", "")],
            "https://github.com/example/project",
            60,
            None,
        )

        self.assertIn("| 1 | refresh release metadata | [abcdef01]", output)

    def test_translates_github_upload_commit_subject_to_russian(self):
        output = CHANGELOG.render(
            [("abcdef012345", "Add files via upload", "")],
            "https://github.com/example/project",
            60,
            None,
        )

        self.assertIn("| 1 | Загружены файлы через интерфейс GitHub |", output)
        self.assertNotIn("Add files via upload", output)

    def test_empty_range_still_renders_table(self):
        output = CHANGELOG.render([], "https://github.com/example/project", 60, None)

        self.assertEqual(
            "| # | Описание изменения | Коммит |\n"
            "|---:|---|---|\n"
            "| — | Нет изменений с предыдущего релиза. | — |",
            output,
        )

    def test_overflow_row_links_full_comparison(self):
        commits = [
            ("1111111abcdef", "fix: first", ""),
            ("2222222abcdef", "feat: second", ""),
        ]
        output = CHANGELOG.render(
            commits,
            "https://github.com/example/project",
            1,
            "v104",
        )

        self.assertIn("| … | Скрыто коммитов: 1.", output)
        self.assertIn(
            "[Полное сравнение](https://github.com/example/project/compare/v104...HEAD)",
            output,
        )
        self.assertTrue(output.endswith("| — |"))


if __name__ == "__main__":
    unittest.main()
