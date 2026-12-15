import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PROJECT_URL = "https://github.com/Max-Haswell/HaswellCore"


class ProjectIdentityRegressionTests(unittest.TestCase):
    def test_forge_mod_metadata_has_a_real_description_credit_and_project_url(self):
        source = (ROOT / "src/main/java/io/github/haswellcore/HaswellCoreModContainer.java").read_text(
            encoding="utf-8"
        )

        self.assertIn('meta.credits = "HaswellCore contributors;', source)
        self.assertIn('"Max-Haswell"', source)
        self.assertIn('meta.description = "Bukkit and Forge hybrid server core for Minecraft 1.7.10.";', source)
        self.assertIn(f'meta.url = "{PROJECT_URL}";', source)
        self.assertNotIn("TODO: Add credits", source)
        self.assertNotIn("Pure black magic and gambiarras!", source)

    def test_haswellcore_info_command_links_to_the_canonical_project(self):
        source = (ROOT / "src/main/java/io/github/haswellcore/HaswellCoreCommand.java").read_text(
            encoding="utf-8"
        )

        self.assertIn(PROJECT_URL, source)
        self.assertNotIn("https://github.com/CrucibleMC/Crucible", source)

    def test_bukkit_version_command_patch_links_to_the_canonical_project(self):
        patch = (ROOT / "patches/org/bukkit/command/defaults/VersionCommand.java.patch").read_text(
            encoding="utf-8"
        )

        self.assertIn(PROJECT_URL, patch)
        self.assertNotIn("https://github.com/CrucibleMC/Crucible", patch)


if __name__ == "__main__":
    unittest.main()
