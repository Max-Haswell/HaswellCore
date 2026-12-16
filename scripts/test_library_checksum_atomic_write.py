import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/LibraryManager.java"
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


class LibraryChecksumAtomicWriteTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_checksum_record_is_staged_before_atomic_replacement(self):
        writer = method_body(self.source, "static void writeChecksumAtomically(Path checksumFile, String checksum)")
        self.assertIn("Files.createTempFile(parent, \".haswell-checksum-\", \".tmp\")", writer)
        self.assertIn("Files.write(temporary, contents)", writer)
        self.assertIn("StandardCopyOption.ATOMIC_MOVE", writer)
        self.assertIn("StandardCopyOption.REPLACE_EXISTING", writer)
        self.assertIn("Files.deleteIfExists(temporary)", writer)

    def test_checksum_writer_preserves_symlink_and_existing_file_mode(self):
        writer = method_body(self.source, "static void writeChecksumAtomically(Path checksumFile, String checksum)")
        resolver = method_body(self.source, "private static Path resolveChecksumTarget(Path path)")
        self.assertIn("Files.getPosixFilePermissions(destination)", writer)
        self.assertIn("Files.setPosixFilePermissions(temporary, permissions)", writer)
        self.assertIn("while (Files.isSymbolicLink(destination))", resolver)
        self.assertIn("Files.readSymbolicLink(destination)", resolver)
        self.assertIn("checksum update preserves the target of a configured symlink", self.self_test)

    def test_java_regression_checks_failed_checksum_write_keeps_previous_record(self):
        self.assertIn("testLibraryChecksumWriteIsAtomic();", self.self_test)
        self.assertIn("failed checksum staging preserves the previous integrity record", self.self_test)


if __name__ == "__main__":
    unittest.main()
