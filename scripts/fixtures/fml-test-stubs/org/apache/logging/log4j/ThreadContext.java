/*
 * ASMEventHandler links to Log4j ThreadContext even when its optional context feature is off.
 * The standalone event-bus self-test classpath intentionally omits Log4j, which is provided by
 * the host launcher at runtime. This no-op shim is only for that isolated test; keep
 * fml.LogContext disabled when running it.
 */
package org.apache.logging.log4j;

public final class ThreadContext {
    private ThreadContext() {
    }

    public static void put(String key, String value) {
    }

    public static void remove(String key) {
    }
}
