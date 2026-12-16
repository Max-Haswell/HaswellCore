package io.github.haswellcore;

import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.MessageFactory;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
/**
 * Backport and simplify log4j2-jul
 */
public class JulLogManager extends LogManager {
    private static final JulMessageFormatter JUL_MESSAGE_FORMATTER = new JulMessageFormatter();

    private static final class JulMessageFormatter extends java.util.logging.SimpleFormatter {
        private String formatRecordMessage(LogRecord record) {
            return super.formatMessage(record);
        }
    }

    /**
     * Formats a JUL message with JUL's {@code MessageFormat} placeholders and resource bundle,
     * before it is handed to Log4j2. Log4j2's {@code {}} parameter syntax is not compatible with
     * JUL's {@code {0}} syntax; passing the raw parameters to a Log4j message factory silently
     * loses the values for ordinary Bukkit/JUL log records.
     */
    public static String formatJulMessage(LogRecord record) {
        if (record == null || record.getMessage() == null) {
            return "";
        }
        try {
            return JUL_MESSAGE_FORMATTER.formatRecordMessage(record);
        } catch (RuntimeException malformedMessage) {
            return record.getMessage();
        }
    }

    @Override
    public boolean addLogger(Logger logger) {
        return false;
    }

    @Override
    public Logger getLogger(String name) {
        try {
            return new JulToLog4jLogger(name);
        } catch (Throwable e) {
            return new JulNoopLogger(name);
        }
    }

    /**
     * JUL level to log4j2 level mapping, shared by the per-logger bridge
     * ({@link JulToLog4jLogger}) and the root-handler fallback
     * ({@link JulToLog4jHandler}).
     */
    public static org.apache.logging.log4j.Level convertLevel(Level level) {
        if(level == Level.ALL) {
            return org.apache.logging.log4j.Level.ALL;
        }
        if(level == Level.FINEST || level == Level.FINER) {
            return org.apache.logging.log4j.Level.TRACE;
        }
        if(level == Level.FINE) {
            return org.apache.logging.log4j.Level.DEBUG;
        }
        if(level == Level.INFO) {
            return org.apache.logging.log4j.Level.INFO;
        }
        if(level == Level.WARNING) {
            return org.apache.logging.log4j.Level.WARN;
        }
        if(level == Level.SEVERE) {
            return org.apache.logging.log4j.Level.ERROR;
        }
        return org.apache.logging.log4j.Level.TRACE;
    }

    /**
     * JUL-to-log4j2 bridge fallback, shared by two callers that race the same problem.
     *
     * <p>{@code java.util.logging.manager} is only honored while {@link LogManager} has not been
     * initialized yet. Whichever code first touches JUL wins: if a wrapper (GravitLauncher's
     * ServerWrapper) or our own SLF4J binding initializes JUL before {@code relaunchMain} sets
     * the property, the default logistics are already in place and the property arrives too late.
     * The default root {@link java.util.logging.ConsoleHandler} then prints every record in
     * {@link java.util.logging.SimpleFormatter}'s raw two-line, locale-dependent form
     * ("дек 04, 2026 3:14:04 PM io.github.haswellcore.bootstrap.slf4j.HaswellCoreLogger log" +
     * "INFO: ...") on stderr, interleaving badly with the one-line {@code [HH:mm:ss] [LEVEL]}
     * console.</p>
     *
     * <p>This replaces that default handler - and only that handler, so a wrapper's own root
     * handlers are never silenced. Loggers created before the swap keep working: JUL walks the
     * parent chain and reads the root's handler list at publish time. Idempotent and never throws -
     * console cosmetics must not break the boot.</p>
     *
     * <p>Two routes, decided by whether log4j2 is loadable <em>right now</em>. When log4j2 is on
     * the classpath (relaunchMain: after the libraries are set up) every record is forwarded to
     * log4j2 - the one console format, and logs/latest.log as well. When it is not (the very first
     * slf4j call from ServerWrapper, before any library is attached) the handler cannot be built
     * without a class-load failure, so a log4j2-free {@link JulFallbackHandler} prints the record
     * directly in the same {@code [HH:mm:ss] [LEVEL] message} console format instead. The
     * availability is probed <em>before</em> the console handler is stripped, so a line is never
     * dropped. relaunchMain runs this again once log4j2 is loadable and upgrades the fallback -
     * removing the {@link JulFallbackHandler} first, so its records are not printed twice (once on
     * stdout by the fallback and once through log4j2).</p>
     */
    public static void ensureBridgeInstalled() {
        try {
            LogManager active = LogManager.getLogManager();
            if (active instanceof JulLogManager) {
                return; // the property won - every JUL logger already forwards to log4j2
            }
            Logger root = Logger.getLogger("");
            boolean fallbackInstalled = false;
            for (Handler handler : root.getHandlers()) {
                if (handler instanceof JulToLog4jHandler) {
                    return; // the full bridge is already in place - nothing left to do
                }
                if (handler instanceof JulFallbackHandler) {
                    fallbackInstalled = true; // a log4j2-free console bridge - upgrade it once log4j2 loads
                }
            }
            boolean log4jReady = log4jAvailable();
            if (fallbackInstalled && !log4jReady) {
                return; // a console fallback is already installed and log4j2 is still unavailable - nothing to upgrade to
            }
            // Build the bridge FIRST: JulFallbackHandler has no log4j2 dependency and
            // JulToLog4jHandler is only built when log4jReady, so construction cannot fail and
            // strip the console. Should it somehow throw, the default handlers are still attached
            // and no record is dropped.
            Handler bridge = log4jReady ? new JulToLog4jHandler() : new JulFallbackHandler();
            int replaced = replaceDefaultConsoleHandlers(root);
            if (replaced == 0 && !fallbackInstalled) {
                return; // nothing to replace and no fallback to upgrade - the wrapper owns its root
            }
            if (fallbackInstalled) {
                // Upgrading off the log4j2-free fallback: remove it first, otherwise its records
                // would be printed twice - once by the fallback on stdout and once by log4j2.
                for (Handler handler : root.getHandlers()) {
                    if (handler instanceof JulFallbackHandler) {
                        root.removeHandler(handler);
                        try {
                            handler.close();
                        } catch (Throwable alreadyClosed) {
                            // nothing to clean up
                        }
                    }
                }
            }
            root.addHandler(bridge);
        } catch (Throwable fallbackFailed) {
            // The raw lines stay raw; the server must still boot.
        }
    }

    /**
     * Swaps JUL's default console handlers for nothing, returning how many were replaced. Only the
     * JDK-installed console handlers (null or {@link java.util.logging.SimpleFormatter} formatter)
     * are removed, so anything a wrapper installed itself stays and its logging keeps working.
     */
    private static int replaceDefaultConsoleHandlers(Logger root) {
        Handler[] handlers = root.getHandlers();
        int replaced = 0;
        for (Handler handler : handlers) {
            if (handler instanceof java.util.logging.ConsoleHandler
                    && (handler.getFormatter() == null
                        || handler.getFormatter() instanceof java.util.logging.SimpleFormatter)) {
                root.removeHandler(handler);
                try {
                    handler.close();
                } catch (Throwable alreadyClosed) {
                    // nothing to clean up
                }
                replaced++;
            }
        }
        return replaced;
    }

    /** True when log4j2 is on the classpath and a logger can actually be built from it. */
    private static boolean log4jAvailable() {
        try {
            return org.apache.logging.log4j.LogManager.getLogger("io.github.haswellcore.jul") != null;
        } catch (Throwable log4jMissing) {
            return false;
        }
    }

    /**
     * Console-format level for a JUL record when log4j2 is unavailable, so the fallback handler
     * prints the same {@code [HH:mm:ss] [LEVEL]} prefix as the log4j2 console appender does.
     */
    private static String levelName(Level level) {
        if (level == Level.ALL || level == Level.FINEST || level == Level.FINER) {
            return "TRACE";
        }
        if (level == Level.FINE) {
            return "DEBUG";
        }
        if (level == Level.INFO) {
            return "INFO";
        }
        if (level == Level.WARNING) {
            return "WARN";
        }
        if (level == Level.SEVERE) {
            return "ERROR";
        }
        return "TRACE";
    }

    /**
     * Renders a JUL record as a single console line: {@code [HH:mm:ss] [LEVEL] message thrown}.
     * Shared by the fallback handler and {@link JulToLog4jHandler}'s own log4j2-unavailable path so
     * the two can never drift apart.
     */
    public static String formatConsoleLine(LogRecord record) {
        StringBuilder line = new StringBuilder()
                .append('[').append(new SimpleDateFormat("HH:mm:ss").format(new Date(record.getMillis()))).append("] ")
                .append('[').append(levelName(record.getLevel())).append("] ");
        line.append(formatJulMessage(record));
        if (record.getThrown() != null) {
            line.append(' ').append(record.getThrown());
        }
        return line.toString();
    }

    /**
     * JUL handler that prints records directly to stdout in the console format, with no log4j2
     * dependency at all - safe to construct at binding-init time, before any library is attached.
     * relaunchMain swaps in {@link JulToLog4jHandler} once log4j2 is loadable so records also reach
     * logs/latest.log.
     */
    public static final class JulFallbackHandler extends java.util.logging.Handler {

        @Override
        public void publish(LogRecord record) {
            try {
                System.out.println(formatConsoleLine(record));
            } catch (Throwable consoleUnavailable) {
                // nothing left to try
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    public static class JulNoopLogger extends Logger {

        protected JulNoopLogger(String name) {
            super(name, null);
        }
    }

    public static class JulToLog4jLogger extends Logger {
        private final org.apache.logging.log4j.Logger logger;

        public JulToLog4jLogger(String name) {
            super(name, null);
            this.logger = org.apache.logging.log4j.LogManager.getLogger(name);
        }

        @Override
        public void log(LogRecord record) {
            if (!isLoggable(record.getLevel())) {
                return;
            }
            final org.apache.logging.log4j.Level level = convertLevel(record.getLevel());
            final MessageFactory messageFactory = logger.getMessageFactory();
            final Message message = messageFactory.newMessage(formatJulMessage(record));
            final Throwable thrown = record.getThrown();
            logger.log(level, null, message, thrown);
        }

        @Override
        public boolean isLoggable(Level level) {
            return logger.isEnabled(convertLevel(level));
        }

        @Override
        public String getName() {
            return super.getName();
        }

        @Override
        public Level getLevel() {
            return super.getLevel();
        }

        @Override
        public void setLevel(Level newLevel) throws SecurityException {
            super.setLevel(newLevel);
        }

        @Override
        public void setParent(final Logger parent) {
            logger.warn("Logger.setParent() not supported by jul-to-log4j LogManager. Logs may be broken");
        }

        @Override
        public Logger getParent() {
            final org.apache.logging.log4j.core.Logger parent = ((org.apache.logging.log4j.core.Logger)logger).getParent();
            return parent == null ? null : Logger.getLogger(parent.getName());
        }

        @Override
        public void log(final Level level, final String msg) {
            logger.log(convertLevel(level), msg);
        }

        @Override
        public void log(final Level level, final String msg, final Object param1) {
            if (!isLoggable(level)) {
                return;
            }
            final LogRecord record = new LogRecord(level, msg);
            record.setParameters(new Object[] { param1 });
            logger.log(convertLevel(level), formatJulMessage(record));
        }

        @Override
        public void log(final Level level, final String msg, final Object[] params) {
            if (!isLoggable(level)) {
                return;
            }
            final LogRecord record = new LogRecord(level, msg);
            record.setParameters(params);
            logger.log(convertLevel(level), formatJulMessage(record));
        }

        @Override
        public void log(final Level level, final String msg, final Throwable thrown) {
            logger.log(convertLevel(level), msg, thrown);
        }

        @Override
        public void logp(final Level level, final String sourceClass, final String sourceMethod, final String msg) {
            log(level, msg);
        }

        @Override
        public void logp(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String msg,
                final Object param1) {
            log(level, msg, param1);
        }

        @Override
        public void logp(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String msg,
                final Object[] params) {
            log(level, msg, params);
        }

        @Override
        public void logp(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String msg,
                final Throwable thrown) {
            log(level, msg, thrown);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg) {
            super.logrb(level, sourceClass, sourceMethod, bundleName, msg);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg,
                final Object param1) {
            super.logrb(level, sourceClass, sourceMethod, bundleName, msg, param1);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg,
                final Object[] params) {
            super.logrb(level, sourceClass, sourceMethod, bundleName, msg, params);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg,
                final Throwable thrown) {
            super.logrb(level, sourceClass, sourceMethod, bundleName, msg, thrown);
        }

        @Override
        public void throwing(final String sourceClass, final String sourceMethod, final Throwable thrown) {
            logger.throwing(thrown);
        }

        @Override
        public void severe(final String msg) {
            logger.log(org.apache.logging.log4j.Level.ERROR, null, msg);
        }

        @Override
        public void warning(final String msg) {
            logger.log(org.apache.logging.log4j.Level.WARN, null, msg);
        }

        @Override
        public void info(final String msg) {
            logger.log(org.apache.logging.log4j.Level.INFO, null, msg);
        }

        @Override
        public void config(final String msg) {
            logger.log(org.apache.logging.log4j.Level.INFO, null, msg);
        }

        @Override
        public void fine(final String msg) {
            logger.log(org.apache.logging.log4j.Level.DEBUG, null, msg);
        }

        @Override
        public void finer(final String msg) {
            logger.log(org.apache.logging.log4j.Level.TRACE, null, msg);
        }

        @Override
        public void finest(final String msg) {
            logger.log(org.apache.logging.log4j.Level.TRACE, null, msg);
        }
    }

    /**
     * Fallback for wrappers that initialize java.util.logging before this jar gets a chance to
     * set {@code java.util.logging.manager} - GravitLauncher's ServerWrapper does exactly that,
     * so the property-based bridge never activates and the default logistics keeps printing
     * through the root ConsoleHandler: SimpleFormatter's two-line, locale-dependent records
     * ("дек 03, 2026 8:30:43 PM org.bukkit.Bukkit setServer" + "INFO: ...") on stderr, which
     * interleave badly with the [HH:mm:ss] [LEVEL] console. The bootstrap
     * (HaswellCoreServerMainHook#ensureJulBridgeFallback) attaches this handler to the root
     * logger in that case; every record is forwarded to log4j2 - the same sink the bridge uses -
     * so the line comes out in the one console format and also lands in logs/latest.log.
     */
    public static final class JulToLog4jHandler extends java.util.logging.Handler {

        @Override
        public void publish(LogRecord record) {
            try {
                String name = record.getLoggerName();
                if (name == null || name.isEmpty()) {
                    // root-logger records (WorldGuard logs through Logger.getGlobal()) keep a
                    // readable name instead of the empty log4j2 root
                    name = "Minecraft";
                }
                org.apache.logging.log4j.Logger target = org.apache.logging.log4j.LogManager.getLogger(name);
                MessageFactory messageFactory = target.getMessageFactory();
                Message message = messageFactory.newMessage(formatJulMessage(record));
                target.log(convertLevel(record.getLevel()), null, message, record.getThrown());
            } catch (Throwable log4jUnavailable) {
                // log4j2 cannot take the record (not loadable yet) - print it directly in the
                // console format so it is neither dropped nor shown in the raw JUL two-line form
                try {
                    System.out.println(formatConsoleLine(record));
                } catch (Throwable consoleUnavailable) {
                    // nothing left to try
                }
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}
