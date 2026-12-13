import json
import re
import sys
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CATALOG = ROOT / "src/main/resources/assets/haswellcore/lang/comments.properties"
FORGE_MOD_CONTAINER = ROOT / "forge/src/main/java/net/minecraftforge/common/ForgeModContainer.java"
FORGE_CHUNK_MANAGER = ROOT / "forge/src/main/java/net/minecraftforge/common/ForgeChunkManager.java"
sys.path.insert(0, str(ROOT / "scripts"))
from generate_config_reference import load_comment_translations


FORGE_COMMENTS = {
    "Controls the number threshold at which Packet51 is preferred over Packet52, default and minimum 64, maximum 1024",
    "Set to true to enable the post initialization sorting of crafting recipes using Forge's sorter. May cause desyncing on conflicting recipies. MUST RESTART MINECRAFT IF CHANGED FROM THE CONFIG GUI.",
    "Set this to true to remove any Entity that throws an error in its update method instead of closing the server and reporting a crash log. BE WARNED THIS COULD SCREW UP EVERYTHING USE SPARINGLY WE ARE NOT RESPONSIBLE FOR DAMAGES.",
    "Set this to true to remove any TileEntity that throws an error in its update method instead of closing the server and reporting a crash log. BE WARNED THIS COULD SCREW UP EVERYTHING USE SPARINGLY WE ARE NOT RESPONSIBLE FOR DAMAGES.",
    "Set this to true to check the entire entity's collision bounding box for ladders instead of just the block they are in. Causes noticable differences in mechanics so default is vanilla behavior. Default: false",
    "Control the range of sky blending for colored skies in biomes.",
    "Base zombie summoning spawn chance. Allows changing the bonus zombie summoning mechanic.",
    "Chance that a zombie (or subclass) is a baby. Allows changing the zombie spawning mechanic.",
    "The spawn fuzz when a player respawns in the world, this is controlable by WorldType, this config option is for the default overworld.",
    "If the overworld has ANY spawn fuzz at all. If not, the spawn will always be the exact same location.",
    "Default configuration for forge chunk loading control",
    "Are mod overrides enabled?",
    "The default maximum number of chunks a mod can force, per ticket, \nfor a mod without an override. This is the maximum number of chunks a single ticket can force.",
    "The default maximum ticket count for a mod which does not have an override\nin this file. This is the number of chunk loading requests a mod is allowed to make.",
    "The number of tickets a player can be assigned instead of a mod. This is shared across all mods and it is up to the mods to use it.",
    "Unloaded chunks can first be kept in a dormant cache for quicker\nloading times. Specify the size (in chunks) of that cache here",
    "Sample mod specific control section.\nCopy this section and rename the with the modid for the mod you wish to override.\nA value of zero in either entry effectively disables any chunkloading capabilities\nfor that mod",
    "Maximum ticket count for the mod. Zero disables chunkloading capabilities.",
    "Maximum chunks per ticket for the mod.",
}


def translated_comment_arguments(java_source):
    """Read each HaswellCoreLang.translateComment Java string/concatenation argument."""
    marker = "HaswellCoreLang.translateComment("
    comments = []
    cursor = 0
    while True:
        start = java_source.find(marker, cursor)
        if start < 0:
            return comments
        i = start + len(marker)
        expression_start = i
        depth = 1
        quoted = False
        escaped = False
        while i < len(java_source) and depth:
            char = java_source[i]
            if quoted:
                if escaped:
                    escaped = False
                elif char == "\\":
                    escaped = True
                elif char == '"':
                    quoted = False
            elif char == '"':
                quoted = True
            elif char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
            i += 1
        if depth:
            raise AssertionError("Unclosed HaswellCoreLang.translateComment call")
        expression = java_source[expression_start:i - 1]
        literals = re.findall(r'"(?:\\.|[^"\\])*"', expression, re.DOTALL)
        if not literals:
            raise AssertionError("translateComment argument has no Java string literal: " + expression)
        comments.append("".join(json.loads(literal) for literal in literals))
        cursor = i


def method_body(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    quoted = False
    escaped = False
    for i in range(opening, len(source)):
        char = source[i]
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
                return source[opening + 1:i]
    raise AssertionError("Unclosed Java method body: " + signature)


class ForgeConfigLocalizationTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog_text = CATALOG.read_text(encoding="utf-8")
        cls.translations = load_comment_translations(cls.catalog_text)
        cls.mod_container = FORGE_MOD_CONTAINER.read_text(encoding="utf-8")
        cls.chunk_manager = FORGE_CHUNK_MANAGER.read_text(encoding="utf-8")

    def test_every_active_forge_comment_has_a_russian_catalog_entry(self):
        missing = sorted(FORGE_COMMENTS - self.translations.keys())
        self.assertEqual([], missing, "missing Russian catalog entries")
        for english in FORGE_COMMENTS:
            russian = self.translations[english]
            self.assertTrue(russian.strip(), "empty Russian translation for %r" % english)
            self.assertNotEqual(english, russian, "translation is still English for %r" % english)
            self.assertTrue(any("\u0400" <= char <= "\u04ff" for char in russian),
                            "translation has no Cyrillic text for %r" % english)

    def test_every_active_forge_comment_is_passed_through_the_localizer(self):
        actual = set(translated_comment_arguments(self.mod_container + "\n" + self.chunk_manager))
        self.assertEqual(FORGE_COMMENTS, actual)

    def test_forge_config_comments_are_saved_even_when_values_are_unchanged(self):
        for source, signature in (
            (self.mod_container, "private static void syncConfig(boolean load)"),
            (self.chunk_manager, "public static void syncConfigDefaults()"),
        ):
            body = method_body(source, signature)
            self.assertIn("config.save();", body)
            self.assertNotIn("if (config.hasChanged())", body)


if __name__ == "__main__":
    unittest.main()
