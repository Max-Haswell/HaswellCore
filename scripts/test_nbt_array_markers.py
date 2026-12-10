import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PARSER = ROOT / "src/main/java/io/github/haswellcore/nbt/HaswellCore_JsonToNBT.java"


class NbtArrayMarkerTests(unittest.TestCase):
    def test_legacy_parser_accepts_only_supported_byte_and_int_array_markers(self):
        source = PARSER.read_text(encoding="utf-8")
        start = source.index("private NBTBase readArrayTag()")
        end = source.index("private <T extends Number> List<T> readArray", start)
        method = source[start:end]

        self.assertIn("currentChar == 'B'", method)
        self.assertIn("currentChar == 'I'", method)
        self.assertIn("Invalid array type", method)
        self.assertNotIn("currentChar == 'L'", method)


if __name__ == "__main__":
    unittest.main()
