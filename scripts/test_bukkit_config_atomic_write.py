import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FILE_CONFIGURATION = ROOT / "bukkit/src/main/java/org/bukkit/configuration/file/FileConfiguration.java"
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


class BukkitConfigAtomicWriteTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = FILE_CONFIGURATION.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_yaml_is_staged_before_existing_configuration_is_replaced(self):
        save = method_body(self.source, "public void save(File file)")
        self.assertIn("String data = saveToString()", save)
        self.assertIn("Files.createTempFile(parent, \"bukkit-config-\", \".tmp\")", save)
        self.assertIn("writer.write(data)", save)
        self.assertIn("replaceFileAtomically(stagedFile, destination)", save)
        self.assertNotIn("new FileOutputStream(file)", save)
        self.assertIn("Files.deleteIfExists(stagedFile)", save)

    def test_atomic_replacement_preserves_symlinks_and_permissions(self):
        self.assertIn("resolveSaveTarget(file)", self.source)
        self.assertIn("while (java.nio.file.Files.isSymbolicLink(destination))", self.source)
        self.assertIn("getPosixFilePermissions(destination)", self.source)
        replace = method_body(self.source, "static void replaceFileAtomically(Path stagedFile, Path destination)")
        self.assertIn("StandardCopyOption.ATOMIC_MOVE", replace)
        self.assertIn("StandardCopyOption.REPLACE_EXISTING", replace)

    def test_java_regression_checks_success_and_failed_replacement(self):
        self.assertIn("testBukkitYamlSaveStagesBeforeReplacing();", self.self_test)
        self.assertIn("failed Bukkit config replacement leaves the last good file intact", self.self_test)


if __name__ == "__main__":
    unittest.main()
