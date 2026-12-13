import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
EXTENDED_BLOCK_STORAGE_PATCH = ROOT / "patches/net/minecraft/world/chunk/storage/ExtendedBlockStorage.java.patch"
WORLD_PATCH = ROOT / "patches/net/minecraft/world/World.java.patch"
BIOME_DECORATOR_PATCH = ROOT / "patches/net/minecraft/world/biome/BiomeDecorator.java.patch"
ANVIL_CHUNK_LOADER_PATCH = ROOT / "patches/net/minecraft/world/chunk/storage/AnvilChunkLoader.java.patch"


def patched_hunks(path):
    """Return each patch hunk as the source text it produces (context + additions)."""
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
            # Removed source lines are intentionally omitted.
    if current is not None:
        hunks.append("\n".join(current))
    return hunks


def source_hunk(path, marker):
    matches = [hunk for hunk in patched_hunks(path) if marker in hunk]
    if not matches:
        raise AssertionError("No patched source hunk contains: " + marker)
    return matches[0]


def patched_source(path):
    return "\n".join(patched_hunks(path))


class PatchLifecycleRegressionTests(unittest.TestCase):
    def test_banned_block_ids_are_cleared_during_section_validation(self):
        getter = source_hunk(EXTENDED_BLOCK_STORAGE_PATCH, "return Block.getBlockById(l);")
        self.assertNotIn("instantRemoval", getter)
        self.assertNotIn("return Blocks.air", getter)
        self.assertIn("return Block.getBlockById(l);", getter)

        cleanup = source_hunk(EXTENDED_BLOCK_STORAGE_PATCH, "public void removeInvalidBlocks()")
        self.assertIn("java.util.List<Integer> instantRemovalIds", cleanup)
        self.assertEqual(3, cleanup.count("instantRemovalIds.contains(l)"))
        self.assertGreaterEqual(cleanup.count("blkIds[off] = 0;"), 3)
        self.assertIn("ext[off2] &= 0xF0;", cleanup)
        self.assertIn("ext[off2] &= 0x0F;", cleanup)
        self.assertIn("this.blockRefCount = cntNonEmpty;", cleanup)
        self.assertIn("this.tickRefCount = cntTicking;", cleanup)

    def test_entity_tick_timer_stops_in_finally_before_exception_handler(self):
        hunk = source_hunk(WORLD_PATCH, "MinecraftTimings.tickEntityTimer.startTiming()")
        self.assertRegex(
            hunk,
            re.compile(
                r"tickEntityTimer\.startTiming\(\);.*?"
                r"try\s*\{\s*this\.updateEntity\(entity\);\s*\}\s*"
                r"finally\s*\{\s*MinecraftTimings\.tickEntityTimer\.stopTiming\(\);",
                re.DOTALL,
            ),
        )
        self.assertIn("catch (Throwable throwable1)", hunk)
        self.assertLess(hunk.index("tickEntityTimer.stopTiming()"), hunk.index("catch (Throwable throwable1)"))

    def test_biome_decorator_uses_bounded_interruptible_lock_wait(self):
        patch_source = patched_source(BIOME_DECORATOR_PATCH)
        lock_hunk = source_hunk(BIOME_DECORATOR_PATCH, "tryLock(10L, TimeUnit.SECONDS)")
        self.assertIn("import java.util.concurrent.TimeUnit;", patch_source)
        self.assertIn("catch (InterruptedException interruptedException)", lock_hunk)
        self.assertIn("Thread.currentThread().interrupt();", lock_hunk)
        self.assertIn("if (!lockAcquired)", lock_hunk)
        self.assertNotIn("Thread.sleep", patch_source)
        self.assertNotIn("decorateLock.isLocked()", patch_source)
        self.assertLess(lock_hunk.index("this.genDecorations(p_150512_3_);"), lock_hunk.index("finally"))
        self.assertLess(lock_hunk.index("finally"), lock_hunk.index("decorateLock.unlock();"))

    def test_chunk_save_queue_keeps_fifo_with_constant_time_head_removal(self):
        patch_source = patched_source(ANVIL_CHUNK_LOADER_PATCH)
        self.assertIn("private LinkedList chunksToRemove = new LinkedList();", patch_source)
        self.assertIn("import java.util.ListIterator;", patch_source)

        writer = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "public boolean writeNextIO()")
        self.assertIn("synchronized (this.syncLockObject)", writer)
        self.assertIn("this.chunksToRemove.removeFirst()", patch_source)

        replacement = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "ListIterator iterator = this.chunksToRemove.listIterator()")
        self.assertIn("iterator.next()", replacement)
        self.assertIn("p_75824_1_", replacement)
        self.assertIn("iterator.set(new AnvilChunkLoader.PendingChunk", replacement)
        self.assertIn("this.chunksToRemove.add(new AnvilChunkLoader.PendingChunk", replacement)
        self.assertGreater(
            replacement.index("this.chunksToRemove.add(new AnvilChunkLoader.PendingChunk"),
            replacement.index("iterator.set(new AnvilChunkLoader.PendingChunk"),
        )
        self.assertNotIn("this.chunksToRemove.get(i)", patch_source)
        self.assertNotIn("this.chunksToRemove.set(i,", patch_source)
        self.assertNotIn("this.chunksToRemove.remove(0)", patch_source)


if __name__ == "__main__":
    unittest.main()
