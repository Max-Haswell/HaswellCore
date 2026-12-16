import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
HOOKS = ROOT / "src/main/java/net/minecraftforge/cauldron/CauldronHooks.java"


class CauldronChunkDumpTests(unittest.TestCase):
    def test_entity_chunk_coordinates_floor_negative_positions(self):
        source = HOOKS.read_text(encoding="utf-8")
        start = source.index("public static boolean tryWriteChunks(")
        end = source.index("private static <T> void writeChunkCounts", start)
        method = source[start:end]

        self.assertIn("entityChunkCoordinate(entity.posX)", method)
        self.assertIn("entityChunkCoordinate(entity.posZ)", method)
        self.assertIn("return MathHelper.floor_double(position) >> 4;", source)
        self.assertNotIn("(int) entity.posX >> 4", method)
        self.assertNotIn("(int) entity.posZ >> 4", method)

    def test_collision_warning_suppression_uses_a_bounded_lru(self):
        source = HOOKS.read_text(encoding="utf-8")
        self.assertIn("MAX_RECENT_COLLISION_WARNINGS = 4096", source)
        self.assertIn("LinkedHashMap<CollisionWarning, Long>", source)
        self.assertIn("trimRecentWarnings(recentWarnings);", source)
        self.assertIn("now - lastWarned < 30000L", source)
        self.assertIn("oldest.remove();", source)

    def test_heap_and_chunk_commands_use_unique_dump_paths(self):
        for relative_path in (
            "src/main/java/io/github/haswellcore/HaswellCoreCommand.java",
            "src/main/java/net/minecraftforge/cauldron/command/CauldronCommand.java",
        ):
            source = (ROOT / relative_path).read_text(encoding="utf-8")
            self.assertEqual(2, source.count("CauldronHooks.uniqueDumpFile("))
            self.assertNotIn("new SimpleDateFormat(", source)

    def test_tile_count_and_tile_details_use_distinct_json_properties(self):
        source = HOOKS.read_text(encoding="utf-8")
        start = source.index("public static boolean tryWriteChunks(")
        end = source.index("private static <T> void writeChunkCounts", start)
        method = source[start:end]

        self.assertIn('writer.name("tileCount").value(world.loadedTileEntityList.size());', method)
        self.assertEqual(1, method.count('writer.name("tiles")'))

    def test_legacy_chunk_dump_signature_is_preserved_and_status_is_returned(self):
        source = HOOKS.read_text(encoding="utf-8")
        self.assertRegex(
            source,
            r"public static void writeChunks\(File file, boolean logAll\) \{\s+tryWriteChunks\(file, logAll\);",
        )
        start = source.index("public static boolean tryWriteChunks(")
        end = source.index("private static <T> void writeChunkCounts", start)
        method = source[start:end]
        self.assertRegex(method, r"writer\.endArray\(\); // Dimensions\s*}\s*return true;")
        self.assertIn("return false;", method)
        self.assertIn('Could not save chunk info report to {0}: {1}', method)

    def test_chunk_command_reports_write_failures_instead_of_false_success(self):
        for relative_path in (
            "src/main/java/io/github/haswellcore/HaswellCoreCommand.java",
            "src/main/java/net/minecraftforge/cauldron/command/CauldronCommand.java",
        ):
            source = (ROOT / relative_path).read_text(encoding="utf-8")
            self.assertIn("if (CauldronHooks.tryWriteChunks(file, dumpAll))", source)
            self.assertIn('"Chunk info dump failed; see the server log."', source)

    def test_heap_dump_status_is_reported_without_breaking_legacy_signature(self):
        source = HOOKS.read_text(encoding="utf-8")
        self.assertRegex(
            source,
            r"public static void dumpHeap\(File file, boolean live\) \{\s+tryDumpHeap\(file, live\);",
        )
        start = source.index("public static boolean tryDumpHeap(")
        end = source.index("public static void enableThreadContentionMonitoring", start)
        method = source[start:end]
        self.assertIn("return true;", method)
        self.assertIn("return false;", method)

        for relative_path in (
            "src/main/java/io/github/haswellcore/HaswellCoreCommand.java",
            "src/main/java/net/minecraftforge/cauldron/command/CauldronCommand.java",
        ):
            command = (ROOT / relative_path).read_text(encoding="utf-8")
            start = command.index("private void processHeap(")
            end = command.index("private void processChunks(", start)
            method = command[start:end]
            self.assertIn("CauldronHooks.tryDumpHeap(file, true)", method)
            self.assertIn('"Heap dump failed; see the server log."', method)
            self.assertIn('"Heap dump complete: " + file', method)

        cauldron_command = (ROOT / "src/main/java/net/minecraftforge/cauldron/command/CauldronCommand.java").read_text(
            encoding="utf-8"
        )
        heap = cauldron_command[
            cauldron_command.index("private void processHeap("):
            cauldron_command.index("private void processChunks(")
        ]
        self.assertIn('"Writing heap dump to: " + file', heap)
        self.assertNotIn("Writing chunk info", heap)

    def test_limited_chunk_summary_respects_the_requested_maximum(self):
        source = HOOKS.read_text(encoding="utf-8")
        start = source.index("private static <T> void writeChunkCounts")
        method = source[start:]

        self.assertIn("if ((max > 0) && (i >= max))", method)
        self.assertNotIn("i++ > max", method)


if __name__ == "__main__":
    unittest.main()
