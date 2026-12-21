import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CORE_MOD_MANAGER = ROOT / "forge/fml/src/main/java/cpw/mods/fml/relauncher/CoreModManager.java"
RFB_PLUGIN = ROOT / "src/main/java/io/github/haswellcore/bootstrap/rfb/HaswellCoreRfbPlugin.java"
TRANSFORMER = ROOT / "src/main/java/io/github/haswellcore/bootstrap/rfb/CoFHDeobfuscationProbeTransformer.java"
RUNTIME_COMPAT = ROOT / "src/main/java/io/github/haswellcore/bootstrap/HaswellCoreRuntimeCompat.java"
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


class CoFHDeobfuscationProbeTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.core_mod_manager = CORE_MOD_MANAGER.read_text(encoding="utf-8")
        cls.rfb_plugin = RFB_PLUGIN.read_text(encoding="utf-8")
        cls.transformer = TRANSFORMER.read_text(encoding="utf-8")
        cls.runtime_compat = RUNTIME_COMPAT.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_forge_environment_mode_is_published_before_discovering_coremods(self):
        launch = method_body(
            self.core_mod_manager,
            "public static void handleLaunch(File mcDir, LaunchClassLoader classLoader, FMLTweaker tweaker)",
        )
        publish = launch.index('Launch.blackboard.put("fml.deobfuscatedEnvironment", deobfuscatedEnvironment)')
        discovery = launch.index("discoverCoreMods(mcDir, classLoader)")
        self.assertLess(publish, discovery)
        self.assertIn("before coremod discovery", launch)

    def test_only_cofh_world_probe_is_redirected_to_forges_mode(self):
        self.assertIn('TARGET_CLASS = "cofh.asm.LoadingPlugin"', self.transformer)
        self.assertIn('PROBE_CLASS_NAME = "net.minecraft.world.World"', self.transformer)
        self.assertIn("new CoFHDeobfuscationProbeTransformer()", self.rfb_plugin)
        rewrite = method_body(self.transformer, "static boolean rewriteProbe(MethodNode method)")
        self.assertIn("PROBE_CLASS_NAME.equals(((LdcInsnNode) classNameNode).cst)", rewrite)
        self.assertIn("LAUNCH_CLASS_LOADER_FIELD.equals(receiver.name)", rewrite)
        self.assertIn("COMPAT_METHOD", rewrite)
        self.assertIn('"org.bukkit.World"', self.self_test)

    def test_runtime_probe_skips_dev_mapping_search_only_when_forge_says_obfuscated(self):
        probe = method_body(
            self.runtime_compat,
            "public static byte[] getClassBytesForCoFHProbe(LaunchClassLoader classLoader, String className)",
        )
        self.assertIn('DEOBFUSCATED_ENVIRONMENT = "fml.deobfuscatedEnvironment"', self.runtime_compat)
        self.assertIn("if (Boolean.FALSE.equals(getForgeDeobfuscatedEnvironment()))", probe)
        published_mode = method_body(
            self.runtime_compat,
            "public static Boolean getForgeDeobfuscatedEnvironment()",
        )
        self.assertIn("environment instanceof Boolean", published_mode)
        self.assertIn("return null;", probe)
        self.assertIn("return classLoader.getClassBytes(className);", probe)
        self.assertIn("testCoFHProbeUsesForgeRuntimeMode();", self.self_test)
        self.assertIn("CoFH probe follows Forge's runtime-deobfuscation decision", self.self_test)
        self.assertIn("CoFH probe bytecode is redirected", self.self_test)


if __name__ == "__main__":
    unittest.main()
