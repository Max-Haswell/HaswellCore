import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
HOOKS = ROOT / "src/main/java/net/minecraftforge/cauldron/CauldronHooks.java"
CRAFT_SERVER = ROOT / "src/main/java/org/bukkit/craftbukkit/v1_7_R4/CraftServer.java"
SELF_TEST = ROOT / "scripts/HaswellCoreCodeRegressionSelfTest.java"


def method_body(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for index in range(opening, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[opening + 1:index]
    raise AssertionError("Unclosed Java method body: " + signature)


class CauldronTickCacheLifecycleTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.hooks = HOOKS.read_text(encoding="utf-8")
        cls.craft_server = CRAFT_SERVER.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_world_unload_removes_matching_entries_from_both_tick_caches(self):
        clear = method_body(self.hooks, "private static void clearWorldTickCaches(String worldName)")
        self.assertIn("normalizeWorldName(worldName)", clear)
        self.assertIn("tileEntityCache.entrySet().iterator()", clear)
        self.assertIn("worldCaches.remove(normalized)", clear)
        self.assertIn("if (worldCaches.isEmpty())", clear)
        self.assertIn("sushchestvoCache.entrySet().iterator()", clear)

    def test_successful_bukkit_world_unload_invokes_cache_cleanup(self):
        unload = method_body(self.craft_server, "public boolean unloadWorld(World world, boolean save)")
        event = unload.index("new WorldEvent.Unload(handle)")
        cleanup = unload.index("CauldronHooks.clearWorldTickCaches(handle)")
        removal = unload.index("worlds.remove(world.getName().toLowerCase(Locale.ROOT))")
        self.assertLess(event, cleanup)
        self.assertLess(cleanup, removal)

    def test_java_regression_covers_both_cache_maps_and_empty_class_pruning(self):
        self.assertIn("testWorldTickCachesAreClearedOnUnload();", self.self_test)
        self.assertIn("world unload clears its tile caches and prunes empty class maps", self.self_test)
        self.assertIn("world unload clears only matching entity caches and retains other worlds", self.self_test)


if __name__ == "__main__":
    unittest.main()
