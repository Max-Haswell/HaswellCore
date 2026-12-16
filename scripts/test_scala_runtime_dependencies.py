import json
import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class ScalaRuntimeDependencyTests(unittest.TestCase):
    def test_gradle_runtime_libraries_cover_forge_server_scala_libraries(self):
        forge_metadata = json.loads((ROOT / "jsons/1.7.10-rel.json").read_text(encoding="utf-8"))
        gradle_build = (ROOT / "build.gradle.kts").read_text(encoding="utf-8")
        declared = set(re.findall(r'"libraries"\("([^"]+)"\)', gradle_build))
        forge_scala_libraries = {
            library["name"]
            for library in forge_metadata["versionInfo"]["libraries"]
            if library.get("serverreq") and ":scala" in library["name"].lower()
        }

        self.assertTrue(forge_scala_libraries, "Forge metadata should declare server-side Scala runtime libraries")
        self.assertIn("org.scala-lang:scala-library:2.11.1", forge_scala_libraries)
        self.assertEqual(
            set(),
            forge_scala_libraries - declared,
            "Every Forge server-required Scala artifact must be shipped on HaswellCore's runtime classpath",
        )

    def test_gradle_runtime_includes_typesafe_config_for_opencomputers(self):
        forge_metadata = json.loads((ROOT / "jsons/1.7.10-rel.json").read_text(encoding="utf-8"))
        gradle_build = (ROOT / "build.gradle.kts").read_text(encoding="utf-8")
        declared = set(re.findall(r'"libraries"\("([^"]+)"\)', gradle_build))
        server_libraries = {
            library["name"]
            for library in forge_metadata["versionInfo"]["libraries"]
            if library.get("serverreq")
        }
        required = {
            "com.typesafe.akka:akka-actor_2.11:2.3.3",
            "com.typesafe:config:1.2.1",
        }

        self.assertTrue(required <= server_libraries, "Forge metadata should mark Typesafe libraries server-required")
        self.assertEqual(
            set(),
            required - declared,
            "Typesafe Config must ship in the offline runtime classpath for OpenComputers preInit",
        )


if __name__ == "__main__":
    unittest.main()
