import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CRAFT_PLAYER = ROOT / "src/main/java/org/bukkit/craftbukkit/v1_7_R4/entity/CraftPlayer.java"
ENTITY_PLAYER_PATCH = ROOT / "patches/net/minecraft/entity/player/EntityPlayerMP.java.patch"
SERVER_MANAGER_PATCH = ROOT / "patches/net/minecraft/server/management/ServerConfigurationManager.java.patch"
CONFIG = ROOT / "src/main/java/io/github/haswellcore/HaswellCoreConfigs.java"
CONFIG_REFERENCE = ROOT / "docs/config-reference.md"


def patched_hunks(path):
    """Return source text from each patch hunk (context plus additions)."""
    hunks = []
    current = None
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("@@"):
            if current is not None:
                hunks.append("\n".join(current))
            current = []
        elif current is not None:
            if line.startswith("+") and not line.startswith("+++"):
                current.append(line[1:])
            elif line.startswith(" "):
                current.append(line[1:])
    if current is not None:
        hunks.append("\n".join(current))
    return hunks


def source_hunk(path, marker):
    matches = [hunk for hunk in patched_hunks(path) if marker in hunk]
    if not matches:
        raise AssertionError("No patched source hunk contains: " + marker)
    return matches[0]


def base36(value):
    digits = "0123456789abcdefghijklmnopqrstuvwxyz"
    if value == 0:
        return "0"
    result = ""
    while value:
        value, remainder = divmod(value, 36)
        result = digits[remainder] + result
    return result


def model_tab_list_entry_name(list_name, ping, used_names):
    """Small ASCII model of the Java 16-character name and collision rules."""
    suffix = " " + str(ping) + "ms"
    if len(suffix) > 13:
        suffix = " " + str(ping)

    def fit(marker, suffix_text):
        budget = 16 - len(marker) - len(suffix_text)
        base = list_name[:max(0, budget)]
        if base.endswith("\u00a7"):
            base = base[:-1]
        return base + marker + suffix_text

    candidate = fit("", suffix)
    if candidate not in used_names:
        return candidate

    width = len(base36(len(used_names)))
    for index in range(len(used_names) + 1):
        marker = "~" + base36(index).rjust(width, "0")
        if len(marker) + len(suffix) <= 16:
            candidate = fit(marker, suffix)
            if candidate not in used_names:
                return candidate

    raise AssertionError("The model could not find a unique name within 16 characters")


class TabListPingDisplayTests(unittest.TestCase):
    def test_name_suffix_is_disabled_by_default_but_documented(self):
        config = CONFIG.read_text(encoding="utf-8")
        reference = CONFIG_REFERENCE.read_text(encoding="utf-8")
        display_line = next(line for line in reference.splitlines() if "`haswell.tabListPingDisplay`" in line)

        self.assertIn("public boolean haswell_tabListPingDisplay = false;", config)
        self.assertIn("disabled by default", display_line.lower())
        self.assertIn("`false`", display_line)
        self.assertIn("16-character limit", config)

    def test_wire_name_is_separate_from_bukkit_player_list_name(self):
        source = CRAFT_PLAYER.read_text(encoding="utf-8")

        self.assertIn("public String getPlayerListName() {\n        return getHandle().listName;", source)
        self.assertIn("handle.listName = name;", source)
        self.assertIn("handle.tabListDisplayName = newEntryName;", source)
        self.assertIn("name.length() > MAX_TAB_LIST_ENTRY_NAME_LENGTH", source)
        self.assertIn("public static String createTabListEntryName(EntityPlayerMP player, String listName, int ping)", source)
        self.assertIn("if (!HaswellCoreConfigs.configs.haswell_tabListPingDisplay)", source)
        self.assertIn("MAX_TAB_LIST_ENTRY_NAME_LENGTH = 16", source)
        self.assertIn("Character.isHighSurrogate", source)
        self.assertIn(r"name.charAt(end - 1) == '\u00A7'", source)

    def test_name_length_truncation_handles_ping_units_and_format_codes(self):
        self.assertEqual("ABCDEFGHIJK 42ms", model_tab_list_entry_name("ABCDEFGHIJKLMNOP", 42, set()))

        full_width_ping = model_tab_list_entry_name("abcdefghijklmnop", 2147483647, set())
        self.assertLessEqual(len(full_width_ping), 16)
        self.assertTrue(full_width_ping.endswith("2147483647ms"))

        minimum_ping = model_tab_list_entry_name("abcdefghijklmnop", -2147483648, set())
        self.assertLessEqual(len(minimum_ping), 16)
        self.assertTrue(minimum_ping.endswith("-2147483648"))
        self.assertNotIn("ms", minimum_ping)

        # If truncation would leave the section-sign introducer alone, omit it rather than corrupt the suffix.
        formatted = model_tab_list_entry_name("12345678\u00a7aTail", 1000, set())
        self.assertLessEqual(len(formatted), 16)
        self.assertTrue(formatted.startswith("12345678 1000ms"))

    def test_login_event_name_changes_wait_for_the_join_broadcast(self):
        source = CRAFT_PLAYER.read_text(encoding="utf-8")
        start = source.index("boolean online = server.getHandle().playerEntityList.contains(handle);")
        end = source.index("private static final int MAX_TAB_LIST_ENTRY_NAME_LENGTH", start)
        setter = source[start:end]

        self.assertIn("if (!online)", setter)
        self.assertIn("handle.listName = name;", setter)
        self.assertIn("handle.tabListDisplayName = null;", setter)
        self.assertLess(setter.index("if (!online)"), setter.index("String oldEntryName = getTabListEntryName(handle);"))
        self.assertLess(setter.index("String oldEntryName = getTabListEntryName(handle);"), setter.index("new S38PacketPlayerListItem"))

    def test_truncated_plugin_names_get_distinct_wire_keys(self):
        first = model_tab_list_entry_name("abcdefghijk11111", 42, set())
        second = model_tab_list_entry_name("abcdefghijk22222", 42, {first})

        self.assertEqual("abcdefghijk 42ms", first)
        self.assertNotEqual(first, second)
        self.assertTrue(second.endswith(" 42ms"))
        self.assertIn("~", second)
        self.assertLessEqual(len(first), 16)
        self.assertLessEqual(len(second), 16)

    def test_ping_updates_remove_old_s38_key_before_adding_the_new_one(self):
        update = source_hunk(SERVER_MANAGER_PATCH, "String oldEntryName = CraftPlayer.getTabListEntryName(entityplayermp);")

        self.assertIn("String newEntryName = CraftPlayer.createTabListEntryName", update)
        self.assertIn("boolean entryNameChanged = !newEntryName.equals(oldEntryName);", update)
        self.assertIn("new S38PacketPlayerListItem(oldEntryName, false, 9999)", update)
        self.assertIn("entityplayermp.tabListDisplayPing = currentPing;", update)
        self.assertIn("entityplayermp.tabListDisplayName = newEntryName;", update)
        self.assertLess(update.index("sendPacket(removePacket)"), update.index("sendPacket(packet)"))
        self.assertIn("receiver.getBukkitEntity().canSee(entityplayermp.getBukkitEntity())", update)

    def test_join_leave_hide_show_and_rename_use_the_same_stored_entry_key(self):
        join = source_hunk(SERVER_MANAGER_PATCH, "p_72377_1_.tabListDisplayName = CraftPlayer.getTabListEntryName")
        leave = source_hunk(SERVER_MANAGER_PATCH, "getTabListEntryName(p_72367_1_), false, 9999")
        craft_player = CRAFT_PLAYER.read_text(encoding="utf-8")
        rename_start = craft_player.index("String oldEntryName = getTabListEntryName(handle);")
        rename_end = craft_player.index("private static final int MAX_TAB_LIST_ENTRY_NAME_LENGTH", rename_start)
        rename = craft_player[rename_start:rename_end]

        self.assertIn("p_72377_1_.tabListDisplayPing", join)
        self.assertIn("getTabListEntryName(entityplayermp1)", join)
        self.assertIn("tabListDisplayPing", join)
        self.assertIn("oldEntryName, false, 9999", rename)
        self.assertIn("newEntryName, true, packetPing", rename)
        self.assertIn("getTabListPingForPacket(entityplayermp1)", join)
        self.assertIn("getTabListEntryName(p_72367_1_), false, 9999", leave)
        self.assertIn("getTabListEntryName(other), false, 9999", craft_player)
        self.assertIn("int responseTime = getTabListPingForPacket(other);", craft_player)
        self.assertIn("return HaswellCoreConfigs.configs.haswell_tabListPingDisplay ? player.tabListDisplayPing : player.ping;", craft_player)
        self.assertNotIn("haswell_tabListPingDisplay ? other.tabListDisplayPing : 9999", craft_player)

    def test_display_ping_and_entry_name_survive_player_clone_or_respawn(self):
        source = "\n".join(patched_hunks(ENTITY_PLAYER_PATCH))

        self.assertIn("public int tabListDisplayPing = 1000;", source)
        self.assertIn("public String tabListDisplayName;", source)
        self.assertIn("this.tabListDisplayPing = m.tabListDisplayPing;", source)
        self.assertIn("this.tabListDisplayName = m.tabListDisplayName;", source)


if __name__ == "__main__":
    unittest.main()
