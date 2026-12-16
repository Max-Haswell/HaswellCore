import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
UTILS = ROOT / "src/main/java/net/minecraftforge/cauldron/CauldronUtils.java"
SERVER_PATCH = ROOT / "patches/net/minecraft/server/MinecraftServer.java.patch"
DIMENSION_PATCH = ROOT / "patches/net/minecraftforge/common/DimensionManager.java.patch"


class CauldronWorldMigrationTests(unittest.TestCase):
    def test_failed_move_or_metadata_copy_is_not_reported_as_success(self):
        source = UTILS.read_text(encoding="utf-8")
        start = source.index("public static boolean migrateWorlds(")
        end = source.index("public static InventoryHolder getOwner(", start)
        method = source[start:end]

        self.assertIn("result = false;", method)
        self.assertIn('"---- Migration of old " + worldType + " folder complete ----"', method)
        self.assertIn('"---- Migration of old " + worldType + " folder failed ----"', method)
        self.assertIn("if (result) {", method)

    def test_level_metadata_is_staged_before_moving_the_legacy_world(self):
        source = UTILS.read_text(encoding="utf-8")
        start = source.index("static void moveWorldWithLevelDat(")
        end = source.index("public static boolean migrateWorlds(", start)
        helper = source[start:end]

        self.assertIn("if (!sourceLevelDat.isFile())", helper)
        self.assertIn("Files.copy(sourceLevelDat.toPath(), stagedMetadata", helper)
        self.assertLess(
            helper.index("Files.copy(sourceLevelDat.toPath(), stagedMetadata"),
            helper.index("com.google.common.io.Files.move(oldWorld, newWorld);"),
        )
        self.assertIn("previousMetadata", helper)
        self.assertIn("moveFailure.addSuppressed(restoreFailure);", helper)
        self.assertIn('new File(oldWorld.getParentFile(), "level.dat")', source)

    def test_world_load_callers_abort_when_migration_fails(self):
        server_patch = SERVER_PATCH.read_text(encoding="utf-8")
        dimension_patch = DIMENSION_PATCH.read_text(encoding="utf-8")

        self.assertRegex(
            server_patch,
            re.compile(r"\+\s*if \(!CauldronUtils\.migrateWorlds\([^\n]+\)\) \{\n\+\s*continue;"),
        )
        self.assertRegex(
            dimension_patch,
            re.compile(r"\+\s*if \(!CauldronUtils\.migrateWorlds\([^\n]+\)\) \{\n\+\s*return;"),
        )


if __name__ == "__main__":
    unittest.main()
