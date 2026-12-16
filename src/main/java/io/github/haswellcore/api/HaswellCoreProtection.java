package io.github.haswellcore.api;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import io.github.haswellcore.HaswellCoreConfigs;

/**
 * HaswellCore (HC-10): unified protection-check API for mods.
 *
 * <p>Answers "is this player allowed to break / place / interact here, or damage
 * that entity?" <b>without firing any public Bukkit event</b>: the answer is read
 * straight from WorldGuard's own decision engine. No public {@code BlockBreakEvent}
 * and friends are dispatched, so listeners of those events - other mods, anti-vac,
 * loggers - never see the probe. Deny messages are suppressed the same way
 * WorldGuard's own silent queries suppress them (no chat noise).</p>
 *
 * <p><b>How it works (WorldGuard 6.1):</b> WG evaluates region flags inside
 * {@code RegionProtectionListener}, a Bukkit listener of WorldGuard's <i>internal</i>
 * events ({@code com.sk89q.worldguard.bukkit.event.*}). This class replicates what
 * {@code WorldGuardPlugin.createProtectionQuery()} does - fire an internal delegate
 * event and read its result - but delivers that internal event to WorldGuard's own
 * listeners <b>in-process</b>, without {@code callEvent}: the listeners live in the
 * PluginManager's handler lists (read reflectively once at startup), so they are
 * invoked directly and no other plugin is notified. Only internal WG classes are
 * touched, all reflectively - the core keeps no compile-time dependency on WG.
 * If the internal API layout ever drifts, the bridge degrades to fail-open with a
 * single warning and HC still works.</p>
 *
 * <p><b>Scope:</b> WorldGuard 6.1 only. GriefPreventionPlus is intentionally not
 * targeted (owner decision, 2026-12-03 - the plugin is not installed on HaswellCore
 * servers). If a future plugin-protection adapter is added, it belongs behind this
 * same API; the signatures must never change.</p>
 *
 * <p><b>Fail-open:</b> WorldGuard not loaded, bridge unavailable, or a query throwing
 * at runtime - every method returns {@code true} (vanilla behaviour, nothing is
 * protected) and the failure is logged once. This API never blocks an action because
 * of its own bug.</p>
 *
 * <p><b>Threading:</b> WorldGuard's query state is not synchronised, so call these
 * from the server primary thread only (off-primary use also trips the HC-07
 * diagnostic).</p>
 *
 * <p><b>Caching:</b> off by default. With {@code haswell.protection.cache=true},
 * results are memoised for one tick (~50 ms) per (actor, world, coordinates,
 * operation), so repeated probes of the same block within a tick pay for one query.
 * A region edit landing mid-tick is therefore visible at worst one tick later - the
 * short TTL bounds staleness by construction, which is why no region-change
 * invalidation hook is needed.</p>
 */
public final class HaswellCoreProtection {

    private HaswellCoreProtection() {
        // Seal
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    /**
     * Whether {@code player} may break the block at ({@code x}, {@code y}, {@code z})
     * in {@code world}, per WorldGuard's region flags. Returns true when WorldGuard
     * is absent or the bridge failed (fail-open, see class javadoc).
     *
     * @param player the acting player (fake players work too - HC-01); null is
     *     treated as an unknown actor, which WorldGuard checks as a non-member of
     *     all regions
     * @param world the NMS world holding the block
     * @param x block coordinate
     * @param y block coordinate
     * @param z block coordinate
     * @return true if the break is permitted
     */
    public static boolean canBreak(net.minecraft.entity.player.EntityPlayer player,
                                   net.minecraft.world.World world, int x, int y, int z) {
        try {
            if (!enabled()) {
                return true; // HC-10 API is off by default (haswell.protection.enabled)
            }
            if (!onPrimaryThread()) {
                return true;
            }
            final Player cause = bukkitPlayer(player);
            final Block block = block(world, x, y, z);
            if (block == null) {
                return true; // client-side world: no Bukkit handle to query
            }
            return guarded(blockKey(player, world, x, y, z, OP_BREAK), new WgCall() {
                @Override
                public boolean call() throws Exception {
                    return query(newBreakEvent(cause, block), mBreakList);
                }
            });
        } catch (Throwable failure) {
            return failOpen("canBreak query setup", failure);
        }
    }

    /**
     * Whether {@code player} may place the item currently held in hand at
     * ({@code x}, {@code y}, {@code z}) in {@code world}, per WorldGuard's region
     * flags. The signature is fixed by the public contract, so the probed material
     * is the player's held item (WorldGuard's BLOCK_PLACE evaluation is
     * material-agnostic; an empty hand probes as AIR).
     *
     * @param player the acting player; null is treated as an unknown actor
     * @param world the NMS world
     * @param x target coordinate
     * @param y target coordinate
     * @param z target coordinate
     * @return true if the placement is permitted
     */
    public static boolean canPlace(net.minecraft.entity.player.EntityPlayer player,
                                   net.minecraft.world.World world, int x, int y, int z) {
        try {
            if (!enabled()) {
                return true; // HC-10 API is off by default (haswell.protection.enabled)
            }
            if (!onPrimaryThread()) {
                return true;
            }
            final Player cause = bukkitPlayer(player);
            final Location location = location(world, x, y, z);
            if (location == null) {
                return true;
            }
            final Material material = heldMaterial(player);
            return guarded(blockKey(player, world, x, y, z, OP_PLACE), new WgCall() {
                @Override
                public boolean call() throws Exception {
                    return query(newPlaceEvent(cause, location, material), mPlaceList);
                }
            });
        } catch (Throwable failure) {
            return failOpen("canPlace query setup", failure);
        }
    }

    /**
     * Whether {@code player} may interact with (right-click) the block at
     * ({@code x}, {@code y}, {@code z}) in {@code world}, per WorldGuard's region
     * flags.
     *
     * @param player the acting player; null is treated as an unknown actor
     * @param world the NMS world
     * @param x block coordinate
     * @param y block coordinate
     * @param z block coordinate
     * @return true if the interaction is permitted
     */
    public static boolean canInteract(net.minecraft.entity.player.EntityPlayer player,
                                      net.minecraft.world.World world, int x, int y, int z) {
        try {
            if (!enabled()) {
                return true; // HC-10 API is off by default (haswell.protection.enabled)
            }
            if (!onPrimaryThread()) {
                return true;
            }
            final Player cause = bukkitPlayer(player);
            final Block block = block(world, x, y, z);
            if (block == null) {
                return true;
            }
            return guarded(blockKey(player, world, x, y, z, OP_INTERACT), new WgCall() {
                @Override
                public boolean call() throws Exception {
                    return query(newUseBlockEvent(cause, block), mInteractList);
                }
            });
        } catch (Throwable failure) {
            return failOpen("canInteract query setup", failure);
        }
    }

    /**
     * Whether {@code attacker} may damage {@code victim}, per WorldGuard's region
     * flags (PVP protection, region membership). A null attacker (environmental
     * damage) is checked as an unknown actor.
     *
     * <p><b>Known exception (HC-10 review 2.6):</b> WorldGuard's own
     * {@code RegionProtectionListener.onDamageEntity} fires a public
     * {@code DisallowedPVPEvent} on its deny path, so a probe against a
     * PvP-disabled region can surface that one public event. It originates
     * inside WorldGuard's listener, not from this API; everything else the
     * probe touches stays internal.</p>
     *
     * @param attacker the damaging entity, may be null
     * @param victim the entity that would be damaged, may be null (then: permitted)
     * @return true if the damage is permitted
     */
    public static boolean canDamage(net.minecraft.entity.Entity attacker,
                                    net.minecraft.entity.Entity victim) {
        try {
            if (victim == null || !enabled()) {
                return true; // HC-10 API is off by default (haswell.protection.enabled)
            }
            if (!onPrimaryThread()) {
                return true;
            }
            // Only player attackers carry a region identity for the PVP/membership checks;
            // a non-player attacker is checked as an unknown actor (non-member of all regions),
            // which is the conservative reading of "may this thing damage that".
            final Player cause = HaswellCoreAPI.toBukkitPlayer(
                    attacker instanceof net.minecraft.entity.player.EntityPlayer
                            ? (net.minecraft.entity.player.EntityPlayer) attacker : null);
            final Entity bukkitVictim = HaswellCoreAPI.toBukkitEntity(victim);
            if (bukkitVictim == null) {
                return true;
            }
            return guarded(entityKey(attacker, victim), new WgCall() {
                @Override
                public boolean call() throws Exception {
                    return query(newDamageEvent(cause, bukkitVictim), mDamageList);
                }
            });
        } catch (Throwable failure) {
            return failOpen("canDamage query setup", failure);
        }
    }

    // ------------------------------------------------------------------
    // Bridge resolution (reflective, once per server run)
    // ------------------------------------------------------------------

    private static final String WG_PLUGIN_NAME = "WorldGuard";

    /** Cached handler lists of the four WG internal events we query (Bukkit {@code HandlerList}s). */
    private static volatile HandlerList mBreakList;
    private static volatile HandlerList mPlaceList;
    private static volatile HandlerList mInteractList;
    private static volatile HandlerList mDamageList;

    /** Cached internal-event constructors, all {@code (Event original, Cause cause, ...)}-shaped. */
    /**
     * The WorldGuard plugin instance the bridge is bound to (HC-10 review 2.2): the
     * dispatch below delivers probes only to listeners registered by this exact plugin.
     */
    private static volatile Plugin wgPlugin;

    /** Throttled-warning clock for worker-thread queries (HC-10 review 2.7). */
    private static volatile long lastThreadWarning;

    private static volatile Constructor<?> mBreakCtor;      // (Event, Cause, Block)
    private static volatile Constructor<?> mPlaceCtor;      // (Event, Cause, Location, Material)
    private static volatile Constructor<?> mUseBlockCtor;   // (Event, Cause, Block)
    private static volatile Constructor<?> mDamageCtor;     // (Event, Cause, Entity)
    private static volatile Method mCauseCreate;    // Cause.create(Object...)
    private static volatile Method mSetSilent;     // DelegateEvent.setSilent(boolean) - suppress deny messages
    private static volatile Method mIsCancelled;   // DelegateEvent.isCancelled() - the DENY verdict

    private static volatile boolean bridgeFailed;
    private static volatile boolean errorLogged;

    /** The API answers vanilla 'allowed' unless the server owner switches it on (HC-10). */
    private static boolean enabled() {
        return HaswellCoreConfigs.configs.haswell_protection_enabled;
    }

    /** Cheap, non-logging gate: is the bridge bound to the currently enabled WG instance? */
    private static boolean bridgeUsable() {
        return bridgeUsableFor(currentWorldGuardPlugin());
    }

    private static boolean bridgeUsableFor(Plugin current) {
        return !bridgeFailed && mBreakList != null && current != null
                && current.isEnabled() && current == wgPlugin;
    }

    private static Plugin currentWorldGuardPlugin() {
        org.bukkit.Server server = Bukkit.getServer();
        if (server == null || server.getPluginManager() == null) {
            return null;
        }
        return server.getPluginManager().getPlugin(WG_PLUGIN_NAME);
    }

    /** Clears cached classes, handlers, and decisions so an unloaded/replaced plugin cannot be reused. */
    private static void resetBridge() {
        wgPlugin = null;
        bridgeFailed = false;
        clearResolvedBridge();
        CACHE.clear();
    }

    private static void clearResolvedBridge() {
        mBreakList = null;
        mPlaceList = null;
        mInteractList = null;
        mDamageList = null;
        mBreakCtor = null;
        mPlaceCtor = null;
        mUseBlockCtor = null;
        mDamageCtor = null;
        mCauseCreate = null;
        mSetSilent = null;
        mIsCancelled = null;
    }

    /**
     * Resolves the bridge for the current WorldGuard instance. A reload replaces the plugin
     * object/classloader, so no cached HandlerList or reflective member may survive it.
     */
    private static boolean ensureBridge() {
        return ensureBridgeFor(currentWorldGuardPlugin());
    }

    private static boolean ensureBridgeFor(Plugin wg) {
        synchronized (HaswellCoreProtection.class) {
            if (wg == null || !wg.isEnabled()) {
                if (wgPlugin != null || mBreakList != null || bridgeFailed) {
                    resetBridge();
                }
                return false; // not loaded (yet) - retried on the next call, no log noise
            }
            if (wgPlugin != wg) {
                resetBridge();
                wgPlugin = wg;
            } else if (mBreakList != null) {
                return true;
            }
            if (bridgeFailed) {
                return false;
            }
            try {
                // Bukkit plugin classes are loaded in per-plugin classloaders. HaswellCore's
                // defining loader cannot necessarily see classes that exist only in the
                // WorldGuard jar, so resolve the bridge through this exact plugin instance.
                ClassLoader worldGuardClassLoader = wg.getClass().getClassLoader();
                Class<?> causeClass = loadWorldGuardClass(worldGuardClassLoader,
                        "com.sk89q.worldguard.bukkit.cause.Cause");

                Class<?> breakEventClass = loadWorldGuardClass(worldGuardClassLoader,
                        "com.sk89q.worldguard.bukkit.event.block.BreakBlockEvent");
                Class<?> placeEventClass = loadWorldGuardClass(worldGuardClassLoader,
                        "com.sk89q.worldguard.bukkit.event.block.PlaceBlockEvent");
                Class<?> useBlockEventClass = loadWorldGuardClass(worldGuardClassLoader,
                        "com.sk89q.worldguard.bukkit.event.block.UseBlockEvent");
                Class<?> damageEventClass = loadWorldGuardClass(worldGuardClassLoader,
                        "com.sk89q.worldguard.bukkit.event.entity.DamageEntityEvent");

                mBreakCtor = breakEventClass.getConstructor(Event.class, causeClass, Block.class);
                mPlaceCtor = placeEventClass.getConstructor(Event.class, causeClass, Location.class, Material.class);
                mUseBlockCtor = useBlockEventClass.getConstructor(Event.class, causeClass, Block.class);
                mDamageCtor = damageEventClass.getConstructor(Event.class, causeClass, Entity.class);
                mCauseCreate = causeClass.getMethod("create", Object[].class);

                // DelegateEvent carries the silent flag and the verdict (isCancelled == DENY).
                // Resolved before the handler lists, so mBreakList != null implies all fields are set.
                Class<?> delegateEventClass = loadWorldGuardClass(worldGuardClassLoader,
                        "com.sk89q.worldguard.bukkit.event.DelegateEvent");
                mSetSilent = delegateEventClass.getMethod("setSilent", boolean.class);
                mIsCancelled = delegateEventClass.getMethod("isCancelled");

                // Resolve the HandlerLists through the events' public static getHandlerList().
                mBreakList = handlerListOf(breakEventClass);
                mPlaceList = handlerListOf(placeEventClass);
                mInteractList = handlerListOf(useBlockEventClass);
                mDamageList = handlerListOf(damageEventClass);

                org.bukkit.Server server = Bukkit.getServer();
                if (server != null) {
                    server.getLogger().info(
                            "[HaswellCore] Protection API: WorldGuard bridge is live "
                                    + "(canBreak/canPlace/canInteract/canDamage query the region flags silently).");
                }
            } catch (Throwable t) {
                bridgeFailed = true;
                clearResolvedBridge();
                org.bukkit.Server server = Bukkit.getServer();
                if (server != null) {
                    server.getLogger().log(Level.WARNING,
                            "[HaswellCore] Protection API: WorldGuard is loaded but the internal event bridge "
                                    + "failed (" + t + "); protection checks will report 'allowed'. "
                                    + "Expected WorldGuard 6.1 (com.sk89q.worldguard.bukkit.event.*).", t);
                }
            }
            return mBreakList != null;
        }
    }

    private static Class<?> loadWorldGuardClass(ClassLoader worldGuardClassLoader, String className)
            throws ClassNotFoundException {
        return Class.forName(className, true, worldGuardClassLoader);
    }

    /** The internal event classes are loaded by name, so the parameter is Class<?>. */
    private static HandlerList handlerListOf(Class<?> eventClass) throws Exception {
        Method getHandlers = eventClass.getMethod("getHandlerList");
        return (HandlerList) getHandlers.invoke(null);
    }

    // ------------------------------------------------------------------
    // Internal-event construction (silent, no original Bukkit event)
    // ------------------------------------------------------------------

    /** Cause.create(Object...) - null stays null, which WG treats as an unknown actor. */
    private static Object createCause(Object root) throws Exception {
        return mCauseCreate.invoke(null, new Object[] { root == null ? null : new Object[] { root } });
    }

    private static Object newBreakEvent(Player cause, Block block) throws Exception {
        return mBreakCtor.newInstance(null, createCause(cause), block);
    }

    private static Object newPlaceEvent(Player cause, Location location, Material material) throws Exception {
        return mPlaceCtor.newInstance(null, createCause(cause), location, material);
    }

    private static Object newUseBlockEvent(Player cause, Block block) throws Exception {
        return mUseBlockCtor.newInstance(null, createCause(cause), block);
    }

    private static Object newDamageEvent(Player cause, Entity victim) throws Exception {
        return mDamageCtor.newInstance(null, createCause(cause), victim);
    }

    /**
     * Delivers a WG internal event straight to WorldGuard's own listeners - the
     * handlers from the PluginManager's list, invoked in-process, without
     * {@code callEvent} - then reads the verdict the way
     * {@code Events.fireAndTestCancel} would. The event is marked silent exactly
     * like {@code ProtectionQuery} does, so no deny message reaches the player.
     * {@code ignoreCancelled} handlers are skipped once the event is cancelled,
     * matching the real Bukkit dispatch order. Returns true when the action is
     * permitted.
     */
    private static boolean query(Object internalEvent, HandlerList handlers) throws Exception {
        mSetSilent.invoke(internalEvent, Boolean.TRUE);
        // HC-10 review 2.5: mark the probe synthetic, the way HaswellCoreAPI.callSyntheticEvent
        // does, so Timings and any synthetic-filtering listeners treat it as a probe.
        Event event = (Event) internalEvent;
        event.setSynthetic(true);
        dispatchWorldGuardListeners(event, handlers);
        // DelegateEvent implements Cancellable: cancelled == Result.DENY.
        return !isCancelled(internalEvent);
    }

    /** Invokes each WorldGuard registration exactly once, preserving its executor and priority. */
    private static void dispatchWorldGuardListeners(Event event, HandlerList handlers) throws Exception {
        for (RegisteredListener registered : handlers.getRegisteredListeners()) {
            // Another plugin registering against a WG event class must never see the probe.
            if (registered.getPlugin() == wgPlugin) {
                registered.callEvent(event); // preserves per-registration executor and ignoreCancelled
            }
        }
    }

    /** The DENY verdict: virtual dispatch reaches AbstractBlockEvent's empty-blocks override. */
    private static boolean isCancelled(Object internalEvent) throws Exception {
        return (Boolean) mIsCancelled.invoke(internalEvent);
    }

    // ------------------------------------------------------------------
    // Fail-open wrapper + one-tick cache
    // ------------------------------------------------------------------

    private interface WgCall {
        boolean call() throws Exception;
    }

    /**
     * WorldGuard's region cache and listener state are main-thread only. Check this
     * before any NMS-to-Bukkit conversion, since those conversions can themselves
     * touch Bukkit state. A missing server means there is no thread affinity to check.
     */
    private static boolean onPrimaryThread() {
        org.bukkit.Server server = Bukkit.getServer();
        if (server == null || server.isPrimaryThread()) {
            return true;
        }

        long now = System.currentTimeMillis();
        if (now - lastThreadWarning > 10000L) {
            synchronized (HaswellCoreProtection.class) {
                if (now - lastThreadWarning > 10000L) {
                    lastThreadWarning = now;
                    server.getLogger().log(Level.WARNING,
                            "[HaswellCore] Protection API: query from a non-primary thread - "
                                    + "reporting 'allowed' to avoid racing WorldGuard's caches.");
                }
            }
        }
        return false;
    }

    /**
     * Reports the first bridge or conversion failure and always allows the action. If the server
     * is not available yet, keep the warning pending so a later failure can still be logged.
     */
    private static boolean failOpen(String stage, Throwable failure) {
        try {
            synchronized (HaswellCoreProtection.class) {
                if (!errorLogged) {
                    org.bukkit.Server server = Bukkit.getServer();
                    if (server != null) {
                        errorLogged = true;
                        server.getLogger().log(Level.WARNING,
                                "[HaswellCore] Protection API: " + stage + " failed (" + failure
                                        + "); reporting 'allowed'. Further failures are suppressed.", failure);
                    }
                }
            }
        } catch (Throwable ignored) {
            // Logging is best-effort too; the fail-open contract must not be broken by diagnostics.
        }
        return true;
    }

    /** Cache-or-query wrapper: fail-open on any error, one-tick memoisation when enabled. */
    private static boolean guarded(CacheKey key, WgCall call) {
        if (!bridgeUsable() && !ensureBridge()) {
            return true; // WorldGuard not loaded (or bridge unavailable): fail open
        }
        boolean useCache = key != null;
        if (useCache) {
            CacheEntry entry = CACHE.get(key);
            if (entry != null && System.nanoTime() - entry.at < CACHE_TTL_NANOS) {
                return entry.result;
            }
        } else if (!CACHE.isEmpty()) {
            CACHE.clear(); // cache was switched off between calls; drop stale entries
        }
        boolean result;
        try {
            result = call.call();
        } catch (Throwable failure) {
            // Match Bukkit event semantics: a throwing listener does not cancel the
            // event, so a failing query must not deny either. Fail open, log once.
            result = failOpen("WorldGuard query", failure);
        }
        if (useCache) {
            if (CACHE.size() > CACHE_MAX_ENTRIES) {
                purgeExpired();
            }
            CACHE.put(key, new CacheEntry(result, System.nanoTime()));
        }
        return result;
    }

    // ------------------------------------------------------------------
    // Cache (opt-in, one-tick TTL)
    // ------------------------------------------------------------------

    /** One tick at the nominal 20 TPS; lagging ticks simply expire entries early. */
    private static final long CACHE_TTL_NANOS = 50_000_000L;
    /** Safety valve: purge expired entries beyond this many live keys. */
    private static final int CACHE_MAX_ENTRIES = 8192;

    private static final ConcurrentHashMap<CacheKey, CacheEntry> CACHE =
            new ConcurrentHashMap<CacheKey, CacheEntry>();

    private static final byte OP_BREAK = 0;
    private static final byte OP_PLACE = 1;
    private static final byte OP_INTERACT = 2;
    private static final byte OP_DAMAGE = 3;

    /** Builds the cache key when caching is enabled, null otherwise. */
    private static CacheKey blockKey(net.minecraft.entity.player.EntityPlayer player,
                                     net.minecraft.world.World world, int x, int y, int z, byte op) {
        if (!HaswellCoreConfigs.configs.haswell_protection_cache) {
            return null;
        }
        UUID playerId = null;
        if (player != null) {
            Player bp = HaswellCoreAPI.toBukkitPlayer(player);
            playerId = bp == null ? null : bp.getUniqueId();
        }
        return new CacheKey(playerId, null, world, x, y, z, op);
    }

    /** Cache key for canDamage: victim + attacker identities and the victim's block position. */
    private static CacheKey entityKey(net.minecraft.entity.Entity attacker,
                                      net.minecraft.entity.Entity victim) {
        if (!HaswellCoreConfigs.configs.haswell_protection_cache) {
            return null;
        }
        Entity bukkitAttacker = HaswellCoreAPI.toBukkitEntity(attacker);
        Entity bukkitVictim = HaswellCoreAPI.toBukkitEntity(victim);
        UUID attackerId = bukkitAttacker == null ? null : bukkitAttacker.getUniqueId();
        UUID victimId = bukkitVictim == null ? null : bukkitVictim.getUniqueId();
        int x = (int) Math.floor(victim.posX);
        int y = (int) Math.floor(victim.posY);
        int z = (int) Math.floor(victim.posZ);
        return damageCacheKey(victimId, attackerId, victim.worldObj, x, y, z);
    }

    private static CacheKey damageCacheKey(UUID victimId, UUID attackerId, Object world,
                                           int x, int y, int z) {
        return new CacheKey(victimId, attackerId, world, x, y, z, OP_DAMAGE);
    }

    private static void purgeExpired() {
        long now = System.nanoTime();
        for (Iterator<Map.Entry<CacheKey, CacheEntry>> it = CACHE.entrySet().iterator(); it.hasNext(); ) {
            if (now - it.next().getValue().at >= CACHE_TTL_NANOS) {
                it.remove();
            }
        }
        if (CACHE.size() > CACHE_MAX_ENTRIES) {
            CACHE.clear(); // pathological key churn: start over
        }
    }

    private static final class CacheKey {
        /** Victim UUID for damage, actor UUID otherwise (null for unknown actors). */
        final UUID primary;
        /** Attacker UUID for damage, null otherwise. */
        final UUID secondary;
        /** NMS World for block and damage ops; world identity is part of every position key. */
        final Object world;
        final int x;
        final int y;
        final int z;
        final byte op;

        CacheKey(UUID primary, UUID secondary, Object world, int x, int y, int z, byte op) {
            this.primary = primary;
            this.secondary = secondary;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.op = op;
        }

        @Override
        public int hashCode() {
            int h = primary == null ? 0 : primary.hashCode();
            h = h * 31 + (secondary == null ? 0 : secondary.hashCode());
            h = h * 31 + (world == null ? 0 : world.hashCode());
            h = h * 31 + x;
            h = h * 31 + y;
            h = h * 31 + z;
            h = h * 31 + op;
            return h;
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof CacheKey)) {
                return false;
            }
            CacheKey other = (CacheKey) obj;
            return op == other.op && x == other.x && y == other.y && z == other.z
                    && world == other.world
                    && (primary == null ? other.primary == null : primary.equals(other.primary))
                    && (secondary == null ? other.secondary == null : secondary.equals(other.secondary));
        }
    }

    private static final class CacheEntry {
        final boolean result;
        final long at;

        CacheEntry(boolean result, long at) {
            this.result = result;
            this.at = at;
        }
    }

    // ------------------------------------------------------------------
    // NMS -> Bukkit conversions (reuse the HC-06 bridges; null-safe)
    // ------------------------------------------------------------------

    private static Player bukkitPlayer(net.minecraft.entity.player.EntityPlayer player) {
        if (player == null) {
            return null;
        }
        return HaswellCoreAPI.toBukkitPlayer(player);
    }

    private static Block block(net.minecraft.world.World world, int x, int y, int z) {
        World bw = HaswellCoreAPI.toBukkitWorld(world);
        return bw == null ? null : bw.getBlockAt(x, y, z);
    }

    private static Location location(net.minecraft.world.World world, int x, int y, int z) {
        Block b = block(world, x, y, z);
        return b == null ? null : b.getLocation();
    }

    private static Material heldMaterial(net.minecraft.entity.player.EntityPlayer player) {
        Player bp = bukkitPlayer(player);
        if (bp != null && bp.getItemInHand() != null) {
            return bp.getItemInHand().getType();
        }
        return Material.AIR;
    }
}