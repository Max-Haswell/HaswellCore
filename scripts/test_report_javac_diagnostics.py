import unittest

from report_javac_diagnostics import annotations_from_log


class JavacDiagnosticReportingTests(unittest.TestCase):
    def test_includes_symbol_and_location_context(self):
        log = (
            "/tmp/build/src/Example.java:42: error: cannot find symbol\n"
            "        missingCall();\n"
            "        ^\n"
            "  symbol:   method missingCall()\n"
            "  location: class Example\n"
            "1 error\n"
        )

        annotations = annotations_from_log(log)

        self.assertEqual(len(annotations), 1)
        self.assertIn("cannot find symbol", annotations[0])
        self.assertIn("symbol:   method missingCall()", annotations[0])
        self.assertIn("location: class Example", annotations[0])

    def test_escapes_workflow_command_control_characters(self):
        log = "Example.java:7: error: bad % value :: marker\n"

        annotations = annotations_from_log(log)

        self.assertEqual(len(annotations), 1)
        self.assertIn("%25", annotations[0])
        self.assertIn("%3A%3A", annotations[0])

    def test_groups_all_diagnostics_into_small_batches(self):
        blocks = []
        for number in range(9):
            blocks.append(
                f"/tmp/Example{number}.java:{number + 1}: error: cannot find symbol\n"
                f"  symbol: variable missing{number}\n"
                "  location: class Example"
            )

        annotations = annotations_from_log("\n".join(blocks))

        self.assertEqual(len(annotations), 3)
        for number in range(9):
            self.assertTrue(
                any(f"Example{number}.java" in annotation for annotation in annotations)
            )

    def test_ignores_non_compiler_errors(self):
        self.assertEqual(annotations_from_log("Gradle task failed\n"), [])


if __name__ == "__main__":
    unittest.main()
