package io.github.haswellcore.util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.haswellcore.bootstrap.LibraryManager;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.ModMetadata;
import cpw.mods.fml.common.registry.LanguageRegistry;

/**
 * Localization support for HaswellCore console output and configuration comments.
 *
 * <p>Two catalogs live under {@code assets/haswellcore/lang/} inside the server jar:
 * {@code ru_RU.properties} / {@code en_US.properties} (console line rules) and
 * {@code comments.properties} (English -> Russian descriptions for HaswellCore and Forge
 * configuration comments), plus {@code achievement-titles-ru.properties} and
 * {@code item-names-ru.properties} for console-only name translations. Every catalog can be
 * overridden or extended from the directory
 * {@code haswellcore-lang/} next to the server jar (or {@code -Dhaswellcore.console.langdir=...}),
 * so an admin can fix a translation without rebuilding the jar.</p>
 *
 * <p>The active language is {@code -Dhaswellcore.language=ru|en} (or the same key in
 * {@code inject.properties}; the pre-rename {@code haswell.language} key is still
 * honoured); when unset the console and the config comments stay
 * English - Russian is an explicit opt-in, never inherited from the JVM locale.
 * Console rules only rewrite messages they recognise; the console stream separately turns
 * Minecraft section-sign formatting codes into ANSI, while file logs retain the originals.</p>
 */
public final class HaswellCoreLang {

    private static final String LANGUAGE_PROPERTY = "haswellcore.language";
    private static final String LANG_DIR_PROPERTY = "haswellcore.console.langdir";
    private static final String DEFAULT_LANG_DIR = "haswellcore-lang";
    private static final String LEGACY_LANG_DIR = "haswell-core-lang";
    private static final String RESOURCE_DIR = "/assets/haswellcore/lang/";

    /** One console line rule: a regex against the message plus a localized template. */
    public static final class Rule {
        private final Pattern pattern;
        private final String template;

        Rule(Pattern pattern, String template) {
            this.pattern = pattern;
            this.template = template;
        }

        String apply(String message) {
            Matcher matcher = pattern.matcher(message);
            if (!matcher.matches()) {
                return null;
            }
            StringBuffer result = new StringBuffer(template.length());
            Matcher placeholders = TEMPLATE_PARAMETER.matcher(template);
            while (placeholders.find()) {
                String replacement = placeholders.group();
                try {
                    int groupIndex = Integer.parseInt(placeholders.group(1));
                    if (groupIndex < matcher.groupCount()) {
                        String group = matcher.group(groupIndex + 1);
                        replacement = group == null ? "" : group;
                    }
                } catch (NumberFormatException ignored) {
                    // Keep an invalid or out-of-range external placeholder unchanged.
                }
                placeholders.appendReplacement(result, Matcher.quoteReplacement(replacement));
            }
            placeholders.appendTail(result);
            return result.toString();
        }
    }

    /**
     * The "[fully.qualified.Class:method:42]: " prefix FML's TracingPrintStream (and any
     * stdout capture built like it) decorates captured lines with. Note the closing
     * bracket comes before the colon - {@code [Class:method:42]: } - matching it in the
     * other order would silently never strip anything.
     */
    private static final Pattern SOURCE_DECORATION = Pattern.compile("^\\[[^\\]]*:[^\\]]*:\\d+\\]:\\s*");

    /**
     * The head of a short console line: {@code "[HH:mm:ss] [LEVEL] "} with no colon before
     * the message. The level token may be wrapped in ANSI colour codes, and log4j2's
     * {@code %highlight} emits MORE THAN ONE escape around it (a reset plus the style
     * sequence, e.g. {@code ESC[39m ESC[1;32mINFO ESC[39m}), so both sides allow any
     * number of escapes, not just one. Tolerating a single escape was the v19 regression:
     * every coloured log4j2 line missed the head split, fell through to the legacy
     * {@code "]: "} search, found nothing and passed through untranslated.
     * Bootstrap lines like {@code "[HaswellCore] ..."} deliberately do NOT match: they carry
     * a single bracket group and must keep reaching the rules whole.
     */
    private static final String ANSI_ESCAPE = "\\u001B\\[[0-9;]*[A-Za-z]";
    private static final Pattern SHORT_FORMAT_HEAD = Pattern.compile(
        "^(?:" + ANSI_ESCAPE + ")*\\[[^\\]]*\\](?:" + ANSI_ESCAPE + ")* "
            + "\\[(?:" + ANSI_ESCAPE + ")*[A-Z]+(?:" + ANSI_ESCAPE + ")*\\] ");
    private static final Pattern DUPLICATE_HASWELLCORE_TIMESTAMP = Pattern.compile(
        "^((?:" + ANSI_ESCAPE + ")*\\[\\d{2}:\\d{2}:\\d{2}\\](?:" + ANSI_ESCAPE + ")* )"
            + "(?:(?:" + ANSI_ESCAPE + ")*\\[\\d{2}:\\d{2}:\\d{2}\\](?:" + ANSI_ESCAPE + ")* )+"
            + "(?=(?:" + ANSI_ESCAPE + ")*\\[(?:" + ANSI_ESCAPE + ")*HaswellCore)");
    private static final Pattern TIMESTAMPED_HASWELLCORE_HEAD = Pattern.compile(
        "^((?:" + ANSI_ESCAPE + ")*\\[\\d{2}:\\d{2}:\\d{2}\\](?:" + ANSI_ESCAPE + ")* )"
            + "(?=(?:" + ANSI_ESCAPE + ")*\\[(?:" + ANSI_ESCAPE + ")*HaswellCore)");
    private static final String HASWELLCORE_PREFIX = "[HaswellCore]";
    private static final String HASWELLCORE_RU_PREFIX = "[§9HaswellCore§r]";
    private static final Pattern SHORT_FORMAT_TIMESTAMP = Pattern.compile(
        "^((?:" + ANSI_ESCAPE + ")*\\[[^\\]]*\\](?:" + ANSI_ESCAPE + ")* )");
    private static final Pattern SHORT_FORMAT_LEVEL = Pattern.compile(
        "^((?:" + ANSI_ESCAPE + ")*\\[[^\\]]*\\](?:" + ANSI_ESCAPE + ")* "
            + "\\[(?:" + ANSI_ESCAPE + ")*)([A-Z]+)((?:" + ANSI_ESCAPE + ")*\\] )$");
    private static final Pattern LEGACY_FORMAT_LEVEL = Pattern.compile(
        "^((?:" + ANSI_ESCAPE + ")*\\[[^\\]]*\\](?:" + ANSI_ESCAPE + ")* "
            + "\\[[^/\\]]*/)((?:" + ANSI_ESCAPE + ")*)([A-Z]+)((?:" + ANSI_ESCAPE + ")*\\].*\\]: )$");
    private static final Pattern ANSI_CONSOLE_FORMATTING_CODE = Pattern.compile(ANSI_ESCAPE);
    private static final Pattern ANSI_GREEN_FOREGROUND = Pattern.compile(
        "(\\u001B\\[(?:[0-9]+;)*)((?:32|92))(m)");

    private static final Pattern MINECRAFT_FORMATTING_CODE = Pattern.compile("(?i)§[0-9a-fk-or]");
    private static final Pattern TEMPLATE_PARAMETER = Pattern.compile("\\{(\\d+)\\}");
    private static final Pattern BRACKETED_ACHIEVEMENT = Pattern.compile(
        "^\\[(.+?)\\](.+?) has just earned the achievement \\[(.+)\\]$");
    private static final Pattern SIMPLE_ACHIEVEMENT = Pattern.compile(
        "^(.+?) has just earned the achievement \\[(.+)\\]$");
    private static final Pattern GIVE_SUCCESS = Pattern.compile(
        "^\\[(.+?): Given \\[(.+)\\] \\* (\\d+) to (.+)\\]$");
    private static final Pattern FML_CONNECTION_REJECTION = Pattern.compile(
        "^Rejecting connection (CLIENT|SERVER): \\[(.+)\\]$");
    private static final Pattern FML_PLAYER_REJECTION = Pattern.compile(
        "^(.+) lost connection: Mod rejections \\[(.+)\\]$");
    private static final Pattern FML_MOD_DESCRIPTOR = Pattern.compile(
        "FMLMod:([^,\\s\\[\\]{}]+)\\{([^{}]*)\\}");
    private static final Pattern PLUGIN_DISABLING_MESSAGE = Pattern.compile(
        "^Disabling .+ v\\S+$");
    private static final Pattern LEADING_MINECRAFT_FORMATTING_CODES = Pattern.compile(
        "^(?:§[0-9a-fk-or])+", Pattern.CASE_INSENSITIVE);
    private static final String MINECRAFT_COLOR_DIGITS = "0123456789abcdef";
    // The console style deliberately renders Minecraft's §7/§8 gray shades as white to
    // match the requested bright-white message body; explicit accent colors remain intact.
    private static final String[] MINECRAFT_COLOR_ANSI = {"30", "34", "32", "36", "31", "35", "33", "97",
        "97", "94", "92", "96", "91", "95", "93", "97"};

    private static final Map<String, List<Rule>> RULES_BY_LANGUAGE = new LinkedHashMap<String, List<Rule>>();
    private static final Map<String, String> COMMENTS_RU = new LinkedHashMap<String, String>();
    private static final Map<String, String> ACHIEVEMENT_TITLES_RU = new LinkedHashMap<String, String>();
    private static final Map<String, String> ITEM_NAME_FALLBACKS_RU = new LinkedHashMap<String, String>();
    private static final Map<String, String> ITEM_NAMES_RU = new LinkedHashMap<String, String>();
    private static volatile Map<String, String> REGISTERED_ITEM_NAMES_RU = Collections.emptyMap();
    private static volatile boolean registeredItemNamesLoaded = false;
    private static boolean loaded = false;

    private HaswellCoreLang() {
    }

    /** {@code "ru"} or {@code "en"}; never null. */
    public static String language() {
        String configured = System.getProperty(LANGUAGE_PROPERTY);
        if (configured == null) {
            // Pre-rename key: releases up to Haswell v17 used haswell.language.
            configured = System.getProperty("haswell.language");
        }
        if (configured != null && !configured.trim().isEmpty()) {
            String normalized = configured.trim().toLowerCase(Locale.ROOT);
            return normalized.startsWith("ru") ? "ru" : "en";
        }
        // Deliberately no JVM-locale fallback: on a Russian Windows desktop the JVM default
        // locale is ru, which would translate the console and the config comments without the
        // admin ever asking for it. Russian is an explicit opt-in only.
        return "en";
    }

    /**
     * Picks between a localized pair for config VALUES and player-facing messages (unlike
     * comments, which go through comments.properties): Russian when {@code haswellcore.language=ru}
     * was explicitly requested, English otherwise - including when the property is unset or
     * {@code =en}. Only the default written into a freshly generated config uses this; an
     * existing config file always keeps whatever value the admin has in it.
     */
    public static String pick(String english, String russian) {
        return "ru".equals(language()) ? russian : english;
    }

    /**
     * Translates one rendered console line. Only the message part (after the short console
     * head {@code "[HH:mm:ss] [LEVEL] "}, a timestamp directly before a HaswellCore tag, or
     * the legacy {@code "]: "} head) is matched against the rules. Unrecognized lines are
     * returned unchanged apart from stripping the {@code [Class:method:line]:} decoration.
     */
    public static String translateConsoleLine(String line) {
        ensureLoaded();
        // Some layered console routes feed the same timestamp through twice. Collapse only
        // repeated adjacent timestamps immediately before a HaswellCore tag, regardless of language.
        line = DUPLICATE_HASWELLCORE_TIMESTAMP.matcher(line).replaceFirst("$1");
        String language = language();
        List<Rule> rules = RULES_BY_LANGUAGE.get(language);
        if (rules == null || rules.isEmpty()) {
            return line;
        }
        String head;
        String message;
        Matcher shortHead = SHORT_FORMAT_HEAD.matcher(line);
        if (shortHead.lookingAt()) {
            // "[HH:mm:ss] [LEVEL] message" - the level possibly wrapped in ANSI colours.
            head = line.substring(0, shortHead.end());
            message = line.substring(shortHead.end());
        } else {
            Matcher timestampedHaswellCoreHead = TIMESTAMPED_HASWELLCORE_HEAD.matcher(line);
            if (timestampedHaswellCoreHead.lookingAt()) {
                // A few launch paths log the HaswellCore tag directly after the timestamp,
                // without an intervening level token. Keep the timestamp and still recognize
                // the diagnostic tag so it receives the same blue name treatment.
                head = line.substring(0, timestampedHaswellCoreHead.end());
                message = line.substring(timestampedHaswellCoreHead.end());
            } else {
                // Legacy full format "[HH:mm:ss] [thread/LEVEL] [logger]: message", e.g. from
                // anything still rendering the old pattern; "]: " is its first occurrence.
                int separator = line.indexOf("]: ");
                head = separator >= 0 ? line.substring(0, separator + 3) : "";
                message = separator >= 0 ? line.substring(separator + 3) : line;
            }
        }
        message = stripSourceDecoration(message);
        String unformattedMessage = MINECRAFT_FORMATTING_CODE.matcher(message).replaceAll("");
        String messageWithoutConsoleFormatting =
            ANSI_CONSOLE_FORMATTING_CODE.matcher(unformattedMessage).replaceAll("");
        boolean isHaswellCoreMessage = messageWithoutConsoleFormatting.startsWith(HASWELLCORE_PREFIX);
        boolean haswellCoreMessage = "ru".equals(language) && isHaswellCoreMessage;
        if (isHaswellCoreMessage) {
            head = stripHaswellCoreInfoLevel(head);
        }
        if ("ru".equals(language)) {
            String modRejection = translateFmlModRejection(unformattedMessage);
            if (modRejection != null) {
                return localizeConsoleHead(head, true) + modRejection;
            }
            if (haswellCoreMessage) {
                head = localizeHaswellCoreHead(head);
            } else {
                boolean pluginDisabling = PLUGIN_DISABLING_MESSAGE.matcher(unformattedMessage).matches();
                head = localizeConsoleHead(head, pluginDisabling);
            }
            String achievement = translateAchievementAnnouncement(unformattedMessage);
            if (achievement != null) {
                return formatHaswellCoreLine(head + achievement, haswellCoreMessage);
            }
            String giveSuccess = translateGiveSuccess(unformattedMessage);
            if (giveSuccess != null) {
                return formatHaswellCoreLine(
                    head + preserveLeadingFormattingCodes(message, giveSuccess), haswellCoreMessage);
            }
        }
        for (Rule rule : rules) {
            String translated = rule.apply(message);
            if (translated == null && "ru".equals(language) && !message.equals(unformattedMessage)) {
                translated = rule.apply(unformattedMessage);
                if (translated != null) {
                    translated = preserveLeadingFormattingCodes(message, translated);
                }
            }
            if (translated != null) {
                return formatHaswellCoreLine(head + translated, haswellCoreMessage);
            }
        }
        // Unrecognised lines keep their text but still lose the decoration: the
        // console is meant to read as a clean message feed, the file keeps the detail.
        return formatHaswellCoreLine(head + message, haswellCoreMessage);
    }

    private static String translateAchievementAnnouncement(String message) {
        Matcher bracketed = BRACKETED_ACHIEVEMENT.matcher(message);
        if (bracketed.matches()) {
            String title = translateAchievementTitle(bracketed.group(3));
            return "§4[§6" + bracketed.group(1) + "§4]§7" + bracketed.group(2)
                + " получил достижение [" + title + "]";
        }
        Matcher simple = SIMPLE_ACHIEVEMENT.matcher(message);
        if (simple.matches()) {
            return simple.group(1) + " получил достижение ["
                + translateAchievementTitle(simple.group(2)) + "]";
        }
        return null;
    }

    private static String translateAchievementTitle(String english) {
        String russian = ACHIEVEMENT_TITLES_RU.get(english);
        return russian == null ? english : russian;
    }

    /**
     * Localizes the vanilla /give success line for the console only. Player chat and
     * PlayerCommandPreprocess/command sender messages remain untouched.
     */
    private static String translateGiveSuccess(String message) {
        Matcher matcher = GIVE_SUCCESS.matcher(message);
        if (!matcher.matches()) {
            return null;
        }
        return "[" + matcher.group(1) + ": Выдано [" + translateItemName(matcher.group(2))
            + "] * " + matcher.group(3) + " игроку " + matcher.group(4) + "]";
    }

    private static String localizeConsoleHead(String head, boolean promoteInfoToWarning) {
        Matcher shortLevel = SHORT_FORMAT_LEVEL.matcher(head);
        if (shortLevel.matches()) {
            String severity = shortLevel.group(2);
            String decorations = shortLevel.group(1);
            if (promoteInfoToWarning && "INFO".equals(severity)) {
                severity = "WARN";
                decorations = colorWarningYellow(decorations);
            }
            return decorations + localizeSeverity(severity) + shortLevel.group(3);
        }

        Matcher legacyLevel = LEGACY_FORMAT_LEVEL.matcher(head);
        if (legacyLevel.matches()) {
            String severity = legacyLevel.group(3);
            String decorations = legacyLevel.group(2);
            if (promoteInfoToWarning && "INFO".equals(severity)) {
                severity = "WARN";
                decorations = colorWarningYellow(decorations);
            }
            return legacyLevel.group(1) + decorations + localizeSeverity(severity) + legacyLevel.group(4);
        }
        return head;
    }

    private static String stripHaswellCoreInfoLevel(String head) {
        Matcher level = SHORT_FORMAT_LEVEL.matcher(head);
        if (!level.matches() || !"INFO".equalsIgnoreCase(level.group(2))) {
            return head;
        }
        Matcher timestamp = SHORT_FORMAT_TIMESTAMP.matcher(head);
        return timestamp.lookingAt() ? timestamp.group(1) : head;
    }

    private static String localizeHaswellCoreHead(String head) {
        // stripHaswellCoreInfoLevel already removes INFO; retain/localize explicit WARN and ERROR.
        return localizeConsoleHead(head, false);
    }

    private static String formatHaswellCoreLine(String line, boolean haswellCoreMessage) {
        if (!haswellCoreMessage) {
            return line;
        }
        int prefix = line.indexOf(HASWELLCORE_PREFIX);
        if (prefix < 0) {
            return line;
        }
        return line.substring(0, prefix) + HASWELLCORE_RU_PREFIX
            + line.substring(prefix + HASWELLCORE_PREFIX.length());
    }

    private static String colorWarningYellow(String decorations) {
        Matcher matcher = ANSI_GREEN_FOREGROUND.matcher(decorations);
        StringBuffer yellow = new StringBuffer(decorations.length());
        while (matcher.find()) {
            // Drop the bold/bright modifier: ANSI 33 is yellow, while 1;33 often appears
            // pale yellow in Windows terminals.
            matcher.appendReplacement(yellow, Matcher.quoteReplacement("\u001B[33m"));
        }
        matcher.appendTail(yellow);
        return yellow.toString();
    }

    private static String localizeSeverity(String severity) {
        if ("WARN".equals(severity)) {
            return "ПРЕДУПРЕЖДЕНИЕ";
        }
        if ("ERROR".equals(severity)) {
            return "ОШИБКА";
        }
        return severity;
    }

    private static String translateFmlModRejection(String message) {
        Matcher connection = FML_CONNECTION_REJECTION.matcher(message);
        if (connection.matches()) {
            FormattedModList mods = formatFmlModList(connection.group(2));
            if (mods == null) {
                return null;
            }
            String side = "CLIENT".equals(connection.group(1)) ? "клиенте" : "сервере";
            if (mods.count == 1) {
                return "На " + side + " отсутствует мод: " + mods.text;
            }
            return "На " + side + " отсутствуют моды: " + mods.text;
        }

        Matcher player = FML_PLAYER_REJECTION.matcher(message);
        if (player.matches()) {
            FormattedModList mods = formatFmlModList(player.group(2));
            if (mods == null) {
                return null;
            }
            String reason = mods.count == 1 ? "отсутствия мода" : "отсутствия модов";
            return player.group(1) + " отключён от сервера из-за " + reason + ": " + mods.text;
        }

        return null;
    }

    private static final class FormattedModList {
        final String text;
        final int count;

        FormattedModList(String text, int count) {
            this.text = text;
            this.count = count;
        }
    }

    private static FormattedModList formatFmlModList(String list) {
        Matcher matcher = FML_MOD_DESCRIPTOR.matcher(list);
        StringBuffer formatted = new StringBuffer(list.length() + 24);
        int count = 0;
        while (matcher.find()) {
            String label = formatFmlMod(matcher.group(1), matcher.group(2));
            matcher.appendReplacement(formatted, Matcher.quoteReplacement(label));
            count++;
        }
        matcher.appendTail(formatted);
        return count == 0 ? null : new FormattedModList(formatted.toString(), count);
    }

    private static String formatFmlMod(String modId, String handshakeVersion) {
        String name = humanizeModId(modId);
        String version = handshakeVersion == null ? "" : handshakeVersion.trim();
        try {
            List<ModContainer> mods = Loader.instance().getModList();
            if (mods != null) {
                for (ModContainer mod : mods) {
                    if (mod == null || !modId.equals(mod.getModId())) {
                        continue;
                    }
                    ModMetadata metadata = mod.getMetadata();
                    String metadataName = mod.getName();
                    if (!hasText(metadataName) && metadata != null) {
                        metadataName = metadata.name;
                    }
                    if (hasText(metadataName)) {
                        name = metadataName.trim();
                    }
                    if (hasText(mod.getVersion())) {
                        version = mod.getVersion().trim();
                    }
                    if (metadata != null && hasText(metadata.version)) {
                        version = metadata.version.trim();
                    }
                    String artifactVersion = sourceArtifactVersion(mod, name);
                    if (hasText(artifactVersion)) {
                        version = artifactVersion;
                    }
                    break;
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Handshake diagnostics should still be readable if FML is not initialized yet.
        }
        if (!hasText(version)) {
            return name;
        }
        String versionLabel = version.startsWith("v") || version.startsWith("V")
                ? version : "v" + version;
        return name + "-" + versionLabel;
    }

    private static String sourceArtifactVersion(ModContainer mod, String displayName) {
        try {
            if (!hasText(displayName)) {
                return null;
            }
            File source = mod.getSource();
            if (source == null) {
                return null;
            }
            String fileName = source.getName();
            if (!fileName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                return null;
            }
            String stem = fileName.substring(0, fileName.length() - 4);
            if (stem.length() <= displayName.length()
                    || !stem.regionMatches(true, 0, displayName, 0, displayName.length())
                    || stem.charAt(displayName.length()) != '-') {
                return null;
            }
            String artifactVersion = stem.substring(displayName.length() + 1).trim();
            return artifactVersion.isEmpty() ? null : artifactVersion;
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static String humanizeModId(String modId) {
        if (modId == null || modId.trim().isEmpty()) {
            return "Неизвестный мод";
        }
        StringBuilder name = new StringBuilder(modId.length());
        boolean capitalize = true;
        for (int i = 0; i < modId.length(); i++) {
            char c = modId.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                name.append(' ');
                capitalize = true;
            } else {
                name.append(capitalize ? Character.toUpperCase(c) : c);
                capitalize = false;
            }
        }
        return name.toString().trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String translateItemName(String english) {
        String normalized = normalizeItemName(english);
        String explicit = ITEM_NAMES_RU.get(normalized);
        if (explicit != null && !explicit.trim().isEmpty()) {
            return explicit;
        }
        String registered = getRegisteredItemNamesRu().get(normalized);
        if (registered != null) {
            return registered;
        }
        String fallback = ITEM_NAME_FALLBACKS_RU.get(normalized);
        return fallback == null ? english : fallback;
    }

    /**
     * Builds a reverse en_US -> ru_RU name map from translations registered by Forge mods.
     * A name is translated only when its localization key ends in .name and the English
     * display name maps to one unambiguous Russian value across the loaded mods.
     */
    private static Map<String, String> getRegisteredItemNamesRu() {
        if (registeredItemNamesLoaded) {
            return REGISTERED_ITEM_NAMES_RU;
        }
        synchronized (HaswellCoreLang.class) {
            if (registeredItemNamesLoaded) {
                return REGISTERED_ITEM_NAMES_RU;
            }
            try {
                LanguageRegistry registry = LanguageRegistry.instance();
                Map<String, String> russian = registry.getLocalizationTable("ru_RU");
                Map<String, String> english = registry.getLocalizationTable("en_US");
                if (russian.isEmpty() || english.isEmpty()) {
                    return Collections.emptyMap();
                }

                SortedSet<String> keys = new TreeSet<String>(english.keySet());
                Map<String, String> names = new HashMap<String, String>();
                Set<String> ambiguous = new HashSet<String>();
                for (String key : keys) {
                    if (!key.endsWith(".name")) {
                        continue;
                    }
                    String source = normalizeItemName(english.get(key));
                    String translated = normalizeItemName(russian.get(key));
                    if (source.isEmpty() || translated.isEmpty() || source.equals(translated)) {
                        continue;
                    }
                    String previous = names.get(source);
                    if (previous == null) {
                        names.put(source, translated);
                    } else if (!previous.equals(translated)) {
                        ambiguous.add(source);
                    }
                }
                for (String name : ambiguous) {
                    names.remove(name);
                }
                REGISTERED_ITEM_NAMES_RU = Collections.unmodifiableMap(names);
                registeredItemNamesLoaded = true;
                return REGISTERED_ITEM_NAMES_RU;
            } catch (Throwable ignored) {
                // Localization is best-effort; a missing or not-yet-initialized FML registry
                // must never break command output or server startup.
                return Collections.emptyMap();
            }
        }
    }

    private static String normalizeItemName(String value) {
        return value == null ? "" : MINECRAFT_FORMATTING_CODE.matcher(value).replaceAll("").trim();
    }

    private static String preserveLeadingFormattingCodes(String original, String translated) {
        Matcher matcher = LEADING_MINECRAFT_FORMATTING_CODES.matcher(original);
        return (matcher.find() ? matcher.group() : "") + translated;
    }

    /**
     * Converts Minecraft's legacy section-sign formatting codes to ANSI for the live console.
     * File appenders keep the original Minecraft codes because this is only called by the
     * stdout/stderr wrapper.
     */
    public static String renderMinecraftFormattingCodes(String text) {
        if (text == null || text.indexOf('§') < 0) {
            return text;
        }
        StringBuilder rendered = new StringBuilder(text.length() + 32);
        boolean ansiStyleActive = false;
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (current == '§' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                int colorIndex = MINECRAFT_COLOR_DIGITS.indexOf(code);
                if (colorIndex >= 0) {
                    rendered.append("\u001B[0;").append(MINECRAFT_COLOR_ANSI[colorIndex]).append('m');
                    ansiStyleActive = true;
                    i++;
                    continue;
                }
                String ansiStyle = null;
                switch (code) {
                    case 'k': // Obfuscated text has no useful terminal equivalent.
                        i++;
                        continue;
                    case 'l': ansiStyle = "1"; break;
                    case 'm': ansiStyle = "9"; break;
                    case 'n': ansiStyle = "4"; break;
                    case 'o': ansiStyle = "3"; break;
                    case 'r': ansiStyle = "0;97"; break;
                    default: break;
                }
                if (ansiStyle != null) {
                    rendered.append("\u001B[").append(ansiStyle).append('m');
                    ansiStyleActive = code != 'r';
                    i++;
                    continue;
                }
            }
            rendered.append(current);
        }
        if (ansiStyleActive) {
            rendered.append("\u001B[0m");
        }
        return rendered.toString();
    }

    private static String stripSourceDecoration(String message) {
        return SOURCE_DECORATION.matcher(message).replaceFirst("");
    }

    /** Russian description for a configuration comment, or the English text itself. */
    public static String translateComment(String english) {
        ensureLoaded();
        if (!"ru".equals(language())) {
            return english;
        }
        String russian = COMMENTS_RU.get(english.trim());
        return russian != null ? russian : english;
    }

    /** Resolves a configured localization folder beside the server jar, with a CWD compatibility fallback. */
    static File resolveExternalDirectory(Path libraryRoot, Path workingDirectory, String configuredPath) {
        Path working = workingDirectory.toAbsolutePath().normalize();
        Path serverDirectory = libraryRoot.toAbsolutePath().normalize().getParent();
        if (serverDirectory == null) {
            serverDirectory = working;
        }
        Path requested = Paths.get(configuredPath);
        if (requested.isAbsolute()) {
            return requested.normalize().toFile();
        }
        if (configuredPath.isEmpty()) {
            return working.toFile();
        }

        Path besideJar = serverDirectory.resolve(requested).normalize();
        Path legacyWorkingDirectory = working.resolve(requested).normalize();
        if (!besideJar.equals(legacyWorkingDirectory)
                && !Files.exists(besideJar)
                && Files.isDirectory(legacyWorkingDirectory)) {
            return legacyWorkingDirectory.toFile();
        }
        return besideJar.toFile();
    }

    /** The current default folder wins; the pre-rename folder is used only if no new folder exists. */
    static File resolveDefaultExternalDirectory(Path libraryRoot, Path workingDirectory) {
        File current = resolveExternalDirectory(libraryRoot, workingDirectory, DEFAULT_LANG_DIR);
        if (current.isDirectory()) {
            return current;
        }
        File legacy = resolveExternalDirectory(libraryRoot, workingDirectory, LEGACY_LANG_DIR);
        return legacy.isDirectory() ? legacy : current;
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        String langDir = System.getProperty(LANG_DIR_PROPERTY);
        if (langDir == null) {
            langDir = System.getProperty("haswell.console.langdir"); // pre-rename key
        }
        File externalDir = langDir == null
                ? resolveDefaultExternalDirectory(LibraryManager.LIBRARY_ROOT, Paths.get("."))
                : resolveExternalDirectory(LibraryManager.LIBRARY_ROOT, Paths.get("."), langDir);
        Properties achievementTitles = loadJar("achievement-titles-ru.properties");
        achievementTitles.putAll(loadExternal(externalDir, "achievement-titles-ru.properties"));
        for (String key : achievementTitles.stringPropertyNames()) {
            ACHIEVEMENT_TITLES_RU.put(key, achievementTitles.getProperty(key));
        }
        Properties itemNameFallbacks = loadJar("item-names-ru.properties");
        for (String key : itemNameFallbacks.stringPropertyNames()) {
            ITEM_NAME_FALLBACKS_RU.put(normalizeItemName(key), itemNameFallbacks.getProperty(key));
        }
        Properties itemNameOverrides = loadExternal(externalDir, "item-names-ru.properties");
        for (String key : itemNameOverrides.stringPropertyNames()) {
            ITEM_NAMES_RU.put(normalizeItemName(key), itemNameOverrides.getProperty(key));
        }
        for (String language : new String[]{"en", "ru"}) {
            String file = "ru".equals(language) ? "ru_RU.properties" : "en_US.properties";
            Properties jar = loadJar(file);
            Properties external = loadExternal(externalDir, file);
            jar.putAll(external);
            List<Rule> rules = new ArrayList<Rule>();
            SortedSet<String> ids = new TreeSet<String>();
            for (Object key : jar.keySet()) {
                String name = String.valueOf(key);
                if (name.endsWith(".pattern")) {
                    ids.add(name.substring(0, name.length() - ".pattern".length()));
                }
            }
            for (String id : ids) {
                String pattern = jar.getProperty(id + ".pattern");
                String template = jar.getProperty(id + ".text");
                if (pattern == null || template == null) {
                    continue;
                }
                try {
                    rules.add(new Rule(Pattern.compile(pattern), template));
                } catch (Exception e) {
                    System.err.println("[HaswellCore] Ignoring malformed console localization rule '" + id + "': " + e.getMessage());
                }
            }
            RULES_BY_LANGUAGE.put(language, rules);
        }
        Properties comments = loadJar("comments.properties");
        comments.putAll(loadExternal(externalDir, "comments.properties"));
        SortedSet<String> ids = new TreeSet<String>();
        for (Object key : comments.keySet()) {
            String name = String.valueOf(key);
            if (name.endsWith(".src")) {
                ids.add(name.substring(0, name.length() - ".src".length()));
            }
        }
        for (String id : ids) {
            String source = comments.getProperty(id + ".src");
            String russian = comments.getProperty(id + ".ru");
            if (source != null && russian != null) {
                COMMENTS_RU.put(source.trim(), russian.trim());
            }
        }
    }

    private static Properties loadJar(String file) {
        Properties empty = new Properties();
        InputStream stream = HaswellCoreLang.class.getResourceAsStream(RESOURCE_DIR + file);
        if (stream == null) {
            return empty;
        }
        try {
            Properties parsed = new Properties();
            parsed.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return parsed;
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[HaswellCore] Could not read bundled localization catalog '" + file + "': " + e.getMessage());
        } finally {
            closeQuietly(stream);
        }
        return empty;
    }

    private static Properties loadExternal(File dir, String file) {
        Properties empty = new Properties();
        File candidate = new File(dir, file);
        if (!candidate.isFile()) {
            return empty;
        }
        InputStream stream = null;
        try {
            stream = new java.io.FileInputStream(candidate);
            Properties parsed = new Properties();
            parsed.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return parsed;
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[HaswellCore] Could not read external localization catalog '" + candidate + "': " + e.getMessage());
        } finally {
            closeQuietly(stream);
        }
        return empty;
    }

    private static void closeQuietly(InputStream stream) {
        try {
            if (stream != null) {
                stream.close();
            }
        } catch (IOException ignored) {
        }
    }
}
