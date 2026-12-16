import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "forge/src/main/java/net/minecraftforge/common/UsernameCache.java"
SELF_TEST = ROOT / "scripts/HaswellCoreCodeRegressionSelfTest.java"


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
    raise AssertionError("Unclosed Java method body: " + signature)


class UsernameCacheAtomicSaveTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_cache_writes_are_staged_and_preserve_existing_permissions(self):
        write = method_body(self.source, "static void writeAtomically(String data, File target)")
        self.assertIn('Files.createTempFile(parent, "usernamecache-"', write)
        self.assertIn("Files.write(stagedFile, contents)", write)
        self.assertIn("replaceCacheFile(stagedFile, destination)", write)
        self.assertIn("Files.setPosixFilePermissions(stagedFile, permissions)", write)
        self.assertIn("Files.deleteIfExists(stagedFile)", write)

    def test_async_cache_writes_skip_stale_snapshots(self):
        save = method_body(self.source, "protected static void save()")
        self.assertIn("synchronized (CACHE_LOCK)", save)
        self.assertIn("generation = ++saveGeneration", save)
        thread = method_body(self.source, "public void run()")
        self.assertIn("synchronized (saveFile)", thread)
        self.assertIn("if (generation != saveGeneration) return;", thread)
        self.assertIn("writeAtomically(data, saveFile)", thread)
        self.assertNotIn("Files.write(data, saveFile, charset)", thread)

    def test_read_io_error_does_not_delete_a_potentially_valid_cache(self):
        load = method_body(self.source, "protected static void load()")
        self.assertIn("leaving it untouched", load)
        self.assertNotIn("saveFile.delete();", load.split("catch (IOException e)", 1)[1])

    def test_java_regression_checks_atomic_write_failure_and_symlink_handling(self):
        self.assertIn("testUsernameCacheSaveStagesBeforeReplacing();", self.self_test)
        self.assertIn("failed username-cache staging preserves the previous JSON file", self.self_test)
        self.assertIn("username-cache update preserves a configured symlink", self.self_test)


if __name__ == "__main__":
    unittest.main()
