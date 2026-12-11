import importlib.util
import unittest
from pathlib import Path


SCRIPT = Path(__file__).with_name("generate-release-changelog.py")
ROOT = SCRIPT.parents[1]
SPEC = importlib.util.spec_from_file_location("generate_release_changelog", SCRIPT)
CHANGELOG = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CHANGELOG)


class ReleaseChangelogTests(unittest.TestCase):
    def test_renders_russian_description_and_eight_character_commit_link_separately(self):
        output = CHANGELOG.render(
            [
                (
                    "deadbeef1234567890",
                    "fix(cache): keep profiles separate",
                    "English body text is not used.\n"
                    "Release-Note-RU: Разделены профили для разных миров.\n"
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
            "| 1 | Разделены профили для разных миров. | "
            "[deadbeef](https://github.com/example/project/commit/deadbeef1234567890) |",
            output,
        )
        self.assertNotIn("English body text", output)

    def test_maps_feature_and_escapes_table_pipes(self):
        output = CHANGELOG.render(
            [(
                "1234567890",
                "feat(cli)!: add status overview",
                "Release-Note-RU: Добавлен обзор статуса | сервера.",
            )],
            "https://github.com/example/project",
            60,
            None,
        )

        self.assertIn("| 1 | Добавлен обзор статуса \\| сервера. |", output)
        self.assertIn("[12345678](https://github.com/example/project/commit/1234567890)", output)

    def test_unprefixed_russian_commit_uses_subject_fallback(self):
        output = CHANGELOG.render(
            [("abcdef012345", "Обновлены метаданные релиза", "")],
            "https://github.com/example/project",
            60,
            None,
        )

        self.assertIn("| 1 | Обновлены метаданные релиза | [abcdef01]", output)

    def test_translates_github_upload_commit_subject_to_russian(self):
        output = CHANGELOG.render(
            [("abcdef012345", "Add files via upload", "")],
            "https://github.com/example/project",
            60,
            None,
        )

        self.assertIn("| 1 | Загружены файлы через интерфейс GitHub |", output)
        self.assertNotIn("Add files via upload", output)

    def test_rejects_english_description_without_russian_translation(self):
        with self.assertRaisesRegex(ValueError, "Release-Note-RU"):
            CHANGELOG.render(
                [("abcdef012345", "fix: keep profiles separate", "")],
                "https://github.com/example/project",
                60,
                None,
            )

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
            ("1111111abcdef", "fix: Исправлена первая ошибка", ""),
            ("2222222abcdef", "feat: Добавлена вторая возможность", ""),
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

    def test_release_sections_use_borderless_heading_level(self):
        for workflow in ("branch-build.yml", "staging-build.yml"):
            with self.subTest(workflow=workflow):
                body = (ROOT / ".github" / "workflows" / workflow).read_text(encoding="utf-8")
                self.assertRegex(body, r"(?m)^\s*### Внесённые изменения$")
                self.assertNotRegex(body, r"(?m)^\s*## Внесённые изменения$")
                self.assertNotIn("Нумерованная сводка с типом", body)
                if workflow == "branch-build.yml":
                    self.assertRegex(body, r"(?m)^\s*### Русская консоль и русские конфиги$")
                    self.assertNotRegex(body, r"(?m)^\s*## Русская консоль и русские конфиги$")
                changelog_step = (
                    "steps.meta.outputs.changelog"
                    if workflow == "branch-build.yml"
                    else "steps.changelog.outputs.changelog"
                )
                self.assertIn(f"${{{{ {changelog_step} }}}}\n\n          ---\n", body)
                sections = (
                    ("Офлайн-запуск без скачивания библиотек", "AuthLib GravitLauncher")
                    if workflow == "branch-build.yml"
                    else ("AuthLib GravitLauncher",)
                )
                for section in sections:
                    with self.subTest(section=section):
                        self.assertIn(f"\n\n          ---\n\n          ### {section}", body)
                        self.assertNotIn(f"\n          ## {section}", body)


if __name__ == "__main__":
    unittest.main()
