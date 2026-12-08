import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile
import hashlib

SCRIPT = Path(__file__).with_name("check-gravit-authlib-archive.py")
SPEC = importlib.util.spec_from_file_location("check_gravit_authlib_archive", SCRIPT)
CHECKER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CHECKER)


class GravitAuthlibArchiveTests(unittest.TestCase):
    def make_fixture(self, root, packaged_jar=None, sidecar=None, packaged_sidecar=None):
        root = Path(root)
        jar = root / "server-1.7.10.jar"
        jar.write_bytes(b"gravit-patched-server-jar")
        md5 = hashlib.md5(jar.read_bytes()).hexdigest()
        sidecar_path = root / "server-1.7.10.jar.md5"
        sidecar_path.write_text(sidecar if sidecar is not None else md5, encoding="ascii")
        archive_path = root / "libraries.zip"
        with zipfile.ZipFile(archive_path, "w") as archive:
            archive.writestr(
                CHECKER.ARCHIVE_SERVER_JAR,
                packaged_jar if packaged_jar is not None else jar.read_bytes(),
            )
            archive.writestr(
                CHECKER.ARCHIVE_SERVER_JAR + ".md5",
                packaged_sidecar if packaged_sidecar is not None else md5,
            )
        return archive_path, jar, sidecar_path, md5

    def test_accepts_patched_jar_and_matching_sidecar(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, jar, sidecar, md5 = self.make_fixture(temp)
            self.assertEqual(CHECKER.verify(archive, jar, sidecar), md5)

    def test_rejects_archive_with_different_server_jar(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, jar, sidecar, _ = self.make_fixture(temp, packaged_jar=b"vanilla-server-jar")
            with self.assertRaisesRegex(ValueError, "different server-1.7.10.jar"):
                CHECKER.verify(archive, jar, sidecar)

    def test_rejects_mismatched_archive_sidecar(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, jar, sidecar, _ = self.make_fixture(temp, packaged_sidecar="0" * 32)
            with self.assertRaisesRegex(ValueError, "checksum sidecar is wrong"):
                CHECKER.verify(archive, jar, sidecar)

    def test_rejects_invalid_source_sidecar(self):
        with tempfile.TemporaryDirectory() as temp:
            archive, jar, sidecar, _ = self.make_fixture(temp, sidecar="0" * 32)
            with self.assertRaisesRegex(ValueError, "sidecar does not match"):
                CHECKER.verify(archive, jar, sidecar)


if __name__ == "__main__":
    unittest.main()
