import io.github.haswellcore.util.HaswellCoreLang;

/**
 * Console-localization contract test, run by CI against the built server jar
 * (see the "Console localization self-test" step in .github/workflows/branch-build.yml):
 * synthetic console lines go through {@link HaswellCoreLang#translateConsoleLine} and the
 * output must match exactly. Covers the head-split path (log4j2's short
 * "[HH:mm:ss] [LEVEL] " format with and without ANSI colour escapes around the level),
 * the bootstrap single-bracket path, FML source-decoration stripping, unknown-line
 * pass-through, Minecraft achievement localization and legacy color-code rendering. Exits
 * non-zero on the first mismatch, so a localization regression can
 * never ship silently again (v19 shipped with every coloured log4j2 line untranslated).
 *
 * Compile and run:
 *   javac -encoding UTF-8 -cp HaswellCore-1.7.10-vN.jar -d /tmp/selftest scripts/ConsoleLangSelfTest.java
 *   java -cp HaswellCore-1.7.10-vN.jar:/tmp/selftest ConsoleLangSelfTest
 */
public class ConsoleLangSelfTest {

    private static int failures = 0;

    public static void main(String[] args) {
        System.setProperty("haswellcore.language", "ru");

        final String esc = "\u001B";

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
            "[HaswellCore] Выполняю твики перед запуском");

        // 5. FML TracingPrintStream decoration is stripped before matching.
        check("source decoration stripped",
            "[11:23:31] [INFO] [net.minecraft.server.MinecraftServer:func_71218_q:123]: Preparing level \"world\"",
            "[11:23:31] [INFO] Подготовка уровня \"world\"");

        // 6. Unknown line passes through untouched, ANSI head included.
        check("unknown line untouched",
            "[11:23:31] [" + esc + "[33mWARN" + esc + "[39m] Some line from a mod nobody translated",
            "[11:23:31] [" + esc + "[33mWARN" + esc + "[39m] Some line from a mod nobody translated");

        // 7. Missing/corrupt runtime libraries must point at the archive, not a network fallback.
        check("offline library validation message",
            "[HaswellCore] Server libraries are missing or failed checksum verification. Automatic downloads are disabled.",
            "[HaswellCore] Библиотеки сервера отсутствуют или не прошли проверку контрольных сумм. Автоматическое скачивание отключено.");
        check("offline library problem detail",
            "[HaswellCore] Library issue: missing JAR: example:library:1.0",
            "[HaswellCore] Проблема с библиотекой: missing JAR: example:library:1.0");
        check("offline archive instruction",
            "[HaswellCore] Download the matching HaswellCore-libraries.zip and extract it beside the server jar; it must create a libraries folder there.",
            "[HaswellCore] Скачайте архив HaswellCore-libraries.zip той же версии и распакуйте рядом с jar сервера; внутри должна появиться папка libraries.");
        check("deferred library archive instruction",
            "[HaswellCore] example:library:1.0 is missing from /server/libraries/example/library/1.0/example-library-1.0.jar and will not be available. Extract HaswellCore-libraries.zip for this release next to the server jar.",
            "[HaswellCore] example:library:1.0 отсутствует в /server/libraries/example/library/1.0/example-library-1.0.jar и будет недоступна. Распакуйте HaswellCore-libraries.zip этой версии рядом с jar сервера.");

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

        // 15. Legacy Minecraft colors become ANSI sequences for the console.
        checkExact("Minecraft color codes render as ANSI",
            HaswellCoreLang.renderMinecraftFormattingCodes("§6gold§r"),
            esc + "[0;33mgold" + esc + "[0m");

        // 16. English flag: recognized lines stay English (identity for these inputs).
        System.setProperty("haswellcore.language", "en");
        check("english is identity",
            "[11:23:31] [INFO] Preparing level \"world\"",
            "[11:23:31] [INFO] Preparing level \"world\"");

        if (failures > 0) {
            System.out.println("ConsoleLangSelfTest: " + failures + " case(s) FAILED");
            System.exit(1);
        }
        System.out.println("ConsoleLangSelfTest: all 16 cases passed");
    }

    private static void check(String name, String input, String expected) {
        checkExact(name, HaswellCoreLang.translateConsoleLine(input), expected);
    }

    private static void checkExact(String name, String actual, String expected) {
        if (expected.equals(actual)) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name);
            System.out.println("  expected: " + show(expected));
            System.out.println("  actual:   " + show(actual));
        }
    }

    private static String show(String s) {
        return s.replace("\u001B", "<ESC>").replace("\n", "\\n");
    }
}