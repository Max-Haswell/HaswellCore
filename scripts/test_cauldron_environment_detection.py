import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CAULDRON_UTILS = ROOT / "src/main/java/net/minecraftforge/cauldron/CauldronUtils.java"
RUNTIME_COMPAT = ROOT / "src/main/java/io/github/haswellcore/bootstrap/HaswellCoreRuntimeCompat.java"
NETWORK_HANDLER_PATCH = ROOT / "patches/net/minecraft/network/NetHandlerPlayServer.java.patch"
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


class CauldronEnvironmentDetectionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.cauldron_utils = CAULDRON_UTILS.read_text(encoding="utf-8")
        cls.runtime_compat = RUNTIME_COMPAT.read_text(encoding="utf-8")
        cls.network_handler_patch = NETWORK_HANDLER_PATCH.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_field_name_selection_prefers_forges_published_environment_mode(self):
        detection = method_body(self.cauldron_utils, "public static boolean deobfuscatedEnvironment()")
        forge_decision = detection.index("HaswellCoreRuntimeCompat.getForgeDeobfuscatedEnvironment()")
        fallback_probe = detection.index('getClassBytes("net.minecraft.world.World")')

        self.assertLess(forge_decision, fallback_probe)
        self.assertIn("if (forgeDecision != null)", detection)
        self.assertIn("deobfuscated = forgeDecision.booleanValue();", detection)
        self.assertIn('DEOBFUSCATED_ENVIRONMENT = "fml.deobfuscatedEnvironment"', self.runtime_compat)

    def test_network_handler_updater_keeps_the_srg_runtime_field_name(self):
        updater = (
            'AtomicIntegerFieldUpdater.newUpdater(NetHandlerPlayServer.class, '
            'CauldronUtils.deobfuscatedEnvironment() ? "chatSpamThresholdCount" '
            ': "fiel" + "d_147374_l")'
        )
        self.assertIn(updater, self.network_handler_patch)

    def test_regression_self_test_covers_stale_probe_and_fallback(self):
        self.assertIn("testCauldronEnvironmentModeUsesForgeDecision();", self.self_test)
        self.assertIn(
            "Cauldron field-name probe follows Forge's obfuscated decision despite a stale MCP-resource result",
            self.self_test,
        )
        self.assertIn(
            "Cauldron retains the legacy class-byte fallback when Forge has not published a mode",
            self.self_test,
        )


if __name__ == "__main__":
    unittest.main()
