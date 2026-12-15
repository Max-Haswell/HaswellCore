import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PATCH = ROOT / "patches/org/bukkit/command/defaults/VersionCommand.java.patch"
PROJECT_URL = "https://github.com/Max-Haswell/HaswellCore"


class VersionCommandPatchTests(unittest.TestCase):
    def test_russian_client_locale_selects_russian_message(self):
        patch = PATCH.read_text(encoding="utf-8")

        self.assertIn("sender instanceof org.bukkit.entity.Player", patch)
        self.assertIn("((org.bukkit.entity.Player) sender).spigot().getLocale()", patch)
        self.assertIn('toLowerCase(java.util.Locale.ROOT).startsWith("ru")', patch)
        self.assertIn('russian ? "Сервер запущен на " : "Server is running "', patch)

    def test_version_output_omits_redundant_api_and_minecraft_suffixes(self):
        patch = PATCH.read_text(encoding="utf-8")
        added_source = "\\n".join(
            line[1:] for line in patch.splitlines() if line.startswith("+") and not line.startswith("+++")
        )

        self.assertIn('serverVersion.indexOf(" (MC:")', added_source)
        self.assertIn('serverVersion.replace("-haswellcore-", "-HaswellCore-")', added_source)
        self.assertNotIn("Bukkit.getBukkitVersion()", added_source)
        self.assertNotIn("(Implementing API version", added_source)
        self.assertIn(PROJECT_URL, added_source)


if __name__ == "__main__":
    unittest.main()
