import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
LIBRARY_MANAGER = ROOT / "src/main/java/io/github/haswellcore/bootstrap/LibraryManager.java"
BOOTSTRAP = ROOT / "src/main/java/io/github/haswellcore/bootstrap/HaswellCoreServerMainHook.java"
CRAFT_SERVER = ROOT / "src/main/java/org/bukkit/craftbukkit/v1_7_R4/CraftServer.java"
SELF_TEST = ROOT / "scripts/HaswellCoreCodeRegressionSelfTest.java"


class ServerIconLocationTests(unittest.TestCase):
    def test_library_root_resolves_adjacent_server_directory(self):
        source = LIBRARY_MANAGER.read_text(encoding="utf-8")
        self.assertIn("public static Path resolveLibraryRoot(Path codeSourceLocation, Path workingDirectory)", source)
        self.assertIn("Files.isRegularFile(codeSourceLocation)", source)
        self.assertIn("jarDirectory.resolve(\"libraries\")", source)
        self.assertIn("public static Path resolveServerDirectory(Path libraryRoot, Path workingDirectory)", source)
        self.assertIn("libraryRoot.toAbsolutePath().normalize().getParent()", source)
        self.assertIn("workingDirectory.toAbsolutePath().normalize()", source)
        self.assertIn("public static File resolveServerIconFile(Path libraryRoot, Path workingDirectory)", source)
        self.assertIn("!besideJar.exists() && legacyWorkingDirectory.isFile()", source)
        self.assertIn("public static File resolveServerIconFile()", source)

    def test_default_icon_install_and_craftserver_read_use_the_same_jar_adjacent_path(self):
        bootstrap = BOOTSTRAP.read_text(encoding="utf-8")
        craft_server = CRAFT_SERVER.read_text(encoding="utf-8")
        self.assertIn("LibraryManager.resolveServerIconFile()", bootstrap)
        self.assertIn("LibraryManager.resolveServerIconFile()", craft_server)
        self.assertNotIn('new File("server-icon.png")', bootstrap)
        self.assertNotIn('new File(new File("."), "server-icon.png")', craft_server)

    def test_java_regression_covers_jar_directory_precedence_over_wrapper_cwd(self):
        source = SELF_TEST.read_text(encoding="utf-8")
        self.assertIn("testServerIconResolvesBesideServerJar();", source)
        self.assertIn("server files resolve beside the server jar rather than the wrapper CWD", source)
        self.assertIn("LibraryManager.resolveLibraryRoot(serverJar, unrelatedWorkingDirectory)", source)
        self.assertIn("LibraryManager.resolveServerDirectory(libraryRoot, unrelatedWorkingDirectory)", source)
        self.assertIn("existing CWD icon remains a fallback when no jar-adjacent icon exists", source)
        self.assertIn("jar-adjacent icon takes priority when both locations exist", source)


if __name__ == "__main__":
    unittest.main()
