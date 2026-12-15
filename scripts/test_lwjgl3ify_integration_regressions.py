import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/Lwjgl3ifyIntegration.java"


class Lwjgl3ifyIntegrationRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")

    def test_optional_linkage_errors_do_not_escape_bootstrap(self):
        source = self.source
        missing = source.index("catch (ClassNotFoundException e)")
        linkage = source.index("catch (LinkageError e)")
        generic = source.index("catch (Exception e)", linkage)
        self.assertLess(missing, linkage)
        self.assertLess(linkage, generic)
        handler = source[linkage:generic]
        self.assertIn("extensible enum registration skipped", handler)
        self.assertIn("e.printStackTrace();", handler)


if __name__ == "__main__":
    unittest.main()
