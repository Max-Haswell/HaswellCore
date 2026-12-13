import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FORGE_CHUNK_MANAGER = ROOT / "forge/src/main/java/net/minecraftforge/common/ForgeChunkManager.java"
DIMENSION_MANAGER = ROOT / "forge/src/main/java/net/minecraftforge/common/DimensionManager.java"
WORLD_PATCH = ROOT / "patches/net/minecraft/world/World.java.patch"
WORLD_SERVER_PATCH = ROOT / "patches/net/minecraft/world/WorldServer.java.patch"


def method_body(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    quoted = False
    escaped = False
    for index in range(opening, len(source)):
        char = source[index]
        if quoted:
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == '"':
                quoted = False
        elif char == '"':
            quoted = True
        elif char == "{":
            depth += 1
        elif char == "}":
            depth -= 1
            if depth == 0:
                return source[opening + 1:index]
    raise AssertionError("Unclosed method body: " + signature)


class ForgeChunkLoadingRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.chunk_manager = FORGE_CHUNK_MANAGER.read_text(encoding="utf-8")
        cls.dimension_manager = DIMENSION_MANAGER.read_text(encoding="utf-8")
        cls.world_patch = WORLD_PATCH.read_text(encoding="utf-8")
        cls.world_server_patch = WORLD_SERVER_PATCH.read_text(encoding="utf-8")

    def test_loaded_ticket_limit_does_not_mutate_callback_list(self):
        source = self.chunk_manager
        self.assertIn("tickets = tickets.subList(0, maxTicketLength);", source)
        self.assertNotIn("tickets.subList(maxTicketLength, tickets.size()).clear()", source)

    def test_persistent_chunk_lookup_uses_one_map_access(self):
        body = method_body(
            self.chunk_manager,
            "public static ImmutableSetMultimap<ChunkCoordIntPair, Ticket> getPersistentChunksFor(World world)",
        )
        self.assertEqual(1, body.count("forcedChunks.get(world)"))
        self.assertNotIn("forcedChunks.containsKey(world)", body)
        self.assertIn("persistentChunks != null", body)

    def test_lightning_posts_one_forge_join_event_after_bukkit_cancellation(self):
        marker = "@@ -876,6 +615,26 @@"
        hunk = self.world_server_patch.split(marker, 1)[1].split("\n@@ ", 1)[0]
        event = "new net.minecraftforge.event.entity.EntityJoinWorldEvent(p_72942_1_, this)"
        self.assertEqual(1, hunk.count(event))
        self.assertLess(hunk.index("lightning.isCancelled()"), hunk.index("MinecraftForge.EVENT_BUS.post"))
        self.assertLess(hunk.index("MinecraftForge.EVENT_BUS.post"), hunk.index("super.addWeatherEffect"))
        self.assertNotIn("EntityJoinWorldEvent(p_72942_1_, this)", self.world_patch)

    def test_dimension_ids_are_sparse_and_legacy_bit_arrays_remain_readable(self):
        source = self.dimension_manager
        self.assertIn("Set<Integer> dimensionMap = new HashSet<Integer>()", source)
        self.assertNotIn("BitSet", source)
        self.assertNotIn("dimensionMap.length()", source)
        self.assertIn('dimMap.setIntArray("UsedIDs", usedIds)', source)
        self.assertIn("Arrays.sort(usedIds)", source)
        self.assertIn('compoundTag.getIntArray("UsedIDs")', source)
        self.assertIn('compoundTag.getIntArray("DimensionArray")', source)
        self.assertIn("long id = (long) i * Integer.SIZE + j", source)
        self.assertIn("if ((data & (1 << j)) != 0 && id <= Integer.MAX_VALUE)", source)
        self.assertIn("lastUsedId = 0", source)
        unregister = method_body(source, "public static void unregisterDimension(int id)")
        self.assertNotIn("dimensionMap.remove", unregister)


if __name__ == "__main__":
    unittest.main()
