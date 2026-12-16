import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
EXTENDED_BLOCK_STORAGE_PATCH = ROOT / "patches/net/minecraft/world/chunk/storage/ExtendedBlockStorage.java.patch"
CHUNK_PATCH = ROOT / "patches/net/minecraft/world/chunk/Chunk.java.patch"
WORLD_PATCH = ROOT / "patches/net/minecraft/world/World.java.patch"
BIOME_DECORATOR_PATCH = ROOT / "patches/net/minecraft/world/biome/BiomeDecorator.java.patch"
ANVIL_CHUNK_LOADER_PATCH = ROOT / "patches/net/minecraft/world/chunk/storage/AnvilChunkLoader.java.patch"
EVENT_BUS_PATCH = ROOT / "patches/cpw/mods/fml/common/eventhandler/EventBus.java.patch"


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

    def test_banned_block_ids_are_rejected_on_runtime_chunk_writes(self):
        setter = source_hunk(CHUNK_PATCH, "public boolean func_150807_a(")
        self.assertIn("int haswell_blockId = p_150807_4_ == null ? 0 : Block.getIdFromBlock(p_150807_4_);", setter)
        self.assertIn("if (haswell_blockId > 0", setter)
        self.assertIn(
            "HaswellCoreConfigs.configs.cauldron_protection_instantRemoval.contains(haswell_blockId)",
            setter,
        )
        self.assertIn("return false;", setter)
        self.assertLess(setter.index("if (haswell_blockId > 0"), setter.index("int i1 = p_150807_3_"))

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

    def test_out_of_world_entity_returns_balance_profiler_and_timing_scopes(self):
        coordinate_hunk = source_hunk(WORLD_PATCH, "HaswellCore (UltramineCore #081) start")
        self.assertEqual(2, coordinate_hunk.count("this.theProfiler.endSection();"))
        self.assertRegex(
            coordinate_hunk,
            re.compile(
                r"if \(Double\.isNaN\(p_72866_1_\.posX\).*?"
                r"this\.theProfiler\.endSection\(\);\s*return;",
                re.DOTALL,
            ),
        )
        self.assertRegex(
            coordinate_hunk,
            re.compile(
                r"if \(Double\.isNaN\(p_72866_1_\.posZ\).*?"
                r"this\.theProfiler\.endSection\(\);\s*return;",
                re.DOTALL,
            ),
        )
        patch_source = patched_source(WORLD_PATCH)
        self.assertRegex(
            patch_source,
            re.compile(
                r"p_72866_1_\.tickTimer\.startTiming\(\);.*?"
                r"try\s*\{.*?finally\s*\{\s*"
                r"p_72866_1_\.tickTimer\.stopTiming\(\);",
                re.DOTALL,
            ),
        )

    def test_entity_tick_metric_counts_only_actual_updates_once(self):
        patch_source = patched_source(WORLD_PATCH)
        hunk = source_hunk(WORLD_PATCH, "++TimingHistory.entityTicks;")
        self.assertEqual(1, patch_source.count("TimingHistory.entityTicks"))
        self.assertNotIn("TimingHistory.entityTicks +=", patch_source)
        self.assertIn("// Paper - count only entities actually ticked", hunk)
        self.assertLess(hunk.index("++TimingHistory.entityTicks;"), hunk.index("this.updateEntity(entity);"))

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
        self.assertLess(lock_hunk.index("finally"), lock_hunk.index("this.currentWorld = null;"))
        self.assertLess(lock_hunk.index("this.currentWorld = null;"), lock_hunk.index("this.randomGenerator = null;"))
        self.assertLess(lock_hunk.index("this.randomGenerator = null;"), lock_hunk.index("decorateLock.unlock();"))
        self.assertNotIn("Thaumcraft causes an NPE", patch_source)

    def test_chunk_save_aborts_when_session_lock_is_lost(self):
        save = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "public void saveChunk(")
        self.assertIn("p_75816_1_.checkSessionLock();", save)
        self.assertIn("HaswellCore - abort saving after losing ownership", save)
        self.assertNotIn("catch (MinecraftException", save)
        self.assertNotIn("ex.printStackTrace();", save)

    def test_custom_forge_event_registration_records_owner_for_exception_diagnostics(self):
        registration = source_hunk(EVENT_BUS_PATCH, "public void haswell_register(")
        self.assertIn("listenerOwners.put(target, owner);", registration)
        self.assertLess(
            registration.index("listenerOwners.put(target, owner);"),
            registration.index("event.getListenerList().register(busID, listener.getPriority(), listener);"),
        )

        owner_lookup = source_hunk(EVENT_BUS_PATCH, "private ModContainer haswell_ownerOf(")
        self.assertIn("this.listenerOwners.get(haswell_entry.getKey())", owner_lookup)

    def test_chunk_save_queue_indexes_fifo_and_preserves_hodgepodge_hooks(self):
        # GTNH's storage mixins shadow both vanilla fields and redirect these exact call sites.
        patch_source = patched_source(ANVIL_CHUNK_LOADER_PATCH)
        self.assertIn("import java.util.AbstractList;", patch_source)
        self.assertIn("import java.util.LinkedHashMap;", patch_source)
        self.assertIn(
            "private final LinkedHashMap<ChunkCoordIntPair, PendingChunk> pendingChunks = new LinkedHashMap<ChunkCoordIntPair, PendingChunk>();",
            patch_source,
        )
        self.assertIn("LinkedHashMap owns the FIFO queue and indexes pending chunks by coordinate in O(1)", patch_source)
        self.assertIn("private List chunksToRemove = new PendingChunkList(this.pendingChunks);", patch_source)
        self.assertIn("Hodgepodge GTNH shadows this vanilla List and redirects its remove(int) call in writeNextIO.", patch_source)
        self.assertIn("private Set pendingAnvilChunksCoordinates = new HashSet();", patch_source)
        self.assertIn("Hodgepodge GTNH shadows this vanilla Set as field_75826_b.", patch_source)
        self.assertNotIn("ListIterator", patch_source)

        exists = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "this.pendingChunks.containsKey(chunkcoordintpair)")
        self.assertIn("synchronized (this.syncLockObject)", exists)
        self.assertIn("this.pendingAnvilChunksCoordinates.contains(chunkcoordintpair)", exists)
        self.assertIn("return true;", exists)

        loading = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "this.pendingChunks.get(chunkcoordintpair)")
        self.assertIn("this.pendingAnvilChunksCoordinates.contains(chunkcoordintpair)", loading)
        self.assertIn("nbttagcompound = pendingChunk.nbtTags;", loading)
        self.assertNotIn("while (iter.hasNext())", loading)

        replacement = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "boolean alreadyQueued = this.pendingChunks.containsKey(p_75824_1_)")
        self.assertIn("this.pendingChunks.put(p_75824_1_, new AnvilChunkLoader.PendingChunk", replacement)
        self.assertIn("if (!alreadyQueued)", replacement)
        self.assertIn("this.pendingAnvilChunksCoordinates.add(p_75824_1_);", replacement)
        self.assertLess(
            replacement.index("this.pendingChunks.put(p_75824_1_"),
            replacement.index("if (!alreadyQueued)"),
        )
        self.assertLess(replacement.index("if (!alreadyQueued)"), replacement.index("queueIO(this)"))
        self.assertIn("ThreadedFileIOBase.threadedIOInstance.queueIO(this);", replacement)
        self.assertNotIn("this.chunksToRemove.add(", replacement)

        writer = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "public boolean writeNextIO()")
        self.assertIn("synchronized (this.syncLockObject)", writer)
        self.assertIn("this.pendingChunks.isEmpty()", writer)
        self.assertIn("this.chunksToRemove.remove(0)", writer)
        self.assertIn("this.pendingAnvilChunksCoordinates.remove(pendingchunk.chunkCoordinate);", writer)
        self.assertNotIn("pendingChunks.values().iterator()", writer)
        self.assertIn("CompressedStreamTools.write(p_75821_1_.nbtTags, dataoutputstream);", patch_source)

        adapter = source_hunk(ANVIL_CHUNK_LOADER_PATCH, "private static class PendingChunkList")
        self.assertIn("extends AbstractList<PendingChunk>", adapter)
        self.assertIn("return this.pendingChunks.size();", adapter)
        self.assertIn("return this.pendingChunks.isEmpty();", adapter)
        self.assertIn("this.pendingChunks.values().iterator()", adapter)
        self.assertIn("iterator.remove();", adapter)
        self.assertIn("public PendingChunk remove(int index)", adapter)
        self.assertIn("public PendingChunk set(int index, PendingChunk element)", adapter)


if __name__ == "__main__":
    unittest.main()
