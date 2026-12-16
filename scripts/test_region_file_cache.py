import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PATCH = ROOT / "patches/net/minecraft/world/chunk/storage/RegionFileCache.java.patch"


def patched_hunks(path):
    """Return the source text produced by each patch hunk (context plus additions)."""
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


class RegionFileCacheTests(unittest.TestCase):
    def test_non_creating_chunk_existence_check_requires_the_region_file(self):
        source = next(
            hunk for hunk in patched_hunks(PATCH) if "createOrLoadRegionFile(File worldDir, int chunkX, int chunkZ, boolean create)" in hunk
        )

        guard = "if (!create && !file3.exists())"
        cached_miss = "if (!create && MISSING_REGIONS_BY_FILE.get(file3) != null) { return null; }"
        self.assertIn('File file3 = new File(file2, "r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca");', source)
        self.assertIn(cached_miss, source)
        self.assertIn(guard, source)
        self.assertIn("rememberMissingRegionFile(file3);", source)
        self.assertNotIn("if (!create && !file2.exists())", source)
        self.assertLess(source.index(cached_miss), source.index(guard))
        self.assertLess(source.index("rememberMissingRegionFile(file3);"), source.index("file2.mkdirs();"))
        self.assertLess(source.index(guard), source.index("new RegionFile(file3)"))

    def test_chunk_existence_caller_uses_non_creating_lookup(self):
        loader_patch = (ROOT / "patches/net/minecraft/world/chunk/storage/AnvilChunkLoader.java.patch").read_text(
            encoding="utf-8"
        )

        self.assertIn(
            "RegionFileCache.createOrLoadRegionFile(this.chunkSaveLocation, i, j, false)",
            loader_patch,
        )
        self.assertIn("return region != null && region.chunkExists(i & 31, j & 31);", loader_patch)

    def test_missing_region_cache_is_bounded_and_lru(self):
        source = "\n".join(patched_hunks(PATCH))

        missing_map = (
            "private static final Map<File, Boolean> MISSING_REGIONS_BY_FILE = "
            "new LinkedHashMap<File, Boolean>(HaswellCoreConfigs.configs.haswell_chunkCacheSize, 0.75f, true);"
        )
        self.assertIn(missing_map, source)
        self.assertIn("int maxEntries = Math.max(1, HaswellCoreConfigs.configs.haswell_chunkCacheSize);", source)
        self.assertIn("while (MISSING_REGIONS_BY_FILE.size() > maxEntries)", source)
        self.assertIn("iterator.remove();", source)

    def test_missing_region_cache_is_invalidated_on_create_and_clear(self):
        create_method = next(
            hunk for hunk in patched_hunks(PATCH)
            if "createOrLoadRegionFile(File worldDir, int chunkX, int chunkZ, boolean create)" in hunk
        )
        clear_method = next(
            hunk for hunk in patched_hunks(PATCH)
            if "public static synchronized void clearRegionFileReferences()" in hunk
        )
        lookup_method = next(
            hunk for hunk in patched_hunks(PATCH)
            if "getRegionFileIfExists(File worldDir, int chunkX, int chunkZ)" in hunk
        )

        miss_check = create_method.index("if (!create && !file3.exists())")
        create_invalidation = create_method.index("MISSING_REGIONS_BY_FILE.remove(file3);", miss_check)
        self.assertLess(miss_check, create_invalidation)
        self.assertLess(create_invalidation, create_method.index("if (!file2.exists())"))
        self.assertIn("MISSING_REGIONS_BY_FILE.clear();", clear_method)
        self.assertIn("MISSING_REGIONS_BY_FILE.get(file2) != null", lookup_method)
        self.assertIn("rememberMissingRegionFile(file2);", lookup_method)
        self.assertIn("MISSING_REGIONS_BY_FILE.remove(file2);", lookup_method)


if __name__ == "__main__":
    unittest.main()
