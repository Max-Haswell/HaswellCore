import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "src/main/java/io/github/haswellcore/api/HaswellCoreProtection.java"


class ProtectionThreadGateTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")

    def method_source(self, name):
        start = self.source.index("public static boolean " + name + "(")
        body_start = self.source.index("{", start)
        # Method-level closing braces use four spaces; nested anonymous listeners are deeper.
        body_end = self.source.index("\n    }", body_start) + len("\n    }")
        return self.source[body_start:body_end]

    def test_primary_thread_gate_precedes_all_bukkit_conversions(self):
        conversions = {
            "canBreak": ("bukkitPlayer(player)", "block(world"),
            "canPlace": ("bukkitPlayer(player)", "location(world", "heldMaterial(player)"),
            "canInteract": ("bukkitPlayer(player)", "block(world"),
            "canDamage": ("HaswellCoreAPI.toBukkitPlayer(", "HaswellCoreAPI.toBukkitEntity("),
        }

        for method_name, calls in conversions.items():
            with self.subTest(method=method_name):
                body = self.method_source(method_name)
                gate = body.index("onPrimaryThread()")
                for call in calls:
                    self.assertGreater(body.index(call), gate, f"{method_name} converts before its thread gate")

    def test_public_queries_fail_open_when_conversion_or_setup_throws(self):
        for method_name in ("canBreak", "canPlace", "canInteract", "canDamage"):
            with self.subTest(method=method_name):
                body = self.method_source(method_name)
                self.assertIn("catch (Throwable failure)", body)
                self.assertIn('failOpen("' + method_name + " query setup\"", body)

    def test_failure_logging_does_not_break_the_fail_open_contract(self):
        start = self.source.index("private static boolean failOpen(")
        body_start = self.source.index("{", start)
        body_end = self.source.index("\n    }", body_start) + len("\n    }")
        body = self.source[body_start:body_end]
        self.assertIn("catch (Throwable ignored)", body)
        self.assertIn("return true;", body)


if __name__ == "__main__":
    unittest.main()
