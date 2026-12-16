/*
 * This file is licensed under the MIT License (MIT).
 *
 * Copyright (c) 2014 Daniel Ennis <http://aikar.co>
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */
package org.spigotmc;

import co.aikar.timings.Timing;
import co.aikar.timings.Timings;
import co.aikar.timings.TimingsManager;
import org.bukkit.Bukkit;
import org.bukkit.plugin.AuthorNagException;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.logging.Level;

/**
 * This is here for legacy purposes incase any plugin used it.
 *
 * If you use this, migrate ASAP as this will be removed in the future!
 *
 * @deprecated
 * @see co.aikar.timings.Timings#of
 */
@Deprecated
public final class CustomTimingsHandler {
    private final Timing handler;
    private static Boolean sunReflectAvailable;
    private static Method getCallerClass;

    /** Initializes the removed JDK-internal caller lookup only on Java 8 and earlier. */
    private static synchronized boolean initializeCallerClassLookup() {
        if (sunReflectAvailable != null) {
            return sunReflectAvailable.booleanValue();
        }

        int major = parseJavaMajorVersion(System.getProperty(
                "java.specification.version", System.getProperty("java.version", "")));
        if (major < 0 || major > 8) {
            sunReflectAvailable = Boolean.FALSE;
            return false;
        }

        try {
            Class<?> reflection = Class.forName("sun.reflect.Reflection");
            getCallerClass = reflection.getMethod("getCallerClass", int.class);
            sunReflectAvailable = Boolean.TRUE;
        } catch (ClassNotFoundException | NoSuchMethodException | SecurityException | LinkageError unavailable) {
            getCallerClass = null;
            sunReflectAvailable = Boolean.FALSE;
        }
        return sunReflectAvailable.booleanValue();
    }

    /** Parses both legacy 1.x and modern feature-version strings, including early-access suffixes. */
    static int parseJavaMajorVersion(String version) {
        if (version == null || version.trim().isEmpty()) {
            return -1;
        }
        String normalized = version.trim();
        if (normalized.startsWith("1.")) {
            normalized = normalized.substring(2);
        }
        int end = 0;
        while (end < normalized.length() && Character.isDigit(normalized.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return -1;
        }
        try {
            return Integer.parseInt(normalized.substring(0, end));
        } catch (NumberFormatException notNumeric) {
            return -1;
        }
    }

    private static Class<?> callingClass() {
        if (!initializeCallerClassLookup() || getCallerClass == null) {
            return null;
        }
        try {
            // The helper adds one frame versus the original constructor call site, so increase
            // the requested depth to keep resolving the plugin that instantiated this handler.
            return (Class<?>) getCallerClass.invoke(null, 3);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    public CustomTimingsHandler(@NotNull String name) {
        Class<?> calling = callingClass();

        Timing timing;

        Plugin plugin = null;
        try {
            plugin = TimingsManager.getPluginByClassloader(calling);
        } catch (Exception ignored) {}

        //new AuthorNagException("Deprecated use of CustomTimingsHandler. Please Switch to Timings.of ASAP").printStackTrace();
        if (plugin != null) {
            timing = Timings.of(plugin, "(Deprecated API) " + name);
        } else {
            try {
                final Method ofSafe = TimingsManager.class.getDeclaredMethod("getHandler", String.class, String.class, Timing.class);
                ofSafe.setAccessible(true);
                timing = (Timing) ofSafe.invoke(null,"Minecraft", "(Deprecated API) " + name, null);
            } catch (Exception e) {
                e.printStackTrace();
                Bukkit.getLogger().log(Level.SEVERE, "This handler could not be registered");
                timing = Timings.NULL_HANDLER;
            }
        }
        handler = timing;
    }

    //#perguiça
    public CustomTimingsHandler(@NotNull String name, CustomTimingsHandler parent) {
        Class<?> calling = callingClass();

        Timing timing;

        Plugin plugin = null;
        try {
            plugin = TimingsManager.getPluginByClassloader(calling);
        } catch (Exception ignored) {}

        //new AuthorNagException("Deprecated use of CustomTimingsHandler. Please Switch to Timings.of ASAP").printStackTrace();
        if (plugin != null) {
            timing = Timings.of(plugin, "(Deprecated API) " + name,parent.handler);
        } else {
            try {
                final Method ofSafe = TimingsManager.class.getDeclaredMethod("getHandler", String.class, String.class, Timing.class);
                ofSafe.setAccessible(true);
                timing = (Timing) ofSafe.invoke(null,"Minecraft", "(Deprecated API) " + name, parent.handler);
            } catch (Exception e) {
                e.printStackTrace();
                Bukkit.getLogger().log(Level.SEVERE, "This handler could not be registered");
                timing = Timings.NULL_HANDLER;
            }
        }
        handler = timing;
    }

    public void startTiming() { handler.startTiming(); }
    public void stopTiming() { handler.stopTiming(); }

}