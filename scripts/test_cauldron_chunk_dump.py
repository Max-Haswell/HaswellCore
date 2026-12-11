import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
HOOKS = ROOT / "src/main/java/net/minecraftforge/cauldron/CauldronHooks.java"


class CauldronChunkDumpTests(unittest.TestCase):
    def test_tile_count_and_tile_details_use_distinct_json_properties(self):
        source = HOOKS.read_text(encoding="utf-8")
        start = source.index("public static void writeChunks(")
        end = source.index("private static <T> void writeChunkCounts", start)
        method = source[start:end]

        self.assertIn('writer.name("tileCount").value(world.loadedTileEntityList.size());', method)
        self.assertEqual(1, method.count('writer.name("tiles")'))

    def test_limited_chunk_summary_respects_the_requested_maximum(self):
        source = HOOKS.read_text(encoding="utf-8")
        start = source.index("private static <T> void writeChunkCounts")
        method = source[start:]

        self.assertIn("if ((max > 0) && (i >= max))", method)
        self.assertNotIn("i++ > max", method)


if __name__ == "__main__":
    unittest.main()
