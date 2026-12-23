import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RFB_PLUGIN = ROOT / "src/main/java/io/github/haswellcore/bootstrap/rfb/HaswellCoreRfbPlugin.java"
TRANSFORMER = ROOT / "src/main/java/io/github/haswellcore/bootstrap/rfb/NeiLoginStateTransformer.java"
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


class NeiLoginStateRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.rfb_plugin = RFB_PLUGIN.read_text(encoding="utf-8")
        cls.transformer = TRANSFORMER.read_text(encoding="utf-8")
        cls.runtime_compat = RUNTIME_COMPAT.read_text(encoding="utf-8")
        cls.self_test = SELF_TEST.read_text(encoding="utf-8")

    def test_rfb_registers_the_narrow_nei_compatibility_transformer(self):
        self.assertIn("new NeiLoginStateTransformer()", self.rfb_plugin)
        self.assertIn('TARGET_CLASS = "codechicken.nei.NEISPH"', self.transformer)
        self.assertIn('SEND_LOGIN_STATE_NAME = "sendLoginState"', self.transformer)
        self.assertIn('IS_ACTION_ENABLED_NAME = "isActionEnabled"', self.transformer)

    def test_null_cache_entry_is_loaded_before_neis_original_lookup(self):
        recovery = method_body(self.transformer, "static boolean addMissingPlayerSaveRecovery(MethodNode method)")
        self.assertIn('FOR_PLAYER_DESC = "(Ljava/lang/String;)Lcodechicken/nei/PlayerSave;"', self.transformer)
        self.assertIn('LOAD_PLAYER_DESC = "(Lnet/minecraft/entity/player/EntityPlayer;)V"', self.transformer)
        self.assertIn("guard.add(new InsnNode(Opcodes.DUP));", recovery)
        self.assertIn("guard.add(new JumpInsnNode(Opcodes.IFNONNULL, saveAlreadyLoaded));", recovery)
        self.assertIn("LOG_MISSING_SAVE_NAME", recovery)
        self.assertIn("LOAD_PLAYER_NAME", recovery)
        self.assertIn("method.instructions.insertBefore(playerLookup, guard);", recovery)
        self.assertIn("classNode.computeFrames();", self.transformer)
        self.assertIn("NEI had no PlayerSave", self.runtime_compat)

    def test_executable_java_regression_reproduces_and_recovers_the_npe_path(self):
        self.assertIn("testNeiLoginStateRecoversMissingPlayerSave();", self.self_test)
        self.assertIn("NEI REQUEST_LOGIN_INFO recreates a missing PlayerSave", self.self_test)
        self.assertIn("NEI login-state fallback leaves an existing PlayerSave intact", self.self_test)
        self.assertIn("ChildFirstNeiFixtureClassLoader", self.self_test)


if __name__ == "__main__":
    unittest.main()
