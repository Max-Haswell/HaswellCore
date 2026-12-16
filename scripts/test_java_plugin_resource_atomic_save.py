import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "bukkit/src/main/java/org/bukkit/plugin/java/JavaPlugin.java"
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


class JavaPluginResourceAtomicSaveTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_embedded_resource_copy_is_staged_and_preserves_replace_false(self):
        copy = method_body(
            self.source,
            "static boolean copyResourceAtomically(InputStream inputStream, File outFile, boolean replace)",
        )
        self.assertIn("inputStream.close()", copy)
        self.assertIn("Files.createTempFile(parent, \"bukkit-resource-\", \".tmp\")", copy)
        self.assertIn("ByteStreams.copy(inputStream, output)", copy)
        self.assertIn("output.close()", copy)
        self.assertIn("if (replace)", copy)
        self.assertIn("Files.move(stagedFile, destination)", copy)
        self.assertIn("if (stagedFile != null && !moved)", copy)

    def test_resource_copy_preserves_symlinks_and_posix_permissions(self):
        copy = method_body(
            self.source,
            "static boolean copyResourceAtomically(InputStream inputStream, File outFile, boolean replace)",
        )
        resolve = method_body(self.source, "private static Path resolveResourceTarget(Path path)")
        self.assertIn("Files.getPosixFilePermissions(destination)", copy)
        self.assertIn("Files.setPosixFilePermissions(stagedFile, permissions)", copy)
        self.assertIn("while (Files.isSymbolicLink(destination))", resolve)
        self.assertIn("Files.readSymbolicLink(destination)", resolve)

    def test_save_resource_checks_lexical_path_and_java_test_covers_failed_copy(self):
        save = method_body(self.source, "public void saveResource(String resourcePath, boolean replace)")
        self.assertIn("if (!outputPath.startsWith(dataRoot))", save)
        self.assertIn("copyResourceAtomically(in, outFile, replace)", save)
        self.assertIn("failed Bukkit resource copy leaves the previous file intact", self.self_test)
        self.assertIn("Bukkit saveResource(false) preserves existing files", self.self_test)


if __name__ == "__main__":
    unittest.main()
