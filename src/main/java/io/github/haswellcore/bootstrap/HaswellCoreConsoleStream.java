package io.github.haswellcore.bootstrap;

import io.github.haswellcore.util.HaswellCoreLang;

import java.io.PrintStream;
import java.nio.charset.Charset;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@link PrintStream} that translates completed console lines through
 * {@link HaswellCoreLang} before they reach the real stream.
 *
 * <p>Installed by the bootstrap before log4j2 configures its console appenders, so
 * every log line (FML, Forge, Bukkit, HaswellCore bootstrap) flows through it. Bytes are
 * buffered until a newline, decoded with the stream's own charset, given a timestamp and
 * severity when either is missing, translated, converted from Minecraft section-sign
 * formatting to ANSI, and re-encoded - which keeps the console code page handling of Java 8
 * intact. Existing timestamped levels are preserved; unheaded stdout/stderr default to INFO/ERROR
 * respectively. Exception headlines are normalized but native stack-frame lines are kept intact.
 * File logs keep the originals.</p>
 */
public class HaswellCoreConsoleStream extends PrintStream {

    private static final DateTimeFormatter RAW_HASWELLCORE_TIMESTAMP =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private static final String ANSI_ESCAPE = "\u001B\\[[0-9;]*[A-Za-z]";
    private static final String ANSI_WHITE_FOREGROUND = "\u001B[97m";
    private static final Pattern ANSI_RESET = Pattern.compile("\u001B\\[(?:[0-9]+;)*0m");
    private static final Pattern ANSI_GRAY_FOREGROUND = Pattern.compile(
        "\u001B\\[([0-9;]*)(?:37|39|90)m");
    private static final Pattern NATIVE_STACK_TRACE_LINE = Pattern.compile(
        "^(?:[ \\t]*(?:at\\s+.*|Caused by:.*|Suppressed:.*|\\.\\.\\.\\s+\\d+\\s+more))$");
    private static final Pattern EXISTING_CONSOLE_TIMESTAMP = Pattern.compile(
        "^(?:" + ANSI_ESCAPE + ")*\\[\\d{2}:\\d{2}:\\d{2}\\](?:" + ANSI_ESCAPE + ")*");
    private static final Pattern DUPLICATE_HASWELLCORE_TIMESTAMPS = Pattern.compile(
        "^((?:" + ANSI_ESCAPE + ")*\\[\\d{2}:\\d{2}:\\d{2}\\](?:" + ANSI_ESCAPE + ")*) "
            + "(?:\\[\\d{2}:\\d{2}:\\d{2}\\](?:" + ANSI_ESCAPE + ")* )+"
            + "(?=(?:" + ANSI_ESCAPE + ")*\\[(?:" + ANSI_ESCAPE + ")*HaswellCore)");
    private static final String LEVEL_NAMES =
        "TRACE|DEBUG|INFO|WARN|WARNING|ERROR|FATAL|ПРЕДУПРЕЖДЕНИЕ|ОШИБКА";
    private static final int LEVEL_PATTERN_FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern RAW_LEVEL_PREFIX = Pattern.compile(
        "^\\[(?:" + ANSI_ESCAPE + ")*(" + LEVEL_NAMES + ")(?:" + ANSI_ESCAPE + ")*\\](\\s+|$)",
        LEVEL_PATTERN_FLAGS);
    private static final Pattern RAW_LEGACY_LEVEL_PREFIX = Pattern.compile(
        "^\\[[^\\]]+/(?:" + ANSI_ESCAPE + ")*(" + LEVEL_NAMES + ")(?:" + ANSI_ESCAPE + ")*\\](?:\\s+|$)",
        LEVEL_PATTERN_FLAGS);
    private static final Pattern TIMESTAMPED_LEGACY_LEVEL_PREFIX = Pattern.compile(
        "^\\s+\\[[^\\]]+/(?:" + ANSI_ESCAPE + ")*(" + LEVEL_NAMES + ")(?:" + ANSI_ESCAPE + ")*\\]",
        LEVEL_PATTERN_FLAGS);
    private static final Pattern LEGACY_LOGGER_NAME = Pattern.compile("^\\[[^\\]]+\\]:\\s*");
    private static final Pattern THROWABLE_HEADER = Pattern.compile(
        "^(?:Exception in thread \".*\"|(?:[A-Za-z_$][A-Za-z0-9_$]*\\.)*[A-Za-z_$][A-Za-z0-9_$]*(?:Exception|Error|Throwable))(?:[: ].*)?$");
    private static final Pattern STACK_TRACE_CONTINUATION = Pattern.compile(
        "^(?:at\\s+.*|Caused by:.*|Suppressed:.*|\\.\\.\\.\\s+\\d+\\s+more)$");

    // Grows on demand: a line must never be split mid-way, because the downstream ANSI
    // parser (jansi) loses its state machine on a partial escape sequence and log4j2 then
    // reports "An exception occurred processing Appender" for every long line (stack
    // traces of a few dozen frames are tens of kilobytes).
    private byte[] pending = new byte[8192];
    private int pendingLength = 0;
    private final Charset charset;
    private final String rawDefaultLevel;
    private String lastConsoleLevel;
    private String activeStackTraceLevel;

    public HaswellCoreConsoleStream(PrintStream base, String encodingProperty) {
        this(base, encodingProperty, "INFO");
    }

    public HaswellCoreConsoleStream(PrintStream base, String encodingProperty, String rawDefaultLevel) {
        // No-encoding PrintStream: bytes pass through untouched, which is exactly what a
        // translating wrapper wants - the charset field below drives our own decode/encode
        // of whole lines. (PrintStream(OutputStream, boolean, String) throws the checked
        // UnsupportedEncodingException, and the Charset overload only exists on Java 10+,
        // while this class is loaded by the Java 8 bootstrap.)
        super(base, true);
        this.charset = Charset.forName(resolveCharset(encodingProperty));
        this.rawDefaultLevel = rawDefaultLevel;
    }

    /**
     * Installs the translating streams, or reattaches them if a launcher replaced stdout/stderr
     * after bootstrap. Safe to call at multiple startup boundaries; an already wrapped stream is
     * never wrapped a second time.
     */
    public static synchronized void install() {
        try {
            if (!(System.out instanceof HaswellCoreConsoleStream)) {
                System.setOut(new HaswellCoreConsoleStream(System.out, "sun.stdout.encoding", "INFO"));
            }
            if (!(System.err instanceof HaswellCoreConsoleStream)) {
                System.setErr(new HaswellCoreConsoleStream(System.err, "sun.stderr.encoding", "ERROR"));
            }
        } catch (Throwable t) {
            System.err.println("[HaswellCore] Console localization disabled: " + t);
        }
    }

    private static String resolveCharset(String property) {
        String name = System.getProperty(property);
        if (name == null || name.trim().isEmpty()) {
            name = System.getProperty("file.encoding", "UTF-8");
        }
        try {
            Charset.forName(name);
            return name;
        } catch (Exception e) {
            return "UTF-8";
        }
    }

    @Override
    public synchronized void write(int b) {
        if (pendingLength == pending.length) {
            byte[] grown = new byte[pending.length * 2];
            System.arraycopy(pending, 0, grown, 0, pendingLength);
            pending = grown;
        }
        pending[pendingLength++] = (byte) b;
        if ((b & 0xff) == '\n') {
            flushPending();
        }
    }

    @Override
    public synchronized void write(byte[] buf, int off, int len) {
        if (buf == null) {
            throw new NullPointerException("buf");
        }
        if (off < 0 || len < 0 || off > buf.length - len) {
            throw new IndexOutOfBoundsException();
        }
        int end = off + len;
        for (int i = off; i < end; i++) {
            write(buf[i] & 0xff);
        }
    }

    @Override
    public synchronized void flush() {
        if (pendingLength > 0 && !shouldBufferIncompleteStructuredLine()) {
            flushPending();
        }
        // A flush boundary is not always a record boundary. Log4j/Jansi and launcher
        // PrintStreams can flush between chunks of a timestamped/ANSI-formatted line. Keep
        // those prefix-starting lines buffered until their newline so each fragment does not
        // acquire its own timestamp and severity. Ordinary unheaded partial output keeps the
        // historic flush behavior, and a final unterminated line is still emitted by close().
        super.flush();
    }

    @Override
    public synchronized void close() {
        // There can be no more bytes after close, so treat any final fragment as complete.
        flushPending();
        super.flush();
    }

    private boolean shouldBufferIncompleteStructuredLine() {
        String text = new String(pending, 0, pendingLength, charset);
        int first = 0;
        while (first < text.length() && Character.isWhitespace(text.charAt(first))) {
            first++;
        }
        if (first == text.length()) {
            return false;
        }
        char initial = text.charAt(first);
        return initial == '[' || initial == 27;
    }

    /**
     * Upper bound for a single write to the base stream. ANSI consumers such as
     * jansi's {@code AnsiOutputStream} keep a state machine in a fixed-size internal
     * buffer and mis-parse (or throw {@code NumberFormatException} on) oversized
     * buffers; writing in small chunks keeps their parsing intact. The base stream is
     * usually ServerWrapper's ANSI-wrapped console, and log4j2's {@code FmlSysOut}
     * appender routes whole stack traces through here in one call.
     */
    private static final int BASE_WRITE_CHUNK = 4096;

    private String addHeaderToRawConsoleLine(String line) {
        if (line.trim().isEmpty()) {
            return line;
        }

        if (isStackTraceContinuation(line)) {
            // Keep Java's native "at ..." / "Caused by:" lines intact so terminals and
            // log viewers can still recognize and link stack frames. Only the exception
            // headline is a log record and needs the timestamp/severity prefix.
            return line;
        }

        String stackTraceMessage = messageAfterConsoleLevel(line).trim();
        String stackTraceLevel = THROWABLE_HEADER.matcher(stackTraceMessage).matches()
            ? activeStackTraceLevel : null;
        String defaultLevel = stackTraceLevel == null ? rawDefaultLevel : stackTraceLevel;

        Matcher timestamp = EXISTING_CONSOLE_TIMESTAMP.matcher(line);
        if (timestamp.lookingAt()) {
            String remainder = line.substring(timestamp.end());
            if (hasExplicitLevelAfterTimestamp(remainder)) {
                String normalized = colorTimestampedShortLevel(timestamp.group(), remainder);
                return normalized == null ? line : normalized;
            }
            String message = remainder.replaceFirst("^\\s+", "");
            return timestamp.group() + " " + formatConsoleLevel(defaultLevel) + " " + message;
        }

        Matcher explicitLevel = RAW_LEVEL_PREFIX.matcher(line);
        if (explicitLevel.lookingAt()) {
            String level = canonicalConsoleLevel(explicitLevel.group(1));
            String message = line.substring(explicitLevel.end());
            return timestampConsoleLine(level, message);
        }

        // Preserve legacy [thread/LEVEL] records rather than adding a second level token.
        Matcher legacyLevel = RAW_LEGACY_LEVEL_PREFIX.matcher(line);
        if (legacyLevel.lookingAt()) {
            return "[" + RAW_HASWELLCORE_TIMESTAMP.format(LocalTime.now()) + "] " + line;
        }

        // Console output without a logger header is still useful context. Use the stream's
        // known destination as a conservative fallback; do not infer severity from its text.
        return timestampConsoleLine(defaultLevel, line);
    }

    private static boolean hasExplicitLevelAfterTimestamp(String remainder) {
        Matcher shortLevel = RAW_LEVEL_PREFIX.matcher(remainder.trim());
        return shortLevel.lookingAt() || TIMESTAMPED_LEGACY_LEVEL_PREFIX.matcher(remainder).lookingAt();
    }

    private static String colorTimestampedShortLevel(String timestamp, String remainder) {
        int leadingWhitespace = 0;
        while (leadingWhitespace < remainder.length()
                && Character.isWhitespace(remainder.charAt(leadingWhitespace))) {
            leadingWhitespace++;
        }
        String prefixed = remainder.substring(leadingWhitespace);
        Matcher level = RAW_LEVEL_PREFIX.matcher(prefixed);
        if (!level.lookingAt()) {
            // Legacy [thread/LEVEL] headers have their own layout and are left intact.
            return null;
        }
        return timestamp + remainder.substring(0, leadingWhitespace)
            + "[" + colorConsoleLevel(level.group(1)) + "]"
            + level.group(2) + prefixed.substring(level.end());
    }

    private static String timestampConsoleLine(String level, String message) {
        return "[" + RAW_HASWELLCORE_TIMESTAMP.format(LocalTime.now()) + "] ["
            + colorConsoleLevel(canonicalConsoleLevel(level)) + "] " + message;
    }

    private static String formatConsoleLevel(String level) {
        return "[" + colorConsoleLevel(canonicalConsoleLevel(level)) + "]";
    }

    private boolean isStackTraceContinuation(String line) {
        String explicitLevel = extractConsoleLevel(line);
        if (explicitLevel != null) {
            String message = messageAfterConsoleLevel(line);
            activeStackTraceLevel = THROWABLE_HEADER.matcher(message.trim()).matches()
                ? explicitLevel : null;
            return false;
        }

        String content = messageAfterConsoleLevel(line).trim();
        if (THROWABLE_HEADER.matcher(content).matches()) {
            activeStackTraceLevel = lastConsoleLevel == null
                ? canonicalConsoleLevel(rawDefaultLevel) : lastConsoleLevel;
            return false;
        }
        if (STACK_TRACE_CONTINUATION.matcher(content).matches()) {
            return true;
        }
        activeStackTraceLevel = null;
        return false;
    }

    private static String messageAfterConsoleLevel(String line) {
        Matcher timestamp = EXISTING_CONSOLE_TIMESTAMP.matcher(line);
        if (timestamp.lookingAt()) {
            line = line.substring(timestamp.end()).replaceFirst("^\\s+", "");
        }
        Matcher shortLevel = RAW_LEVEL_PREFIX.matcher(line);
        if (shortLevel.lookingAt()) {
            line = line.substring(shortLevel.end());
        } else {
            Matcher legacyLevel = RAW_LEGACY_LEVEL_PREFIX.matcher(line);
            if (legacyLevel.lookingAt()) {
                line = line.substring(legacyLevel.end());
            }
        }
        Matcher loggerName = LEGACY_LOGGER_NAME.matcher(line);
        return loggerName.lookingAt() ? line.substring(loggerName.end()) : line;
    }

    private void updateLastConsoleLevel(String line) {
        String level = extractConsoleLevel(line);
        if (level != null) {
            lastConsoleLevel = level;
        }
    }

    private static String extractConsoleLevel(String line) {
        Matcher timestamp = EXISTING_CONSOLE_TIMESTAMP.matcher(line);
        if (timestamp.lookingAt()) {
            String remainder = line.substring(timestamp.end());
            Matcher shortLevel = RAW_LEVEL_PREFIX.matcher(remainder.trim());
            if (shortLevel.lookingAt()) {
                return canonicalConsoleLevel(shortLevel.group(1));
            }
            Matcher legacyLevel = TIMESTAMPED_LEGACY_LEVEL_PREFIX.matcher(remainder);
            if (legacyLevel.lookingAt()) {
                return canonicalConsoleLevel(legacyLevel.group(1));
            }
            return null;
        }
        Matcher shortLevel = RAW_LEVEL_PREFIX.matcher(line);
        if (shortLevel.lookingAt()) {
            return canonicalConsoleLevel(shortLevel.group(1));
        }
        Matcher legacyLevel = RAW_LEGACY_LEVEL_PREFIX.matcher(line);
        return legacyLevel.lookingAt() ? canonicalConsoleLevel(legacyLevel.group(1)) : null;
    }

    private static String canonicalConsoleLevel(String level) {
        String normalized = level.toUpperCase(Locale.ROOT);
        if ("WARNING".equals(normalized) || "ПРЕДУПРЕЖДЕНИЕ".equals(normalized)) {
            return "WARN";
        }
        if ("ОШИБКА".equals(normalized)) {
            return "ERROR";
        }
        return normalized;
    }

    private static String collapseDuplicateHaswellCoreTimestamps(String line) {
        return DUPLICATE_HASWELLCORE_TIMESTAMPS.matcher(line).replaceFirst("$1 ");
    }

    private static String colorConsoleLevel(String level) {
        String normalized = canonicalConsoleLevel(level);
        String color;
        if ("WARN".equals(normalized)) {
            color = "33";
        } else if ("ERROR".equals(normalized) || "FATAL".equals(normalized)) {
            color = "1;31";
        } else if ("DEBUG".equals(normalized)) {
            color = "1;36";
        } else if ("TRACE".equals(normalized)) {
            color = "1;37";
        } else {
            color = "1;32";
        }
        // Keep the displayed token while selecting its color from the canonical severity.
        // A plain (non-bold) yellow keeps warnings yellow instead of light yellow; white is
        // restored after each level so the timestamp and message body stay bright white.
        return "\u001B[39m\u001B[" + color + "m" + level + ANSI_WHITE_FOREGROUND;
    }

    private static String whiteConsoleGrayText(String line) {
        if (NATIVE_STACK_TRACE_LINE.matcher(line).matches() || line.trim().isEmpty()) {
            return line;
        }
        String white = ANSI_RESET.matcher(line).replaceAll(Matcher.quoteReplacement("\u001B[0;97m"));
        Matcher grayForeground = ANSI_GRAY_FOREGROUND.matcher(white);
        StringBuffer normalized = new StringBuffer(white.length() + 8);
        while (grayForeground.find()) {
            grayForeground.appendReplacement(normalized, Matcher.quoteReplacement(
                ANSI_WHITE_FOREGROUND.substring(0, 2) + grayForeground.group(1) + "97m"));
        }
        grayForeground.appendTail(normalized);
        String result = normalized.toString();
        return result.startsWith(ANSI_WHITE_FOREGROUND) ? result : ANSI_WHITE_FOREGROUND + result;
    }

    private void flushPending() {
        if (pendingLength == 0) {
            return;
        }
        String text;
        try {
            text = new String(pending, 0, pendingLength, charset);
        } catch (Throwable t) {
            text = null;
        }
        pendingLength = 0;
        if (text == null) {
            return;
        }
        // Known-benign upstream noise (Hodgepodge's Bukkit probe banner, the UniMixins
        // doInit() false ERROR) is dropped here, console-only: the log4j2 file appenders
        // write every line to logs/latest.log regardless. See ConsoleNoiseFilter.
        if (ConsoleNoiseFilter.isSuppressed(text)) {
            return;
        }
        String terminator = "";
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
            terminator = "\n";
            if (text.endsWith("\r")) {
                text = text.substring(0, text.length() - 1);
                terminator = "\r\n";
            }
        }
        // Collapse duplicate launcher timestamps before adding a missing severity token.
        text = collapseDuplicateHaswellCoreTimestamps(text);
        text = addHeaderToRawConsoleLine(text);
        String translated;
        try {
            translated = HaswellCoreLang.translateConsoleLine(text);
        } catch (Throwable t) {
            translated = text;
        }
        try {
            translated = HaswellCoreLang.renderMinecraftFormattingCodes(translated);
            translated = whiteConsoleGrayText(translated);
            // Preserve the one-timestamp header even if an outer console route repeats it
            // after translation; ANSI formatting may already surround the HaswellCore name.
            translated = collapseDuplicateHaswellCoreTimestamps(translated);
            updateLastConsoleLevel(translated);
            byte[] bytes = (translated + terminator).getBytes(charset);
            for (int off = 0; off < bytes.length; off += BASE_WRITE_CHUNK) {
                int len = Math.min(BASE_WRITE_CHUNK, bytes.length - off);
                super.write(bytes, off, len);
            }
            super.flush();
        } catch (Throwable t) {
            // The base stream may be an ANSI wrapper or an appender that throws on
            // malformed content. Losing a console line must never kill the game or the
            // logging thread, so the write is best-effort.
        }
    }
}
