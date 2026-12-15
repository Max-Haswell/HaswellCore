import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/entity/CustomProjectileEntity.java"


class CustomProjectileRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")

    def test_legacy_shooter_getter_unwraps_a_bukkit_craft_world(self):
        source = self.source
        self.assertIn("import org.bukkit.craftbukkit.v1_7_R4.CraftWorld;", source)
        self.assertIn("if (!(block.getWorld() instanceof CraftWorld)) return null;", source)
        self.assertIn("WorldServer ws = ((CraftWorld) block.getWorld()).getHandle();", source)
        self.assertNotIn("block.getWorld() instanceof WorldServer", source)
        self.assertNotIn("(WorldServer) block.getWorld()", source)


if __name__ == "__main__":
    unittest.main()
