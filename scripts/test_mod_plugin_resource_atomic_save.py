import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/api/HaswellCoreModPlugin.java"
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


class ModPluginResourceAtomicSaveTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_atomic_resource_save_resolves_symlinks_and_preserves_permissions(self):
        save = method_body(self.source, "public void saveResource(String resourcePath, boolean replace)")
        resolve = method_body(self.source, "private static Path resolveResourceDestination(Path path)")
        self.assertIn("resolveResourceDestination(resolved)", save)
        self.assertIn("Files.getPosixFilePermissions(destination)", save)
        self.assertIn("Files.setPosixFilePermissions(temporaryFile.toPath(), permissions)", save)
        self.assertIn("while (Files.isSymbolicLink(destination))", resolve)
        self.assertIn("Files.readSymbolicLink(destination)", resolve)
        self.assertIn("mod-plugin resource replacement updates a symlink target", self.self_test)

    def test_failed_resource_replacement_remains_staged(self):
        save = method_body(self.source, "public void saveResource(String resourcePath, boolean replace)")
        self.assertIn("Files.createTempFile(outParent.toPath(), \"hccore-\", \".tmp\")", save)
        self.assertIn("replaceResourceFile(temporaryFile.toPath(), destination)", save)
        self.assertIn("temporaryFile.delete()", save)
        self.assertIn("saveResource preserves the previous target when replacement input fails", self.self_test)


if __name__ == "__main__":
    unittest.main()
