import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CONFIGURATION = ROOT / "forge/src/main/java/net/minecraftforge/common/config/Configuration.java"
CHUNK_MANAGER = ROOT / "forge/src/main/java/net/minecraftforge/common/ForgeChunkManager.java"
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


class ForgeConfigAtomicReplacementTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = CONFIGURATION.read_text(encoding="utf-8")
        cls.chunk_manager = CHUNK_MANAGER.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_forge_config_is_staged_and_replaced_without_deleting_the_old_file(self):
        save = method_body(self.source, "public void save()")
        self.assertIn("Files.createTempFile(parent,", save)
        self.assertIn("resolveConfigTarget(file.getAbsoluteFile().toPath())", save)
        self.assertIn("replaceConfigFile(stagedFile, target)", save)
        self.assertIn("Files.getPosixFilePermissions(target)", save)
        self.assertIn("Files.setPosixFilePermissions(stagedFile, permissions)", save)
        self.assertNotIn("file.delete()", save)
        self.assertNotIn("tmpFile.renameTo(file)", save)
        self.assertIn("Files.deleteIfExists(stagedFile)", save)

    def test_config_target_resolution_preserves_symlinks(self):
        resolve = method_body(self.source, "static Path resolveConfigTarget(Path path)")
        self.assertIn("while (Files.isSymbolicLink(target))", resolve)
        self.assertIn("Files.readSymbolicLink(target)", resolve)
        self.assertIn("Symbolic link loop in configuration path", resolve)
        self.assertIn("Forge config replacement updates the target without replacing its symlink", self.self_test)

    def test_corrupt_config_backup_does_not_silently_overwrite_recovery_files(self):
        constructor = method_body(self.source, "public Configuration(File file, String configVersion)")
        self.assertIn("moveCorruptConfigToBackup(file.toPath(), fileBak.toPath())", constructor)
        self.assertNotIn("file.renameTo(fileBak)", constructor)
        move = method_body(self.source, "static void moveCorruptConfigToBackup(Path source, Path backup)")
        self.assertIn("Files.exists(backup, LinkOption.NOFOLLOW_LINKS)", move)
        self.assertIn("Files.move(source, backup)", move)
        self.assertNotIn("StandardCopyOption.REPLACE_EXISTING", move)
        self.assertIn("corrupt-config backup never overwrites an earlier recovery copy", self.self_test)

    def test_replace_helper_uses_atomic_move_and_safe_fallback(self):
        replace = method_body(self.source, "static void replaceConfigFile(Path stagedFile, Path target)")
        self.assertIn("StandardCopyOption.REPLACE_EXISTING", replace)
        self.assertIn("StandardCopyOption.ATOMIC_MOVE", replace)
        self.assertIn("catch (AtomicMoveNotSupportedException | FileAlreadyExistsException", replace)

    def test_chunk_loading_config_backup_preserves_the_previous_backup_on_failure(self):
        capture = method_body(self.chunk_manager, "static void captureConfig(File configDir)")
        self.assertIn("moveInvalidConfigToBackup(cfgFile.toPath(), dest.toPath())", capture)
        self.assertNotIn("dest.delete()", capture)
        self.assertNotIn("cfgFile.renameTo(dest)", capture)
        move = method_body(
            self.chunk_manager,
            "static void moveInvalidConfigToBackup(Path source, Path destination)",
        )
        self.assertIn("StandardCopyOption.ATOMIC_MOVE", move)
        self.assertIn("StandardCopyOption.REPLACE_EXISTING", move)
        self.assertIn("previous backup was left untouched", capture)

    def test_java_regression_checks_success_and_failure_preserve_old_config(self):
        self.assertIn("testForgeConfigReplacementPreservesOldFileOnFailure();", self.self_test)
        self.assertIn("failed Forge config replacement leaves the previous file intact", self.self_test)
        self.assertIn("failed invalid-config backup leaves the previous backup intact", self.self_test)


if __name__ == "__main__":
    unittest.main()
