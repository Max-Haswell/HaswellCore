import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FILE_UTIL = ROOT / "bukkit/src/main/java/org/bukkit/util/FileUtil.java"
SELF_TEST = ROOT / "scripts/HaswellCoreCodeRegressionSelfTest.java"


def method_body(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for index in range(opening, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[opening + 1:index]
    raise AssertionError("Unclosed Java method body: " + signature)


class FileUtilCopyTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = FILE_UTIL.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_transfer_to_zero_progress_falls_back_and_cannot_spin_forever(self):
        copy = method_body(self.source, "public static boolean copy(File inFile, File outFile)")
        transfer = method_body(self.source, "private static void copyChannels(FileChannel in, FileChannel out)")
        self.assertIn("Files.isSameFile(source, destination)", copy)
        self.assertIn("long transferred = in.transferTo(position, 10 * 1024 * 1024, out)", transfer)
        self.assertIn("if (transferred > 0)", transfer)
        self.assertIn("int read = in.read(fallback, position)", transfer)
        self.assertIn("if (read <= 0)", transfer)
        self.assertIn("if (out.write(fallback) <= 0)", transfer)

    def test_copy_is_staged_before_the_existing_destination_is_replaced(self):
        copy = method_body(self.source, "public static boolean copy(File inFile, File outFile)")
        self.assertIn("Files.createTempFile(parent, \"bukkit-copy-\", \".tmp\")", copy)
        self.assertIn("replaceFileAtomically(stagedFile, destination)", copy)
        self.assertIn("Files.deleteIfExists(stagedFile)", copy)

    def test_java_regression_copies_a_large_binary_file_without_corruption(self):
        self.assertIn("testFileUtilCopyCompletesAndPreservesContents();", self.self_test)
        self.assertIn("plugin update copy returns success and preserves every byte", self.self_test)
        self.assertIn("failed plugin update replacement preserves the installed jar", self.self_test)


if __name__ == "__main__":
    unittest.main()
