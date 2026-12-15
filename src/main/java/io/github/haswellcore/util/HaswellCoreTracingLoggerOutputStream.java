package io.github.haswellcore.util;

import io.github.haswellcore.HaswellCoreConfigs;
import org.apache.logging.log4j.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_7_R4.LoggerOutputStream;
import org.bukkit.craftbukkit.v1_7_R4.command.ColouredConsoleSender;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginLoader;
import org.bukkit.plugin.SimplePluginManager;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.plugin.java.PluginClassLoader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Frankenstein's monster of {@link cpw.mods.fml.common.TracingPrintStream} and {@link LoggerOutputStream}
 */
public class HaswellCoreTracingLoggerOutputStream extends ByteArrayOutputStream {

    private static final int BASE_DEPTH = 11;
    private final String separator = System.getProperty("line.separator");
    private final Logger logger;
    private final Level level;
    private final Marker outMaker;

    public HaswellCoreTracingLoggerOutputStream(Logger logger, Level level) {
        this.logger = logger;
        this.level = level;
        this.outMaker = MarkerManager.getMarker(logger.getName());
    }

    // Note, perhaps this may break when something does not call flush?
    // Print stream should always call flush on new line as long as nobody replace it... again.
    @Override
    public void flush() throws IOException {
        synchronized (this) {
            super.flush();
            String record = this.toString();
            super.reset();

            if ((record.length() > 0) && (!record.equals(separator))) {
                if (HaswellCoreConfigs.configs.haswell_logging_logStdOutCaller) {
                    LogManager.getLogger(getPrefix()).log(level, outMaker, record);
                } else {
                    logger.log(level, outMaker, record);
                }
            }
            ThreadContext.remove("haswellcore-className");
            ThreadContext.remove("haswellcore-methodName");
            ThreadContext.remove("haswellcore-lineNumer");
        }
    }
    

    private String getPrefix() {
        StackTraceElement[] elems = Thread.currentThread().getStackTrace();
        StackTraceElement elem = frameAt(elems, BASE_DEPTH);
        if (elem == null) {
            // Unsupported environment, eh better prevent a crash then?
            return logger.getName();
        }
        if (elem.getClassName().startsWith("kotlin.io.")) {
            StackTraceElement caller = frameAt(elems, BASE_DEPTH + 2);
            if (caller != null) {
                elem = caller; // Kotlin's IoPackage masks origins two frames deeper in the stack.
            }
        } else if (elem.getClassName().equals(ColouredConsoleSender.class.getCanonicalName())) {
            StackTraceElement caller = frameAt(elems, BASE_DEPTH + 1);
            if (caller != null) {
                elem = caller; // Special case for Bukkit plugins using the colored console sender.
            }
            String plugin = figureOutPluginPrefix(elem.getClassName());
            if (plugin != null) {
                ThreadContext.put("haswellcore-className", elem.getClassName());
                ThreadContext.put("haswellcore-methodName", elem.getMethodName());
                ThreadContext.put("haswellcore-lineNumer", Integer.toString(elem.getLineNumber()));
                return plugin;
            }
            // Eh, we can't figure out a plugin calling the console sender, print the class instead
        }
        ThreadContext.put("haswellcore-className", elem.getClassName());
        ThreadContext.put("haswellcore-methodName", elem.getMethodName());
        ThreadContext.put("haswellcore-lineNumer", Integer.toString(elem.getLineNumber()));
        return elem.getClassName();
    }

    /** Return a requested stack frame, or the final available caller for short stacks. */
    private static StackTraceElement frameAt(StackTraceElement[] frames, int index) {
        if (frames == null || frames.length == 0) {
            return null;
        }
        return frames[Math.min(index, frames.length - 1)];
    }

    // This solution looks way too slow, possibly change this in the future?
    private String figureOutPluginPrefix(String clazzName) {
        for (PluginLoader loader : ((SimplePluginManager) Bukkit.getPluginManager()).getLoaders()) {
            if (loader instanceof JavaPluginLoader) {
                JavaPluginLoader jLoader = (JavaPluginLoader) loader;
                Class<?> clazz = jLoader.getClassByName(clazzName);
                if (clazz != null && clazz.getClassLoader() instanceof PluginClassLoader) {
                    Plugin plugin = ((PluginClassLoader) clazz.getClassLoader()).getPlugin();
                    String prefix = plugin.getDescription().getPrefix();
                    return prefix != null ? prefix : plugin.getDescription().getName();
                }
            }
        }
        return null;
    }
}