import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ANTI_XRAY = ROOT / "src/main/java/org/spigotmc/AntiXray.java"
WORLD_CONFIG = ROOT / "src/main/java/org/spigotmc/SpigotWorldConfig.java"
S21_PATCH = ROOT / "patches/net/minecraft/network/play/server/S21PacketChunkData.java.patch"
S26_PATCH = ROOT / "patches/net/minecraft/network/play/server/S26PacketMapChunkBulk.java.patch"
WORLD_PATCH = ROOT / "patches/net/minecraft/world/World.java.patch"


def patched_hunks(path):
    """Return the source represented by each unified-diff hunk."""
    hunks = []
    current = None
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("@@"):
            if current is not None:
                hunks.append("\n".join(current))
            current = []
        elif current is not None:
            if line.startswith("+") and not line.startswith("+++"):
                current.append(line[1:])
            elif line.startswith(" "):
                current.append(line[1:])
    if current is not None:
        hunks.append("\n".join(current))
    return hunks


def source_hunk(path, marker):
    matches = [hunk for hunk in patched_hunks(path) if marker in hunk]
    if not matches:
        raise AssertionError("No patched source hunk contains: " + marker)
    return matches[0]


class AntiXrayRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.anti_xray = ANTI_XRAY.read_text(encoding="utf-8")
        cls.world_config = WORLD_CONFIG.read_text(encoding="utf-8")

    def test_single_chunk_extraction_obfuscates_fast_and_compatibility_paths(self):
        extraction = source_hunk(S21_PATCH, "public static S21PacketChunkData.Extracted func_149269_a(")
        fast_copy = extraction.index("writeChunkData(p_149269_0_, p_149269_1_, layout")
        fast_obfuscate = extraction.index("obfuscateChunkData(p_149269_0_, fast.field_150280_b")
        fast_return = extraction.index("return fast;")
        fallback = source_hunk(S21_PATCH, "return extracted;")
        fallback_obfuscate = fallback.index("obfuscateChunkData(p_149269_0_, extracted.field_150280_b")
        fallback_return = fallback.index("return extracted;")

        self.assertLess(fast_copy, fast_obfuscate)
        self.assertLess(fast_obfuscate, fast_return)
        self.assertLess(fallback_obfuscate, fallback_return)

        helper = source_hunk(S21_PATCH, "public static void obfuscateChunkData(")
        self.assertIn("chunk.worldObj.isRemote || chunkDataMixedIn() || msbMask != 0", helper)
        self.assertIn("config != null && config.antiXray && config.antiXrayInstance != null", helper)
        self.assertIn("sectionMask, int msbMask, byte[] data, int offset, int length", helper)
        self.assertIn("sectionMask, data, offset, length", helper)

    def test_bulk_fast_path_obfuscates_only_the_current_chunk_slice(self):
        bulk = source_hunk(S26_PATCH, "int chunkOffset = j;")
        self.assertLess(bulk.index("int chunkOffset = j;"), bulk.index("writeChunkData(chunk"))
        self.assertLess(bulk.index("writeChunkData(chunk"), bulk.index("obfuscateChunkData(chunk"))
        self.assertIn("this.field_149268_i, chunkOffset, layouts[k].length", bulk)

        fallback = source_hunk(S26_PATCH, "S21PacketChunkData.func_149269_a(chunk, true, 65535)")
        self.assertIn("S21PacketChunkData.func_149269_a(chunk, true, 65535)", fallback)
        self.assertIn("parts[k] = extracted.field_150282_a;", fallback)

    def test_visibility_probe_treats_unloaded_neighbors_as_transparent_without_loading_them(self):
        start = self.anti_xray.index("private static boolean hasTransparentBlockAdjacent(")
        end = self.anti_xray.index("public void updateNearbyBlocks(", start)
        visibility_probe = self.anti_xray[start:end]

        self.assertIn("if (!world.blockExists(x, y, z))", visibility_probe)
        self.assertLess(visibility_probe.index("return true;"), visibility_probe.index("world.getBlock(x, y, z)"))
        self.assertIn("fails open at chunk borders", visibility_probe)

    def test_bulk_slice_bounds_do_not_cross_into_the_next_chunk(self):
        start = self.anti_xray.index(
            "public void obfuscate(int chunkX, int chunkZ, int bitmask, byte[] buffer, int offset, int length,"
        )
        end = self.anti_xray.index("private void updateNearbyBlocks(", start)
        method = self.anti_xray[start:end]

        self.assertIn("offset > buffer.length || length > buffer.length - offset", method)
        self.assertIn("int index = offset;", method)
        self.assertIn("int endIndex = offset + length;", method)
        self.assertIn("if (index >= endIndex)", method)

    def test_block_changes_refresh_nearby_ores_on_the_server_after_population(self):
        hunk = source_hunk(
            WORLD_PATCH,
            "this.notifyBlockOfNeighborChange(p_147459_1_, p_147459_2_, p_147459_3_ + 1",
        )
        neighbor_updates = hunk.index("this.notifyBlockOfNeighborChange(p_147459_1_, p_147459_2_, p_147459_3_ + 1")
        anti_xray = hunk.index("antiXrayConfig.antiXrayInstance.updateNearbyBlocks(")

        self.assertLess(neighbor_updates, anti_xray)
        self.assertIn("if (!this.isRemote && !this.populating)", hunk)
        self.assertIn("p_147459_1_, p_147459_2_, p_147459_3_", hunk[anti_xray:])
        self.assertIn("antiXrayConfig != null && antiXrayConfig.antiXray && antiXrayConfig.antiXrayInstance != null", hunk)

    def test_world_patch_new_hunk_preserves_offsets_for_following_changes(self):
        header_pattern = re.compile(r"@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")
        headers = []
        for line in WORLD_PATCH.read_text(encoding="utf-8").splitlines():
            match = header_pattern.match(line)
            if match:
                old_start, old_count, new_start, new_count = match.groups()
                headers.append((
                    int(old_start), int(old_count or 1),
                    int(new_start), int(new_count or 1),
                ))

        inserted = next(header for header in headers if header[0] == 651)
        following = next(header for header in headers if header[0] == 694)
        old_start, old_count, new_start, new_count = inserted

        self.assertEqual(new_start, 1049)
        self.assertEqual(
            following[2] - (new_start + new_count),
            following[0] - (old_start + old_count),
        )

    def test_invalid_antixray_block_lists_are_filtered_and_engine_mode_is_normalized(self):
        supported_ids = self.anti_xray[
            self.anti_xray.index("private static List<Integer> supportedBlockIds("):
            self.anti_xray.index("private static boolean isLoaded(")
        ]
        self.assertIn("if (configured == null)", supported_ids)
        self.assertIn("value instanceof Number", supported_ids)
        self.assertIn("id >= 0 && id <= 255", supported_ids)
        self.assertIn("number.doubleValue() == (double) id", supported_ids)

        self.assertIn("engineMode != 1 && engineMode != 2", self.world_config)
        self.assertIn("engineMode = 1;", self.world_config)

    def test_engine_mode_two_with_no_valid_replacements_does_not_index_an_empty_array(self):
        start = self.anti_xray.index("switch (config.engineMode)")
        assignment = "buffer[index] = replacementOres[randomOre++];"
        end = self.anti_xray.index(assignment, start) + len(assignment)
        mode_two = self.anti_xray[start:end]

        self.assertIn("case 2:", mode_two)
        self.assertLess(mode_two.index("replacementOres.length == 0"), mode_two.index("replacementOres[randomOre++"))
        self.assertIn("break;", mode_two)


if __name__ == "__main__":
    unittest.main()
