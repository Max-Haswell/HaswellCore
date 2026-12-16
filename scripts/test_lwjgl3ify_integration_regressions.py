import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/Lwjgl3ifyIntegration.java"
GLUE_SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/Lwjgl3ifyGlue.java"
HOOK_SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/HaswellCoremodHook.java"
RFB_PLUGIN_SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/rfb/HaswellCoreRfbPlugin.java"
SERVER_MAIN_HOOK_SOURCE = ROOT / "src/main/java/io/github/haswellcore/bootstrap/HaswellCoreServerMainHook.java"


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

    def test_rfb_loads_bootstrap_properties_before_installing_console_translation(self):
        plugin = RFB_PLUGIN_SOURCE.read_text(encoding="utf-8")
        construction = plugin.split("public void onConstruction(", 1)[1].split("@Override", 1)[0]
        self.assertLess(
            construction.index("HaswellCoreServerMainHook.loadInjectProperties();"),
            construction.index("HaswellCoreConsoleStream.install();"),
        )
        self.assertLess(
            construction.index("HaswellCoreConsoleStream.install();"),
            construction.index("Lwjgl3ifyIntegration.registerExtensibleEnums();"),
        )

        hook = SERVER_MAIN_HOOK_SOURCE.read_text(encoding="utf-8")
        loader = hook.split("public static synchronized void loadInjectProperties()", 1)[1].split(
            "public static void relaunchMain(", 1
        )[0]
        self.assertIn("if (injectPropertiesLoaded)", loader)
        self.assertIn("injectPropertiesLoaded = true;", loader)
        relaunch = hook.split("public static void relaunchMain(", 1)[1].split(
            "if(System.getProperty(\"java.class.loader\") == null)", 1
        )[0]
        self.assertIn("loadInjectProperties();", relaunch)

    def test_bootstrap_fallback_properties_are_staged_and_keep_symlink_targets(self):
        hook = SERVER_MAIN_HOOK_SOURCE.read_text(encoding="utf-8")
        loader = hook.split("public static synchronized void loadInjectProperties()", 1)[1].split(
            "static void writeInjectPropertiesAtomically", 1
        )[0]
        self.assertIn("writeInjectPropertiesAtomically(injectFile, output.toByteArray())", loader)
        self.assertNotIn("Files.newOutputStream(injectFile.toPath())", loader)
        writer = hook.split("static void writeInjectPropertiesAtomically", 1)[1].split(
            "public static void relaunchMain(", 1
        )[0]
        self.assertIn('Files.createTempFile(parent, "inject-properties-", ".tmp")', writer)
        self.assertIn("Files.move(stagedFile, destination)", writer)
        self.assertIn("resolveInjectPropertiesTarget(file.toPath())", writer)
        self.assertIn("failed bootstrap-properties staging preserves the previous file", (
            ROOT / "scripts/HaswellCoreCodeRegressionSelfTest.java"
        ).read_text(encoding="utf-8"))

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
