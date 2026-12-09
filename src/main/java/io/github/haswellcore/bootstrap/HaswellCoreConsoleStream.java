package io.github.haswellcore.bootstrap;

import io.github.haswellcore.util.HaswellCoreLang;

import java.io.PrintStream;
import java.nio.charset.Charset;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * {@link PrintStream} that translates completed console lines through
 * {@link HaswellCoreLang} before they reach the real stream.
 *
 * <p>Installed by the bootstrap before log4j2 configures its console appenders, so
 * every log line (FML, Forge, Bukkit, HaswellCore bootstrap) flows through it. Bytes are
 * buffered until a newline, decoded with the stream's own charset, translated, converted
 * from Minecraft section-sign formatting to ANSI, and re-encoded - which keeps the console
 * code page handling of Java 8 intact. Unknown text passes through unchanged; raw HaswellCore
 * bootstrap lines get a timestamp/level header in Russian mode, and recognized formatting codes
 * are rendered for the terminal (the file appenders keep the originals).</p>
 */
public class HaswellCoreConsoleStream extends PrintStream {

    private static final DateTimeFormatter RAW_HASWELLCORE_TIMESTAMP =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);

    // Grows on demand: a line must never be split mid-way, because the downstream ANSI
    // parser (jansi) loses its state machine on a partial escape sequence and log4j2 then
    // reports "An exception occurred processing Appender" for every long line (stack
    // traces of a few dozen frames are tens of kilobytes).
    private byte[] pending = new byte[8192];
    private int pendingLength = 0;
    private final Charset charset;
    private final String rawHaswellCoreLevel;

    public HaswellCoreConsoleStream(PrintStream base, String encodingProperty) {
        this(base, encodingProperty, "INFO");
    }

    private HaswellCoreConsoleStream(PrintStream base, String encodingProperty, String rawHaswellCoreLevel) {
        // No-encoding PrintStream: bytes pass through untouched, which is exactly what a
        // translating wrapper wants - the charset field below drives our own decode/encode
        // of whole lines. (PrintStream(OutputStream, boolean, String) throws the checked
        // UnsupportedEncodingException, and the Charset overload only exists on Java 10+,
        // while this class is loaded by the Java 8 bootstrap.)
        super(base, true);
        this.charset = Charset.forName(resolveCharset(encodingProperty));
        this.rawHaswellCoreLevel = rawHaswellCoreLevel;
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
        if (b == '\n') {
            flushPending();
        }
    }

    @Override
    public synchronized void write(byte[] buf, int off, int len) {
        for (int i = off; i < off + len; i++) {
            write(buf[i]);
        }
    }

    @Override
    public synchronized void flush() {
        flushPending();
        super.flush();
    }

    @Override
    public void close() {
        flush();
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

    private String addHeaderToRawHaswellCoreLine(String line) {
        // These early diagnostics use System.out directly, before a Log4j logger exists.
        // Give only HaswellCore's unstructured lines a timestamp/level in Russian mode;
        // leave third-party stdout and the English console untouched.
        if (!"ru".equals(HaswellCoreLang.language()) || !line.startsWith("[HaswellCore]")) {
            return line;
        }
        String timestamp = RAW_HASWELLCORE_TIMESTAMP.format(LocalTime.now());
        return "[" + timestamp + "] [" + rawHaswellCoreLevel + "] " + line;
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
        text = addHeaderToRawHaswellCoreLine(text);
        String translated;
        try {
            translated = HaswellCoreLang.translateConsoleLine(text);
        } catch (Throwable t) {
            translated = text;
        }
        try {
            translated = HaswellCoreLang.renderMinecraftFormattingCodes(translated);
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