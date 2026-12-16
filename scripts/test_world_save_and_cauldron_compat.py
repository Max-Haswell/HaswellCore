import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CRAFT_SERVER = ROOT / "src/main/java/org/bukkit/craftbukkit/v1_7_R4/CraftServer.java"
CRAFT_WORLD = ROOT / "src/main/java/org/bukkit/craftbukkit/v1_7_R4/CraftWorld.java"


class WorldSaveRegressionTests(unittest.TestCase):
    def test_explicit_save_restores_autosave_state_even_when_save_throws(self):
        source = CRAFT_WORLD.read_text(encoding="utf-8")
        start = source.index("public void save()")
        end = source.index("public boolean isAutoSave()", start)
        method = source[start:end]

        self.assertRegex(
            method,
            r"finally\s*\{\s*world\.levelSaving\s*=\s*oldSave\s*;",
            "CraftWorld.save must restore the prior autosave flag on every exit path",
        )
        self.assertIn("world.saveAllChunks(true, null);", method)
        self.assertIn("server.getLogger().log(java.util.logging.Level.SEVERE", method)
        self.assertNotIn("ex.printStackTrace()", method)

    def test_server_name_preserves_haswell_brand_and_cauldron_nms_detection(self):
        source = CRAFT_SERVER.read_text(encoding="utf-8")
        match = re.search(r'private final String serverName = "([^"]+)";', source)
        self.assertIsNotNone(match, "CraftServer must expose one stable implementation name")
        server_name = match.group(1).lower()
        self.assertIn("haswellcore", server_name)
        self.assertIn("cauldron", server_name)
        get_name = source[source.index("public String getName()") : source.index("public String getVersion()")]
        self.assertIn("return serverName;", get_name)

        # AutoSaveWorld 4.15 selects these SRG names when Bukkit.getName() contains "cauldron".
        methods = {
            row.split(",", 2)[0]: row.split(",", 2)[1]
            for row in (ROOT / "forge/fml/conf/methods.csv").read_text(encoding="utf-8").splitlines()
            if "," in row
        }
        fields = {
            row.split(",", 2)[0]: row.split(",", 2)[1]
            for row in (ROOT / "forge/fml/conf/fields.csv").read_text(encoding="utf-8").splitlines()
            if "," in row
        }
        self.assertEqual(
            {
                "func_73041_k": "flush",
                "func_73151_a": "saveChunks",
                "func_75755_a": "saveWorldInfoWithPlayer",
                "func_75762_c": "checkSessionLock",
            },
            {name: methods.get(name) for name in ("func_73041_k", "func_73151_a", "func_75755_a", "func_75762_c")},
        )
        self.assertEqual(
            {
                "field_72986_A": "worldInfo",
                "field_73019_z": "saveHandler",
                "field_73020_y": "chunkProvider",
            },
            {name: fields.get(name) for name in ("field_72986_A", "field_73019_z", "field_73020_y")},
        )

        workflow = (ROOT / ".github/workflows/branch-build.yml").read_text(encoding="utf-8")
        self.assertIn("This server is running HaswellCore (Cauldron-compatible) version", workflow)
        windows_smoke = (ROOT / "scripts/windows-smoke-test.ps1").read_text(encoding="utf-8")
        self.assertIn(r"HaswellCore \(Cauldron-compatible\) version", windows_smoke)


if __name__ == "__main__":
    unittest.main()
