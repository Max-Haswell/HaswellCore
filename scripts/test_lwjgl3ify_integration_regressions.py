import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/Lwjgl3ifyIntegration.java"
GLUE_SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/Lwjgl3ifyGlue.java"
HOOK_SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/HaswellCoremodHook.java"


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

    def test_java_version_check_handles_unexpected_specification_values(self):
        glue = GLUE_SOURCE.read_text(encoding="utf-8")
        self.assertIn('System.getProperty("java.specification.version", "")', glue)
        self.assertIn('"1.8".equals(specVer) || "8".equals(specVer)', glue)
        self.assertIn('"17".equals(specVer)', glue)

    def test_java_compatibility_check_runs_during_coremod_bootstrap(self):
        hook = HOOK_SOURCE.read_text(encoding="utf-8")
        launch = hook.split("public static void coremodHandleLaunch", 1)[1].split(
            "private static void registerFrameSafetyTransformer", 1
        )[0]
        self.assertIn("Lwjgl3ifyGlue.checkJava();", launch)
        self.assertLess(
            launch.index("HaswellCoreConsoleStream.install();"),
            launch.index("Lwjgl3ifyGlue.checkJava();"),
        )
        self.assertLess(
            launch.index("Lwjgl3ifyGlue.checkJava();"),
            launch.index("Class.forName(\"io.github.haswellcore.HaswellCoreConfigs\""),
        )


if __name__ == "__main__":
    unittest.main()
