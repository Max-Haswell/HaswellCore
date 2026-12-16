import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/net/minecraftforge/cauldron/VersionInfo.java"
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


class VersionInfoResourceExtractionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_resource_is_staged_before_replacing_the_destination(self):
        resource_extractor = self.source.split("static final class ResourceExtractor", 1)[1]
        copy = method_body(resource_extractor, "static void copy(InputStream inputStream, File path, String resourcePath)")
        self.assertIn('Files.createTempFile(parent, "version-resource-", ".tmp")', copy)
        self.assertIn("ByteStreams.copy(input, output)", copy)
        self.assertIn("replaceResourceFile(stagedFile, destination)", copy)
        self.assertIn("if (stagedFile != null && !moved)", copy)

    def test_resource_replacement_preserves_symlink_and_available_posix_mode(self):
        resource_extractor = self.source.split("static final class ResourceExtractor", 1)[1]
        copy = method_body(resource_extractor, "static void copy(InputStream inputStream, File path, String resourcePath)")
        resolve = method_body(resource_extractor, "private static Path resolveDestination(Path path)")
        self.assertIn("Files.getPosixFilePermissions(destination)", copy)
        self.assertIn("Files.setPosixFilePermissions(stagedFile, permissions)", copy)
        self.assertIn("while (Files.isSymbolicLink(destination))", resolve)
        self.assertIn("Files.readSymbolicLink(destination)", resolve)
        self.assertIn("VersionInfo extraction updates the target without replacing its symlink", self.self_test)

    def test_java_regression_checks_failed_copy_preserves_the_previous_file(self):
        self.assertIn("VersionInfo copy failure preserves the previous destination and closes the stream", self.self_test)
        self.assertIn("VersionInfo rejects a missing resource without truncating the destination", self.self_test)


if __name__ == "__main__":
    unittest.main()
