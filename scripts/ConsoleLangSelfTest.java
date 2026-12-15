import cpw.mods.fml.common.registry.LanguageRegistry;
import io.github.haswellcore.bootstrap.HaswellCoreConsoleStream;
import io.github.haswellcore.util.HaswellCoreLang;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.regex.Pattern;

/**
 * Console-localization contract test, run by CI against the built server jar
 * (see the "Console localization self-test" step in .github/workflows/branch-build.yml):
 * synthetic console lines go through {@link HaswellCoreLang#translateConsoleLine} and the
 * output must match exactly. Covers the head-split path (log4j2's short
 * "[HH:mm:ss] [LEVEL] " format with and without ANSI colour escapes around the level),
 * the bootstrap single-bracket path, FML source-decoration stripping, unknown-line
 * pass-through, achievement/quit/give localization, FML mod-rejection diagnostics, mod
 * item-name lookup, legacy color-code rendering, and safe stream reinstallation after a
 * launcher replaces stdout/stderr. Exits non-zero on any mismatch, so a localization regression
 * can never ship silently again (v19 shipped with every coloured log4j2 line untranslated).
 *
 * Compile and run:
 *   javac -encoding UTF-8 -cp HaswellCore-1.7.10-vN.jar -d /tmp/selftest scripts/ConsoleLangSelfTest.java
 *   java -cp HaswellCore-1.7.10-vN.jar:/tmp/selftest ConsoleLangSelfTest
 */
public class ConsoleLangSelfTest {

    private static int failures = 0;
    private static int cases = 0;
    private static Path localizationFixture;

    public static void main(String[] args) {
        System.setProperty("haswellcore.language", "ru");
        prepareLocalizationFixtures();
        checkRuleTemplateDoesNotReprocessInsertedText();

        final String esc = "\u001B";
        final String blueHaswellCore = "[" + esc + "[0;94mHaswellCore" + esc + "[0;97m]";

        // 1. Clean short head: the level token plain.
        check("clean head",
            "[11:23:31] [INFO] Preparing level \"world\"",
            "[11:23:31] [INFO] Подготовка уровня \"world\"");

        // 2. Single ANSI escape around the level (plain colour, no reset pair).
        check("single ANSI around level",
            "[11:23:31] [" + esc + "[32mINFO" + esc + "[39m] Preparing level \"world\"",
            "[11:23:31] [" + esc + "[32mINFO" + esc + "[39m] Подготовка уровня \"world\"");

        // 3. log4j2 %highlight shape: reset + bold-colour before the level, reset after.
        //    This exact shape defeated the v19 head regex (it allowed only one escape
        //    per side) and shipped every coloured console line untranslated.
        check("multi ANSI around level",
            "[11:23:31] [" + esc + "[39m" + esc + "[1;32mINFO" + esc + "[39m] Done (12.345s)! For help, type \"help\" or \"?\"",
            "[11:23:31] [" + esc + "[39m" + esc + "[1;32mINFO" + esc + "[39m] Готово (12.345с)! Для помощи введите \"help\" или \"?\"");

        // 4. Bootstrap line: single bracket group, no head split, whole-line rule.
        check("bootstrap line",
            "[HaswellCore] Running pre-launch tweaks",
            "[§9HaswellCore§r] Выполняю твики перед запуском");
        check("HaswellCore update notice keeps release labels and omits INFO",
            "[08:41:04] [INFO] [HaswellCore] Update available: HaswellCore-v131 (current: HaswellCore-v130). Visit https://github.com/Max-Haswell/HaswellCore/releases",
            "[08:41:04] [§9HaswellCore§r] Доступна новая версия: HaswellCore-v131 (у вас: HaswellCore-v130). Скачать: https://github.com/Max-Haswell/HaswellCore/releases");

        // 5. FML TracingPrintStream decoration is stripped before matching.
        check("source decoration stripped",
            "[11:23:31] [INFO] [net.minecraft.server.MinecraftServer:func_71218_q:123]: Preparing level \"world\"",
            "[11:23:31] [INFO] Подготовка уровня \"world\"");

        // 6. Unknown message passes through untouched, while the Russian warning level is localized.
        check("unknown line keeps its message and localizes warning level",
            "[11:23:31] [" + esc + "[33mWARN" + esc + "[39m] Some line from a mod nobody translated",
            "[11:23:31] [" + esc + "[33mПРЕДУПРЕЖДЕНИЕ" + esc + "[39m] Some line from a mod nobody translated");

        // 7. Missing/corrupt runtime libraries must point at the archive, not a network fallback.
        check("offline library validation message",
            "[HaswellCore] Server libraries are missing or failed checksum verification. Automatic downloads are disabled.",
            "[§9HaswellCore§r] Библиотеки сервера отсутствуют или не прошли проверку контрольных сумм. Автоматическое скачивание отключено.");
        check("offline library problem detail",
            "[HaswellCore] Library issue: missing JAR: example:library:1.0",
            "[§9HaswellCore§r] Проблема с библиотекой: missing JAR: example:library:1.0");
        check("offline archive instruction",
            "[HaswellCore] Download the matching HaswellCore-libraries.zip and extract it beside the server jar; it must create a libraries folder there.",
            "[§9HaswellCore§r] Скачайте архив HaswellCore-libraries.zip той же версии и распакуйте рядом с jar сервера; внутри должна появиться папка libraries.");
        check("deferred library archive instruction",
            "[HaswellCore] example:library:1.0 is missing from /server/libraries/example/library/1.0/example-library-1.0.jar and will not be available. Extract HaswellCore-libraries.zip for this release next to the server jar.",
            "[§9HaswellCore§r] example:library:1.0 отсутствует в /server/libraries/example/library/1.0/example-library-1.0.jar и будет недоступна. Распакуйте HaswellCore-libraries.zip этой версии рядом с jar сервера.");

        // 11-14. Minecraft achievement notices ignore formatting codes for matching,
        // translate the announcement and use the local title table when available.
        check("colored vanilla achievement translated",
            "[23:48:06 INFO]: §4[§6Игрок§4]§7KARTOXA_LAND has just earned the achievement [Getting Wood]",
            "[23:48:06 INFO]: §4[§6Игрок§4]§7KARTOXA_LAND получил достижение [Дерево!]");
        check("custom achievement title translated",
            "[23:47:49 INFO]: §4[§6Игрок§4]§7KARTOXA_LAND has just earned the achievement [Heavy Stone?]",
            "[23:47:49 INFO]: §4[§6Игрок§4]§7KARTOXA_LAND получил достижение [Тяжёлый камень?]");
        check("second custom achievement title translated",
            "[23:48:31 INFO]: §4[§6Игрок§4]§7KARTOXA_LAND has just earned the achievement [Different Black Magnesia]",
            "[23:48:31 INFO]: §4[§6Игрок§4]§7KARTOXA_LAND получил достижение [Другая чёрная магнезия]");
        check("unlisted achievement title falls back safely",
            "[23:49:00 INFO]: KARTOXA_LAND has just earned the achievement [Unknown Mod Achievement]",
            "[23:49:00 INFO]: KARTOXA_LAND получил достижение [Unknown Mod Achievement]");
        check("vanilla Taking Inventory achievement title translated",
            "[13:13:10] [INFO] Max_Haswell has just earned the achievement [Taking Inventory]",
            "[13:13:10] [INFO] Max_Haswell получил достижение [Открыть инвентарь]");

        // Standard quit notices are translated only in the console. Formatting on the
        // Bukkit quit message is preserved, and no PlayerQuitEvent value is modified.
        check("disconnect reason translated",
            "[13:38:40] [INFO] Max_Haswell lost connection: Disconnected",
            "[13:38:40] [INFO] Max_Haswell отключился от сервера");
        check("colored player-left notice translated",
            "[13:38:40] [INFO] §eMax_Haswell left the game.",
            "[13:38:40] [INFO] §eMax_Haswell покинул игру.");
        check("warning severity localized",
            "[13:39:01] [WARN] Server is overloaded",
            "[13:39:01] [ПРЕДУПРЕЖДЕНИЕ] Server is overloaded");
        check("error severity localized",
            "[13:39:02] [ERROR] Could not save world",
            "[13:39:02] [ОШИБКА] Could not save world");
        check("ANSI warning severity localized without bright-yellow styling",
            "[13:39:03] [" + esc + "[33mWARN" + esc + "[39m] Slow tick detected",
            "[13:39:03] [" + esc + "[33mПРЕДУПРЕЖДЕНИЕ" + esc + "[39m] Slow tick detected");
        check("legacy warning severity localized",
            "[13:39:04] [Server thread/WARN] [MinecraftServer]: Slow tick detected",
            "[13:39:04] [Server thread/ПРЕДУПРЕЖДЕНИЕ] [MinecraftServer]: Slow tick detected");
        check("missing client mod uses readable FML name",
            "[14:02:32] [INFO] Rejecting connection CLIENT: [FMLMod:wanionlib{1.11.0}]",
            "[14:02:32] [ПРЕДУПРЕЖДЕНИЕ] На клиенте отсутствует мод: Wanionlib-v1.11.0");
        check("FML rejection disconnect names missing mod",
            "[14:02:32] [INFO] Max_Haswell lost connection: Mod rejections [FMLMod:wanionlib{1.11.0}]",
            "[14:02:32] [ПРЕДУПРЕЖДЕНИЕ] Max_Haswell отключён от сервера из-за отсутствия мода: Wanionlib-v1.11.0");
        check("multiple missing client mods use plural wording",
            "[14:02:32] [INFO] Rejecting connection CLIENT: [FMLMod:wanionlib{1.11.0}, FMLMod:gtnhlib{0.7.1}]",
            "[14:02:32] [ПРЕДУПРЕЖДЕНИЕ] На клиенте отсутствуют моды: Wanionlib-v1.11.0, Gtnhlib-v0.7.1");
        check("promoted FML warning is yellow",
            "[14:02:33] [" + esc + "[39m" + esc + "[1;32mINFO" + esc + "[39m] Rejecting connection CLIENT: [FMLMod:wanionlib{1.11.0}]",
            "[14:02:33] [" + esc + "[39m" + esc + "[33mПРЕДУПРЕЖДЕНИЕ" + esc + "[39m] На клиенте отсутствует мод: Wanionlib-v1.11.0");
        check("plugin loading message translated",
            "[14:33:26] [INFO] Loading PermissionsEx v1.23.42",
            "[14:33:26] [INFO] Загрузка PermissionsEx v1.23.42");
        check("plugin enabling message translated",
            "[15:25:34] [INFO] Enabling LWC v4.5.92",
            "[15:25:34] [INFO] Включение LWC v4.5.92");
        check("plugin disabling message translated as a warning",
            "[14:33:27] [INFO] Disabling LWC v4.5.89",
            "[14:33:27] [ПРЕДУПРЕЖДЕНИЕ] Отключение LWC v4.5.89");
        check("PermissionsEx update-check notice omits INFO and colors only the name",
            "[14:33:26] [INFO] [HaswellCore] Disabled the PermissionsEx update check before plugin initialization; set haswell.plugins.disablePermissionsExUpdater=false and updater=true to opt back in.",
            "[14:33:26] [§9HaswellCore§r] Перед инициализацией плагина отключена автопроверка обновлений PermissionsEx; чтобы включить её, установите haswell.plugins.disablePermissionsExUpdater=false и updater=true.");
        check("HaswellCore diagnostic omits INFO and colors only the name",
            "[15:25:11] [INFO] [HaswellCore] LoaderFix: proxy installed",
            "[15:25:11] [§9HaswellCore§r] LoaderFix: proxy installed");
        check("Hodgepodge diagnostic omits INFO and colors only the name",
            "[15:26:48] [INFO] [HaswellCore] Patched HodgepodgeCore's org.bukkit.World probe; its constructor will skip the false-positive Bukkit warning branch.",
            "[15:26:48] [§9HaswellCore§r] Patched HodgepodgeCore's org.bukkit.World probe; its constructor will skip the false-positive Bukkit warning branch.");
        check("timestamped HaswellCore line without INFO colors only the name blue",
            "[21:44:47] [HaswellCore] Patched HodgepodgeCore's org.bukkit.World probe; its constructor will skip the false-positive Bukkit warning branch.",
            "[21:44:47] [§9HaswellCore§r] Patched HodgepodgeCore's org.bukkit.World probe; its constructor will skip the false-positive Bukkit warning branch.");
        check("duplicate affinity timestamps collapse to one timestamp",
            "[09:52:18] [09:52:18] [HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml",
            "[09:52:18] [§9HaswellCore§r] Блокировка по ядрам отклонена - отключено в HaswellCore.yml");
        check("HaswellCore line omits highlighted INFO and colors only the name",
            "[21:44:47] [" + esc + "[39m" + esc + "[1;32mINFO" + esc + "[39m] [HaswellCore] Patched HodgepodgeCore's org.bukkit.World probe; its constructor will skip the false-positive Bukkit warning branch.",
            "[21:44:47] [§9HaswellCore§r] Patched HodgepodgeCore's org.bukkit.World probe; its constructor will skip the false-positive Bukkit warning branch.");
        String loaderFixCandidate = "LoaderFix: candidate pro.gravit.launcher.request.Request: system=pro.gravit.launcher.request.Request @jar:file:/C:/Users/%d0%90%d0%b4%d0%bc%d0%b8%d0%bd%d0%b8%d1%81%d1%82%d1%80%d0%b0%d1%82%d0%be%d1%80/Desktop/TEST/ServerWrapper.jar!/pro/gravit/launcher/request/Request.class, game=pro.gravit.launcher.request.Request @jar:file:/C:/Users/%d0%90%d0%b4%d0%bc%d0%b8%d0%bd%d0%b8%d1%81%d1%82%d1%80%d0%b0%d1%82%d0%be%d1%80/Desktop/TEST/ServerWrapper.jar!/pro/gravit/launcher/request/Request.class, same=false";
        check("long LoaderFix diagnostic omits INFO and colors only the name",
            "[20:52:14] [INFO] [HaswellCore] " + loaderFixCandidate,
            "[20:52:14] [§9HaswellCore§r] " + loaderFixCandidate);
        check("LoaderFix service diagnostic omits INFO and colors only the name",
            "[20:52:14] [INFO] [HaswellCore] LoaderFix: wrapper service impl: pro.gravit.launcher.request.websockets.StdWebSocketService",
            "[20:52:14] [§9HaswellCore§r] LoaderFix: wrapper service impl: pro.gravit.launcher.request.websockets.StdWebSocketService");
        check("config migration diagnostic omits INFO and colors only the name",
            "[20:52:17] [INFO] [HaswellCore] Migrated 33 live cauldron.yml setting(s) to HaswellCore.yml.",
            "[20:52:17] [§9HaswellCore§r] Migrated 33 live cauldron.yml setting(s) to HaswellCore.yml.");
        check("affinity opt-out omits INFO and colors only the name",
            "[20:52:41] [INFO] [HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml",
            "[20:52:41] [§9HaswellCore§r] Блокировка по ядрам отклонена - отключено в HaswellCore.yml");
        check("affinity opt-out omits highlighted INFO and colors only the name",
            "[20:52:41] [" + esc + "[39m" + esc + "[1;32mINFO" + esc + "[39m] [HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml",
            "[20:52:41] [§9HaswellCore§r] Блокировка по ядрам отклонена - отключено в HaswellCore.yml");
        check("registered dimension message translated",
            "[14:33:28] [INFO] Registered Dimension: 22",
            "[14:33:28] [INFO] Зарегистрировано измерение: 22");
        check("two-part dimension loading message translated",
            "[14:33:28] [INFO] Loading dimension 22 (DIM22)",
            "[14:33:28] [INFO] Загрузка измерения 22 (DIM22)");

        // /give feedback translates the verb and uses explicit overrides for arbitrary
        // modded names when the mod does not ship a Russian language entry.
        check("give message and Blaster name translated",
            "[13:14:21] [INFO] [Max_Haswell: Given [Blaster] * 1 to Max_Haswell]",
            "[13:14:21] [INFO] [Max_Haswell: Выдано [Бластер] * 1 игроку Max_Haswell]");
        check("give message and Fusion Reactor Core name translated",
            "[13:14:23] [INFO] [Max_Haswell: Given [Fusion Reactor Core] * 64 to Max_Haswell]",
            "[13:14:23] [INFO] [Max_Haswell: Выдано [Ядро термоядерного реактора] * 64 игроку Max_Haswell]");
        check("give message and Heavy Duty Workspace name translated",
            "[13:14:24] [INFO] [Max_Haswell: Given [Heavy Duty Workspace] * 64 to Max_Haswell]",
            "[13:14:24] [INFO] [Max_Haswell: Выдано [Рабочее место повышенной прочности] * 64 игроку Max_Haswell]");
        check("mod-provided item translation used",
            "[13:14:25] [INFO] [Max_Haswell: Given [Test Reactor] * 1 to Max_Haswell]",
            "[13:14:25] [INFO] [Max_Haswell: Выдано [Тестовый реактор] * 1 игроку Max_Haswell]");
        check("external item translation overrides the mod dictionary",
            "[13:14:25] [INFO] [Max_Haswell: Given [Override Item] * 1 to Max_Haswell]",
            "[13:14:25] [INFO] [Max_Haswell: Выдано [Внешний перевод] * 1 игроку Max_Haswell]");
        check("unknown mod item title safely retained",
            "[13:14:26] [INFO] [Max_Haswell: Given [Untranslated Widget] * 1 to Max_Haswell]",
            "[13:14:26] [INFO] [Max_Haswell: Выдано [Untranslated Widget] * 1 игроку Max_Haswell]");

        // Legacy Minecraft colors become ANSI sequences for the console.
        checkExact("Minecraft color codes render as ANSI",
            HaswellCoreLang.renderMinecraftFormattingCodes("§6gold§r"),
            esc + "[0;33mgold" + esc + "[0;97m");
        checkExact("Minecraft gray codes render as white",
            HaswellCoreLang.renderMinecraftFormattingCodes("§7gray§r"),
            esc + "[0;97mgray" + esc + "[0;97m");
        checkExact("Minecraft dark-gray codes also render as white",
            HaswellCoreLang.renderMinecraftFormattingCodes("§8dark gray§r"),
            esc + "[0;97mdark gray" + esc + "[0;97m");
        checkExact("HaswellCore name stays blue while the reset makes brackets white",
            HaswellCoreLang.renderMinecraftFormattingCodes("[§9HaswellCore§r]"),
            blueHaswellCore);
        String infoLevelToken = esc + "[97m" + esc + "[1;32mINFO" + esc + "[97m";
        String warningLevelToken = esc + "[97m" + esc + "[33mПРЕДУПРЕЖДЕНИЕ" + esc + "[97m";
        String highlightedInfo = "[" + infoLevelToken + "]";
        checkConsoleStreamWithHeader("timestamped INFO is normalized to green",
            "[10:35:07] [INFO] WorldEngine: -Registration started", infoLevelToken,
            "WorldEngine: -Registration started");
        checkConsoleStreamWithHeader("timestamped WARN is yellow and localized",
            "[10:35:07] [WARN] No protection plugins hooked; region checks are unavailable",
            warningLevelToken, "No protection plugins hooked; region checks are unavailable");
        checkConsoleStreamWithHeader("timestamped Russian warning is yellow",
            "[10:35:07] [ПРЕДУПРЕЖДЕНИЕ] Plugin WorldGuard not found!", warningLevelToken,
            "Plugin WorldGuard not found!");
        String grayAnsiMessage = esc + "[90mA gray diagnostic row" + esc + "[0m";
        String whiteAnsiMessage = esc + "[97mA gray diagnostic row" + esc + "[0;97m";
        checkConsoleStreamWithHeader("gray message text is normalized to white",
            "[10:35:07] [INFO] " + grayAnsiMessage, infoLevelToken, whiteAnsiMessage);
        checkConsoleStream("console stream omits INFO, keeps the name blue and body white",
            "[20:52:12] [INFO] [HaswellCore] LoaderFix: proxy installed",
            esc + "[97m[20:52:12] " + blueHaswellCore + " LoaderFix: proxy installed");
        checkConsoleStreamWriteFragments();
        checkConsoleStreamWithHeader("timestamped HaswellCore line keeps no generic INFO level",
            "[20:52:12] [HaswellCore] LoaderFix: proxy installed", "",
            blueHaswellCore + " LoaderFix: proxy installed");
        String hodgepodgeMessage = "[HaswellCore] Patched HodgepodgeCore's org.bukkit.World probe; "
            + "its constructor will skip the false-positive Bukkit warning branch.";
        checkConsoleStream("console stream strips highlighted INFO and leaves the message body white",
            "[21:44:47] " + highlightedInfo + " " + hodgepodgeMessage,
            esc + "[97m[21:44:47] " + blueHaswellCore + " "
                + hodgepodgeMessage.substring("[HaswellCore] ".length()));
        checkConsoleStream("affinity log4j message omits INFO and renders its body white",
            "[20:52:41] [INFO] [HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml",
            esc + "[97m[20:52:41] " + blueHaswellCore + " Блокировка по ядрам отклонена - отключено в HaswellCore.yml");
        String updateNoticeSource = "[HaswellCore] Update available: HaswellCore-v131 "
            + "(current: HaswellCore-v130). Visit https://github.com/Max-Haswell/HaswellCore/releases";
        String updateNoticeRussian = blueHaswellCore + " Доступна новая версия: HaswellCore-v131 "
            + "(у вас: HaswellCore-v130). Скачать: https://github.com/Max-Haswell/HaswellCore/releases";
        checkConsoleStreamWithHeader("raw update notice omits INFO and uses the requested Russian wording",
            updateNoticeSource, "", updateNoticeRussian);
        checkConsoleStreamWithHeader("console stream collapses duplicate affinity timestamps without INFO",
            "[09:52:18] [09:52:18] [HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml",
            "", blueHaswellCore + " Блокировка по ядрам отклонена - отключено в HaswellCore.yml");
        checkConsoleStreamWithHeader("final output collapses duplicate timestamps without adding INFO",
            "[09:52:18] [09:52:18] " + blueHaswellCore
                + " Блокировка по ядрам отклонена - отключено в HaswellCore.yml",
            "", blueHaswellCore + " Блокировка по ядрам отклонена - отключено в HaswellCore.yml");
        String worldEngineVersionBanner = "//#==============================//=* Version: 1.2.28.";
        String worldEngineAuthorBanner = "//#======| WorldEngine |======//=* By Vanig Aliev (vk.com/win_vista).";
        String worldEngineSeparator = "////////////////////////////////////////////////-";
        String worldEngineStartup = "WorldEngine: -Registration completed successfully!";
        checkConsoleStreamHaswellCoreHeader("WorldEngine version banner gets INFO and a timestamp",
            worldEngineVersionBanner, worldEngineVersionBanner);
        checkConsoleStreamHaswellCoreHeader("WorldEngine author banner gets INFO and a timestamp",
            worldEngineAuthorBanner, worldEngineAuthorBanner);
        checkConsoleStreamHaswellCoreHeader("WorldEngine decorative separator gets INFO and a timestamp",
            worldEngineSeparator, worldEngineSeparator);
        checkConsoleStreamHaswellCoreHeader("WorldEngine startup diagnostic gets INFO and a timestamp",
            worldEngineStartup, worldEngineStartup);
        checkConsoleStreamHaswellCoreHeader("unheaded third-party output gets INFO and a timestamp",
            "MineTweaker: Applying additions and removals",
            "MineTweaker: Applying additions and removals");
        checkConsoleStreamWithHeader("direct DEBUG output keeps DEBUG and gets a timestamp",
            "[DEBUG] Parsing hooks container galaxyspace.core.hooklib.minecraft.SecondaryTransformerHook",
            esc + "[97m" + esc + "[1;36mDEBUG" + esc + "[97m",
            "Parsing hooks container galaxyspace.core.hooklib.minecraft.SecondaryTransformerHook");
        checkConsoleStreamWithHeader("raw HaswellCore stdout omits INFO and colors its name blue",
            "[HaswellCore] Migrated 33 live cauldron.yml setting(s) to HaswellCore.yml.", "",
            blueHaswellCore + " Migrated 33 live cauldron.yml setting(s) to HaswellCore.yml.");
        checkConsoleStreamWithHeader("explicit raw HaswellCore INFO is omitted from the header",
            "[INFO] [HaswellCore] LoaderFix: proxy installed", "",
            blueHaswellCore + " LoaderFix: proxy installed");
        String affinityAnsi = blueHaswellCore + " "
            + "Блокировка по ядрам отклонена - отключено в HaswellCore.yml";
        checkConsoleStreamWithHeader("raw affinity diagnostic omits INFO and gets a timestamp",
            "[HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml", "", affinityAnsi);
        checkConsoleStreamWithHeader("explicit raw affinity diagnostic omits INFO",
            "[INFO] [HaswellCore] Refusing to lock affinity, disabled in HaswellCore.yml", "", affinityAnsi);
        String redErrorLevel = esc + "[97m" + esc + "[1;31mОШИБКА" + esc + "[97m";
        checkConsoleStreamWithDefaultLevel("unheaded stderr exception gets ERROR and a timestamp",
            "java.io.FileNotFoundException: missing file", "ERROR", redErrorLevel,
            "java.io.FileNotFoundException: missing file");
        checkConsoleStackTraceInheritsLevel();
        checkConsoleStreamWithHeader("already timestamped Russian warning is normalized to yellow",
            "[22:40:10] [ПРЕДУПРЕЖДЕНИЕ] Unable to register a recipe", warningLevelToken,
            "Unable to register a recipe");
        checkConsoleStreamReinstallation();

        // English keeps the wording untranslated while retaining the compact HaswellCore header.
        System.setProperty("haswellcore.language", "en");
        check("english is identity",
            "[11:23:31] [INFO] Preparing level \"world\"",
            "[11:23:31] [INFO] Preparing level \"world\"");
        check("english give message is unchanged",
            "[13:14:21] [INFO] [Max_Haswell: Given [Blaster] * 1 to Max_Haswell]",
            "[13:14:21] [INFO] [Max_Haswell: Given [Blaster] * 1 to Max_Haswell]");
        check("english quit message is unchanged",
            "[13:38:40] [INFO] Max_Haswell left the game.",
            "[13:38:40] [INFO] Max_Haswell left the game.");
        check("english FML mod rejection is unchanged",
            "[14:02:32] [INFO] Rejecting connection CLIENT: [FMLMod:wanionlib{1.11.0}]",
            "[14:02:32] [INFO] Rejecting connection CLIENT: [FMLMod:wanionlib{1.11.0}]");
        check("english FML disconnect reason is unchanged",
            "[14:02:32] [INFO] Max_Haswell lost connection: Mod rejections [FMLMod:wanionlib{1.11.0}]",
            "[14:02:32] [INFO] Max_Haswell lost connection: Mod rejections [FMLMod:wanionlib{1.11.0}]");
        check("english warning severity is unchanged",
            "[13:39:01] [WARN] Server is overloaded",
            "[13:39:01] [WARN] Server is overloaded");
        check("english error severity is unchanged",
            "[13:39:02] [ERROR] Could not save world",
            "[13:39:02] [ERROR] Could not save world");
        check("english plugin loading is unchanged",
            "[14:33:26] [INFO] Loading PermissionsEx v1.23.42",
            "[14:33:26] [INFO] Loading PermissionsEx v1.23.42");
        check("english plugin enabling is unchanged",
            "[15:25:34] [INFO] Enabling LWC v4.5.92",
            "[15:25:34] [INFO] Enabling LWC v4.5.92");
        check("english plugin disabling keeps its original level",
            "[14:33:27] [INFO] Disabling LWC v4.5.89",
            "[14:33:27] [INFO] Disabling LWC v4.5.89");
        check("english HaswellCore update-check notice omits INFO",
            "[14:33:26] [INFO] [HaswellCore] Disabled the PermissionsEx update check before plugin initialization; set haswell.plugins.disablePermissionsExUpdater=false and updater=true to opt back in.",
            "[14:33:26] [HaswellCore] Disabled the PermissionsEx update check before plugin initialization; set haswell.plugins.disablePermissionsExUpdater=false and updater=true to opt back in.");
        checkConsoleStreamWithHeader("English raw HaswellCore bootstrap omits INFO",
            "[HaswellCore] Running pre-launch tweaks", "", "[HaswellCore] Running pre-launch tweaks");
        checkConsoleStreamWithHeader("English raw third-party output gets INFO and a timestamp",
            "MineTweaker: Applying additions and removals", infoLevelToken,
            "MineTweaker: Applying additions and removals");
        checkConsoleStreamWithHeader("English WorldEngine output gets INFO and a timestamp",
            "WorldEngine: -Registration completed successfully!", infoLevelToken,
            "WorldEngine: -Registration completed successfully!");
        check("english registered dimension is unchanged",
            "[14:33:28] [INFO] Registered Dimension: 22",
            "[14:33:28] [INFO] Registered Dimension: 22");
        check("english two-part dimension line is unchanged",
            "[14:33:28] [INFO] Loading dimension 22 (DIM22)",
            "[14:33:28] [INFO] Loading dimension 22 (DIM22)");
        System.clearProperty("haswellcore.language");
        check("unset language remains English",
            "[13:14:21] [INFO] [Max_Haswell: Given [Blaster] * 1 to Max_Haswell]",
            "[13:14:21] [INFO] [Max_Haswell: Given [Blaster] * 1 to Max_Haswell]");
        checkForgeConfigCommentLocalization();

        cleanupLocalizationFixtures();
        if (failures > 0) {
            System.out.println("ConsoleLangSelfTest: " + failures + " case(s) FAILED");
            System.exit(1);
        }
        System.out.println("ConsoleLangSelfTest: all " + cases + " cases passed");
    }

    private static void checkForgeConfigCommentLocalization() {
        String english = "Unloaded chunks can first be kept in a dormant cache for quicker\n"
            + "loading times. Specify the size (in chunks) of that cache here";
        String russian = "Выгруженные чанки могут временно храниться в кэше, чтобы ускорить повторную загрузку.\n"
            + "Укажите здесь размер кэша в чанках.";

        System.setProperty("haswellcore.language", "ru");
        checkExact("Forge config comments use Russian when explicitly requested",
            HaswellCoreLang.translateComment(english), russian);
        System.setProperty("haswellcore.language", "en");
        checkExact("Forge config comments stay English for explicit en",
            HaswellCoreLang.translateComment(english), english);
        System.clearProperty("haswellcore.language");
        checkExact("Forge config comments default to English when unset",
            HaswellCoreLang.translateComment(english), english);
    }

    private static void checkRuleTemplateDoesNotReprocessInsertedText() {
        String actual;
        try {
            java.lang.reflect.Constructor<HaswellCoreLang.Rule> constructor = HaswellCoreLang.Rule.class
                .getDeclaredConstructor(Pattern.class, String.class);
            constructor.setAccessible(true);
            HaswellCoreLang.Rule rule = constructor.newInstance(Pattern.compile("(.+):(.+)"), "{0} -> {1}");
            java.lang.reflect.Method apply = HaswellCoreLang.Rule.class.getDeclaredMethod("apply", String.class);
            apply.setAccessible(true);
            actual = (String) apply.invoke(rule, "literal{1}:tail");
        } catch (Exception failure) {
            actual = "<failed: " + failure + ">";
        }
        checkExact("localized template does not rescan placeholders inside inserted message text",
            actual, "literal{1} -> tail");
    }

    private static void prepareLocalizationFixtures() {
        try {
            localizationFixture = Files.createTempDirectory("haswellcore-console-lang-test");
            String itemNames = "Override\\ Item=Внешний перевод\n";
            Files.write(localizationFixture.resolve("item-names-ru.properties"),
                itemNames.getBytes(StandardCharsets.UTF_8));
            // A broken external catalog must be ignored as one unit; its malformed Unicode
            // escape must not prevent the bundled Russian messages from loading.
            String malformedCatalog = "broken=" + '\\' + "u12G4\n";
            Files.write(localizationFixture.resolve("ru_RU.properties"),
                malformedCatalog.getBytes(StandardCharsets.UTF_8));
            System.setProperty("haswellcore.console.langdir", localizationFixture.toString());

            HashMap<String, String> english = new HashMap<String, String>();
            english.put("item.testReactor.name", "Test Reactor");
            english.put("item.override.name", "Override Item");
            LanguageRegistry.instance().injectLanguage("en_US", english);
            HashMap<String, String> russian = new HashMap<String, String>();
            russian.put("item.testReactor.name", "Тестовый реактор");
            russian.put("item.override.name", "Перевод из мода");
            LanguageRegistry.instance().injectLanguage("ru_RU", russian);
        } catch (IOException e) {
            throw new RuntimeException("Could not prepare console localization fixtures", e);
        }
    }

    private static void cleanupLocalizationFixtures() {
        if (localizationFixture == null) {
            return;
        }
        try {
            Files.deleteIfExists(localizationFixture.resolve("item-names-ru.properties"));
            Files.deleteIfExists(localizationFixture.resolve("ru_RU.properties"));
            Files.deleteIfExists(localizationFixture);
        } catch (IOException ignored) {
            // Test fixtures are temporary and must not turn a successful self-test into a failure.
        }
        System.clearProperty("haswellcore.console.langdir");
    }

    private static void check(String name, String input, String expected) {
        checkExact(name, HaswellCoreLang.translateConsoleLine(input), expected);
    }

    private static void checkConsoleStream(String name, String input, String expectedAnsi) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream base = new PrintStream(bytes);
        HaswellCoreConsoleStream stream = new HaswellCoreConsoleStream(base, "file.encoding");
        stream.print(input);
        stream.println();
        stream.flush();
        checkExact(name, consoleOutputWithoutLineTerminator(bytes), expectedAnsi);
    }

    private static void checkConsoleStreamWithHeader(String name, String input,
                                                       String expectedLevelToken, String expectedMessage) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream base = new PrintStream(bytes);
        HaswellCoreConsoleStream stream = new HaswellCoreConsoleStream(base, "file.encoding");
        stream.print(input);
        stream.println();
        stream.flush();
        checkTimestampedConsoleLine(name,
            consoleOutputWithoutLineTerminator(bytes), expectedLevelToken, expectedMessage);
    }

    private static void checkConsoleStreamHaswellCoreHeader(String name, String input,
                                                             String expectedBody) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream base = new PrintStream(bytes);
        HaswellCoreConsoleStream stream = new HaswellCoreConsoleStream(base, "file.encoding");
        stream.print(input);
        stream.println();
        stream.flush();
        String infoLevelToken = "\u001B[97m\u001B[1;32mINFO\u001B[97m";
        checkTimestampedConsoleLine(name,
            consoleOutputWithoutLineTerminator(bytes), infoLevelToken, expectedBody);
    }

    private static void checkConsoleStreamWithDefaultLevel(String name, String input,
                                                            String defaultLevel, String expectedLevelToken,
                                                            String expectedMessage) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream base = new PrintStream(bytes);
        HaswellCoreConsoleStream stream =
            new HaswellCoreConsoleStream(base, "file.encoding", defaultLevel);
        stream.print(input);
        stream.println();
        stream.flush();
        checkTimestampedConsoleLine(name,
            consoleOutputWithoutLineTerminator(bytes), expectedLevelToken, expectedMessage);
    }

    private static String consoleOutputWithoutLineTerminator(ByteArrayOutputStream bytes) {
        String output = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        String terminator = System.lineSeparator();
        return output.endsWith(terminator)
            ? output.substring(0, output.length() - terminator.length()) : output;
    }

    private static void checkTimestampedConsoleLine(String name, String actual,
                                                     String expectedLevelToken, String expectedMessage) {
        String regex = Pattern.quote("\u001B[97m") + "\\[\\d{2}:\\d{2}:\\d{2}\\] ";
        if (!expectedLevelToken.isEmpty()) {
            regex += Pattern.quote("[" + expectedLevelToken + "] ");
        }
        checkMatches(name, actual, regex + Pattern.quote(expectedMessage));
    }

    private static void checkConsoleStreamWriteFragments() {
        String esc = "\u001B";
        String infoLevel = esc + "[97m" + esc + "[1;32mINFO" + esc + "[97m";
        ByteArrayOutputStream translatedBytes = new ByteArrayOutputStream();
        HaswellCoreConsoleStream outerStream = new HaswellCoreConsoleStream(
            new PrintStream(translatedBytes), "file.encoding", "INFO");
        HaswellCoreConsoleStream middleStream = new HaswellCoreConsoleStream(
            outerStream, "file.encoding", "INFO");
        HaswellCoreConsoleStream translatedStream = new HaswellCoreConsoleStream(
            middleStream, "file.encoding", "INFO");
        String translatedInput = "[23:33:40] [" + infoLevel + "] "
            + "Preparing level \"world\"";
        byte[] translatedSource = translatedInput.getBytes(StandardCharsets.UTF_8);
        int ansiSplit = translatedInput.indexOf(esc + "[1;32m") + 4;
        int messageSplit = translatedInput.indexOf("Preparing") + 5;
        translatedStream.write(translatedSource, 0, ansiSplit);
        translatedStream.flush();
        checkExact("incomplete timestamped record stays buffered after flush",
            new String(translatedBytes.toByteArray(), StandardCharsets.UTF_8), "");
        translatedStream.write(translatedSource, ansiSplit, messageSplit - ansiSplit);
        translatedStream.flush();
        checkExact("split ANSI level still stays buffered after flush",
            new String(translatedBytes.toByteArray(), StandardCharsets.UTF_8), "");
        translatedStream.write(translatedSource, messageSplit, translatedSource.length - messageSplit);
        translatedStream.println();
        translatedStream.flush();
        checkTimestampedConsoleLine("split appender writes across nested console streams are formatted once",
            new String(translatedBytes.toByteArray(), StandardCharsets.UTF_8), infoLevel,
            "Подготовка уровня \"world\"" + System.lineSeparator());

        ByteArrayOutputStream utf8Bytes = new ByteArrayOutputStream();
        HaswellCoreConsoleStream utf8Stream = new HaswellCoreConsoleStream(
            new PrintStream(utf8Bytes), "file.encoding", "INFO");
        String utf8Message = "Plugin пишет: сообщение готово";
        byte[] utf8Source = utf8Message.getBytes(StandardCharsets.UTF_8);
        int utf8Split = "Plugin пишет: ".getBytes(StandardCharsets.UTF_8).length + 1;
        utf8Stream.write(utf8Source, 0, utf8Split);
        utf8Stream.write(utf8Source, utf8Split, utf8Source.length - utf8Split);
        utf8Stream.println();
        utf8Stream.flush();
        checkTimestampedConsoleLine("split UTF-8 bytes stay intact and get the stdout header",
            new String(utf8Bytes.toByteArray(), StandardCharsets.UTF_8),
            infoLevel, utf8Message + System.lineSeparator());

        ByteArrayOutputStream partialBytes = new ByteArrayOutputStream();
        HaswellCoreConsoleStream partialStream = new HaswellCoreConsoleStream(
            new PrintStream(partialBytes), "file.encoding", "INFO");
        partialStream.print("Unheaded partial output");
        partialStream.flush();
        checkTimestampedConsoleLine("ordinary unheaded partial output remains visible on flush",
            new String(partialBytes.toByteArray(), StandardCharsets.UTF_8), infoLevel,
            "Unheaded partial output");
    }

    private static void checkConsoleStackTraceInheritsLevel() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream base = new PrintStream(bytes);
        HaswellCoreConsoleStream stream = new HaswellCoreConsoleStream(base, "file.encoding", "INFO");
        stream.print("[ERROR] Failed to download contributors list" + System.lineSeparator());
        stream.print("java.io.FileNotFoundException: missing contributors.json" + System.lineSeparator());
        stream.print("\tat example.ContributorHandler.load(ContributorHandler.java:42)" + System.lineSeparator());
        stream.print("Caused by: java.io.IOException: low-level failure" + System.lineSeparator());
        stream.flush();

        String[] lines = new String(bytes.toByteArray(), StandardCharsets.UTF_8).split("\\r?\\n");
        String esc = "\u001B";
        String errorLevel = esc + "[97m" + esc + "[1;31mОШИБКА" + esc + "[97m";
        if (lines.length < 4) {
            checkExact("logger exception headline and native stack trace remain intact",
                String.valueOf(lines.length >= 4), "true");
            return;
        }
        checkTimestampedConsoleLine("logger error keeps ERROR severity",
            lines[0], errorLevel, "Failed to download contributors list");
        checkTimestampedConsoleLine("exception headline inherits its logger severity",
            lines[1], errorLevel, "java.io.FileNotFoundException: missing contributors.json");
        checkExact("stack frame stays in native Java format",
            lines[2], "\tat example.ContributorHandler.load(ContributorHandler.java:42)");
        checkExact("cause stays in native Java format",
            lines[3], "Caused by: java.io.IOException: low-level failure");
    }

    private static void checkConsoleStreamReinstallation() {
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        ByteArrayOutputStream replacedOut = new ByteArrayOutputStream();
        ByteArrayOutputStream replacedErr = new ByteArrayOutputStream();
        boolean firstInstallWrappedOut = false;
        boolean firstInstallWrappedErr = false;
        boolean repeatedInstallKeptStreams = false;
        boolean replacementWasRewrapped = false;
        boolean reattachedInstallWasIdempotent = false;
        String actualOut = "";
        String actualErr = "";
        String originalStdoutEncoding = System.getProperty("sun.stdout.encoding");
        String originalStderrEncoding = System.getProperty("sun.stderr.encoding");
        try {
            System.setProperty("sun.stdout.encoding", StandardCharsets.UTF_8.name());
            System.setProperty("sun.stderr.encoding", StandardCharsets.UTF_8.name());
            System.setOut(utf8PrintStream(new ByteArrayOutputStream()));
            System.setErr(utf8PrintStream(new ByteArrayOutputStream()));
            HaswellCoreConsoleStream.install();
            PrintStream firstOut = System.out;
            PrintStream firstErr = System.err;
            firstInstallWrappedOut = firstOut instanceof HaswellCoreConsoleStream;
            firstInstallWrappedErr = firstErr instanceof HaswellCoreConsoleStream;

            HaswellCoreConsoleStream.install();
            repeatedInstallKeptStreams = System.out == firstOut && System.err == firstErr;

            System.setOut(utf8PrintStream(replacedOut));
            System.setErr(utf8PrintStream(replacedErr));
            HaswellCoreConsoleStream.install();
            PrintStream reattachedOut = System.out;
            PrintStream reattachedErr = System.err;
            replacementWasRewrapped = reattachedOut instanceof HaswellCoreConsoleStream
                && reattachedErr instanceof HaswellCoreConsoleStream
                && reattachedOut != firstOut && reattachedErr != firstErr;

            HaswellCoreConsoleStream.install();
            reattachedInstallWasIdempotent = System.out == reattachedOut && System.err == reattachedErr;
            System.out.println("[HaswellCore] Migrated 33 live cauldron.yml setting(s) to HaswellCore.yml.");
            System.err.println("[HaswellCore] Console localization disabled: test");
            System.out.flush();
            System.err.flush();
            actualOut = new String(replacedOut.toByteArray(), StandardCharsets.UTF_8);
            actualErr = new String(replacedErr.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
            restoreSystemProperty("sun.stdout.encoding", originalStdoutEncoding);
            restoreSystemProperty("sun.stderr.encoding", originalStderrEncoding);
        }

        checkExact("console stream installation wraps stdout",
            String.valueOf(firstInstallWrappedOut), "true");
        checkExact("console stream installation wraps stderr",
            String.valueOf(firstInstallWrappedErr), "true");
        checkExact("repeated console stream installation is idempotent",
            String.valueOf(repeatedInstallKeptStreams), "true");
        checkExact("console stream installation reattaches after replacement",
            String.valueOf(replacementWasRewrapped), "true");
        checkExact("reattached console stream installation stays idempotent",
            String.valueOf(reattachedInstallWasIdempotent), "true");
        String esc = "\u001B";
        String blueHaswellCore = "[" + esc + "[0;94mHaswellCore" + esc + "[0;97m]";
        String lineSeparator = System.lineSeparator();
        checkTimestampedConsoleLine("reattached stdout omits INFO and colors the name blue", actualOut, "",
            blueHaswellCore + " Migrated 33 live cauldron.yml setting(s) to HaswellCore.yml." + lineSeparator);
        String redError = esc + "[97m" + esc + "[1;31mОШИБКА" + esc + "[97m";
        checkTimestampedConsoleLine("reattached stderr keeps its localized error level and only the name blue", actualErr,
            redError, blueHaswellCore + " Console localization disabled: test" + lineSeparator);
    }

    private static PrintStream utf8PrintStream(ByteArrayOutputStream bytes) {
        try {
            return new PrintStream(bytes, true, StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            throw new IllegalStateException("UTF-8 is unavailable for console stream test", e);
        }
    }

    private static void restoreSystemProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }

    private static void checkExact(String name, String actual, String expected) {
        cases++;
        if (expected.equals(actual)) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name);
            System.out.println("  expected: " + show(expected));
            System.out.println("  actual:   " + show(actual));
            System.out.println("::error title=ConsoleLangSelfTest::" + name + ": expected ["
                + show(expected) + "], actual [" + show(actual) + "]");
        }
    }

    private static void checkMatches(String name, String actual, String regex) {
        cases++;
        if (Pattern.matches(regex, actual)) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name);
            System.out.println("  expected regex: " + show(regex));
            System.out.println("  actual:          " + show(actual));
            System.out.println("::error title=ConsoleLangSelfTest::" + name + ": expected regex ["
                + show(regex) + "], actual [" + show(actual) + "]");
        }
    }

    private static String show(String s) {
        return s.replace("\u001B", "<ESC>").replace("\n", "\\n");
    }
}
