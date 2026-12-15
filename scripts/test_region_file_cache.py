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

        guard = "if (!create && !file3.exists()) { return null; }"
        self.assertIn('File file3 = new File(file2, "r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca");', source)
        self.assertIn(guard, source)
        self.assertNotIn("if (!create && !file2.exists())", source)
        self.assertLess(source.index(guard), source.index("file2.mkdirs();"))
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


if __name__ == "__main__":
    unittest.main()
