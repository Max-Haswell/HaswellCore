import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MAPPER = ROOT / "src/main/java/io/github/haswellcore/util/config/BaseConfigMapper.java"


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


class YamlConfigAtomicWriteTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = MAPPER.read_text(encoding="utf-8")

    def test_yaml_is_fully_serialized_before_the_existing_file_is_replaced(self):
        save = method_body(self.source, "protected void saveToYaml()")
        self.assertIn("yaml.dump(root.getValues(true))", save)
        self.assertIn("writeAtomically(CONFIG_FILE, writeLines.toString())", save)
        self.assertLess(save.index("yaml.dump(root.getValues(true))"), save.index("writeAtomically("))
        self.assertNotIn("new FileOutputStream(CONFIG_FILE)", save)

    def test_staged_file_is_written_in_the_destination_directory_then_moved(self):
        writer = method_body(self.source, "static void writeAtomically(File target, String content)")
        self.assertIn("Path destination = resolveSymbolicLinkTarget(target.toPath())", writer)
        self.assertIn("Files.createTempFile(parent", writer)
        self.assertIn("Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)", writer)
        self.assertIn("writer.write(content)", writer)
        atomic_move = writer.index("StandardCopyOption.ATOMIC_MOVE")
        self.assertLess(writer.index("writer.write(content)"), atomic_move)
        self.assertIn("Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING)", writer)
        self.assertIn("Files.deleteIfExists(temporary)", writer)

    def test_config_symlinks_and_existing_file_permissions_are_preserved(self):
        writer = method_body(self.source, "static void writeAtomically(File target, String content)")
        self.assertIn("resolveSymbolicLinkTarget(target.toPath())", writer)
        self.assertIn("Files.getPosixFilePermissions(destination)", writer)
        self.assertIn("Files.setPosixFilePermissions(temporary, permissions)", writer)
        links = method_body(self.source, "private static Path resolveSymbolicLinkTarget(Path path)")
        self.assertIn("while (Files.isSymbolicLink(destination))", links)
        self.assertIn("visited.add(destination)", links)


if __name__ == "__main__":
    unittest.main()
