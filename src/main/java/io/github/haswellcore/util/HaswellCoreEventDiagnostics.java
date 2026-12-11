package io.github.haswellcore.util;

import com.google.common.collect.MapMaker;
import io.github.haswellcore.HaswellCoreConfigs;

import java.util.Map;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.event.server.ServerListPingEvent;

/**
 * HaswellCore (HC-07): diagnostics for mods that fire synchronous Bukkit events from a
 * non-primary (worker) thread.
 *
 * <p>Mods on 1.7.10 regularly call {@code PluginManager#callEvent} from their own threads.
 * Bukkit does not complain, but protection plugins then touch their unsynchronised caches
 * off-thread - {@code ConcurrentModificationException}, corrupted state, random "allowed"
 * decisions - and nothing in the log points at the mod responsible. This utility emits a
 * <b>throttled</b> warning (at most once per event class per {@link #WARN_INTERVAL_MS}) with
 * the offending thread name and a short caller stack. It never changes behaviour: every path
 * is wrapped so a diagnostic can never break event dispatch.</p>
 */
public final class HaswellCoreEventDiagnostics {

    private HaswellCoreEventDiagnostics() {
        // Seal
    }

    /** Minimum gap between two warnings for the same event class. */
    private static final long WARN_INTERVAL_MS = 10_000L;

    /** How many non-Bukkit caller frames to include in the warning. */
    private static final int MAX_STACK_FRAMES = 6;

    /** Weak class keys avoid retaining plugin classloaders after /reload; MapMaker keeps access concurrent. */
    private static final Map<Class<?>, Long> LAST_WARN = new MapMaker().weakKeys().makeMap();

    /**
     * Call from {@code SimplePluginManager.fireEvent}. Warns (throttled) when a synchronous
     * event is being fired from a thread other than the server primary thread. Returns
     * immediately - and never throws - when disabled, when the event is asynchronous, or when
     * already on the primary thread.
     *
     * @param event the event about to be dispatched, may be null
     */
    public static void checkSyncCallFromWorkerThread(Event event) {
        try {
            if (event == null) {
                return;
            }
            if (!HaswellCoreConfigs.configs.haswell_events_warnAsyncCalls) {
                return;
            }
            if (event.isAsynchronous()) {
                return; // async events are expected to run off the primary thread
            }
            if (event instanceof ServerListPingEvent) {
                // Vanilla 1.7.10 fires ServerListPingEvent from the Netty IO thread by design
                // (NetHandlerStatusServer), so warning about it on every server-list ping is
                // pure noise - this diagnostic targets mod-originated dispatches. The instanceof
                // matters: the fired instance is an anonymous NMS subclass
                // (NetHandlerStatusServer$1ServerListPingEvent), not the Bukkit event class.
                return;
            }
            if (event instanceof PlayerRegisterChannelEvent) {
                // CraftBukkit 1.7.10 fires PlayerRegisterChannelEvent from the Netty IO thread
                // by design: a plugin calling player.addChannel(...) while login packets are
                // being processed (NetworkDispatcher.handleServerSideCustomPacket ->
                // CraftPlayer.addChannel) registers the channel on the IO thread, and the event
                // is fired right there. Core-originated, not mod misbehaviour - same category
                // as ServerListPingEvent, so the warning is noise.
                return;
            }
            if (Bukkit.getServer() == null || Bukkit.getServer().isPrimaryThread()) {
                return; // not up yet, or correctly on the primary thread
            }
            Class<?> type = event.getClass();
            long now = System.currentTimeMillis();
            Long last = LAST_WARN.get(type);
            if (last != null && now - last < WARN_INTERVAL_MS) {
                return; // throttled for this event class
            }
            // Best effort: two threads racing here may let one extra warning through, which is
            // harmless for a diagnostic.
            LAST_WARN.put(type, now);

            StringBuilder msg = new StringBuilder();
            msg.append("[HaswellCore] Synchronous event ").append(type.getName())
               .append(" was fired from a non-primary thread (")
               .append(Thread.currentThread().getName())
               .append("). Protection plugins may misbehave (ConcurrentModificationException, ")
               .append("wrong allow/deny). Caller stack:");
            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
            int shown = 0;
            // [0]=getStackTrace, [1]=this method, [2]=fireEvent, [3]=callEvent are HaswellCore/Bukkit
            // internals; the interesting frames are the mod's own call path above them.
            for (int i = 2; i < stack.length && shown < MAX_STACK_FRAMES; i++) {
                StackTraceElement frame = stack[i];
                String cls = frame.getClassName();
                if (cls.equals(HaswellCoreEventDiagnostics.class.getName())
                        || cls.equals("org.bukkit.plugin.SimplePluginManager")
                        || cls.equals("org.bukkit.plugin.PluginManager")) {
                    continue;
                }
                msg.append("\n  at ").append(frame.toString());
                shown++;
            }
            if (shown == 0) {
                msg.append("\n  (no caller frames above Bukkit internals)");
            }
            Bukkit.getServer().getLogger().log(Level.WARNING, msg.toString());
        } catch (Throwable diagnosticFailed) {
            // Diagnostics must never break event dispatch.
        }
    }
}