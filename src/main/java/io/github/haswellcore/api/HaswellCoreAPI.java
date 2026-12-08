package io.github.haswellcore.api;

import com.google.common.annotations.Beta;
import io.github.haswellcore.nbt.HaswellCore_JsonToNBT;
import net.minecraft.nbt.NBTException;
import net.minecraft.nbt.NBTTagCompound;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

/**
 * Bukkit style collection of useful methods for both mods and plugins
 */
public final class HaswellCoreAPI {
    private HaswellCoreAPI() {
        // Seal
    }

    /**
     * Encodes a compound tag to modern SNBT format
     * @param tag nbt tag to encode
     * @return SNBT formatted representation of the tag
     */
    public static String NBTTagToSNBT(NBTTagCompound tag) {
        return tag.haswell_toString();
    }

    /**
     * Parses a modern SNBT back to a compound NBT tag
     * @param tagString SNBT tag to parse
     * @return parsed compound tag
     * @throws NBTException if unable to parse the SNBT
     */
    public static NBTTagCompound NBTTagFromSNBT(String tagString) throws NBTException{
        return HaswellCore_JsonToNBT.getTagFromJson(tagString);
    }

    // TODO: Actually put the forge bukkit api to work later on

    /**
     * Injects and enables a mod-defined plugin (HC-06).
     *
     * <p>Idempotent: registering the same instance twice is a no-op, so a mod that re-runs
     * its registration (config reload, mod re-init) will not end up with two entries.
     * Registering a <i>different</i> plugin under an already taken name throws
     * {@link IllegalArgumentException} naming the conflict instead of silently
     * double-registering. Prefer extending {@link HaswellCoreModPlugin}, which provides a
     * working lifecycle, {@code registerEvents}, config, logger and {@code /plugins}
     * visibility out of the box; use {@link #uninjectModPlugin(Plugin)} to remove one.</p>
     *
     * @param plugin mod plugin to register and enable.
     * @throws IllegalArgumentException if {@code plugin} is null, carries no description, or
     *     its name is already taken by a different plugin.
     */
    @Beta
    public static void registerModPlugin(Plugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("plugin must not be null");
        }
        if (plugin.getDescription() == null) {
            throw new IllegalArgumentException(
                    "Mod plugin has no PluginDescriptionFile - extend io.github.haswellcore.api.HaswellCoreModPlugin");
        }
        PluginManager pm = Bukkit.getServer().getPluginManager();
        String name = plugin.getDescription().getName();
        for (Plugin existing : pm.getPlugins()) {
            if (existing == plugin) {
                return; // idempotent: this exact instance is already registered
            }
            if (existing.getDescription() != null && name.equalsIgnoreCase(existing.getDescription().getName())) {
                throw new IllegalArgumentException(
                        "A plugin named '" + existing.getDescription().getName() + "' is already registered");
            }
        }
        plugin.onLoad(); // HC-06: full Bukkit-style lifecycle - the load hook runs before enable
        pm.injectModPlugin(plugin);
        pm.enablePlugin(plugin);
    }

    /**
     * Removes a mod plugin injected via {@link #registerModPlugin} (HC-06): runs the full
     * Bukkit-style cleanup - {@code PluginDisableEvent} + {@code onDisable}, scheduler task
     * cancellation, service unregistration, event-listener unregistration and plugin-channel
     * unregistration - then drops it from the plugin registry, so nothing leaks across a
     * mod's config reload. Plugins that were not injected this way are left untouched.
     *
     * @param plugin the mod plugin to remove; {@code null} is ignored.
     */
    @Beta
    public static void uninjectModPlugin(Plugin plugin) {
        if (plugin == null) {
            return;
        }
        // The manager tracks injected plugins by identity and ignores anything that did not
        // enter through injectModPlugin. Do not narrow this API to HaswellCoreModPlugin:
        // registerModPlugin accepts any Bukkit Plugin implementation.
        Bukkit.getServer().getPluginManager().uninjectModPlugin(plugin);
    }

    /**
     * Fires a synthetic event (HC-08) - a mod probe fired only to ask "would this be
     * allowed?" (e.g. a fake {@code BlockBreakEvent} against protection plugins) rather
     * than because a real action happened. The event is marked {@link Event#isSynthetic()}
     * before dispatch, so listeners (anti-vac, loggers) can tell probes from real actions,
     * and the Timings layer keeps probe spam out of plugin profiles: by default synthetic
     * events are not timed at all, with {@code haswell.events.timeSynthetic=true} they get
     * their own {@code Event (synthetic): ...} section instead.
     *
     * <p>Dispatch goes through the normal {@code PluginManager#callEvent}: cancellation,
     * priorities and exception handling behave exactly like any other event.</p>
     *
     * @param event the event to mark and fire; must not be null.
     */
    @Beta
    public static void callSyntheticEvent(Event event) {
        if (event == null) {
            throw new IllegalArgumentException("event must not be null");
        }
        event.setSynthetic(true);
        Bukkit.getPluginManager().callEvent(event);
    }

    // ---- HaswellCore (HC-05): stable Forge -> Bukkit bridges ----
    // Public contract for mods: these signatures must never change. All are null-safe and
    // throw nothing, so a mod can call them without reflection (which breaks on Java 9+).

    /**
     * Resolves the Bukkit {@link org.bukkit.World} for an NMS world via the patched
     * {@code World#getWorld()}. Unlike a name-based {@code Bukkit.getWorld(...)} lookup this
     * is correct even with {@code useWorldRealNames=false} and for custom dimensions.
     *
     * @param world the NMS world, may be null
     * @return the Bukkit world, or null if {@code world} is null or has no Bukkit handle
     *     (client-side worlds carry none)
     */
    public static org.bukkit.World toBukkitWorld(net.minecraft.world.World world) {
        return world == null ? null : world.getWorld();
    }

    /**
     * Resolves the Bukkit {@link org.bukkit.entity.Entity} for an NMS entity.
     *
     * @param entity the NMS entity, may be null
     * @return the Bukkit entity, or null if {@code entity} is null
     */
    public static org.bukkit.entity.Entity toBukkitEntity(net.minecraft.entity.Entity entity) {
        return entity == null ? null : entity.getBukkitEntity();
    }

    /**
     * Resolves the Bukkit {@link org.bukkit.entity.Player} for an NMS player.
     *
     * @param player the NMS player, may be null
     * @return the Bukkit player, or null if {@code player} is null or its Bukkit entity is
     *     not a player
     */
    public static org.bukkit.entity.Player toBukkitPlayer(net.minecraft.entity.player.EntityPlayer player) {
        if (player == null) {
            return null;
        }
        org.bukkit.entity.Entity bukkit = player.getBukkitEntity();
        return bukkit instanceof org.bukkit.entity.Player ? (org.bukkit.entity.Player) bukkit : null;
    }

    /**
     * Wraps an NMS item stack in its Bukkit mirror ({@code CraftItemStack}). The mirror shares
     * the underlying NMS data, so mutations are visible through both stacks.
     *
     * @param stack the NMS item stack, may be null
     * @return the Bukkit item stack mirror, or null if {@code stack} is null
     */
    public static org.bukkit.inventory.ItemStack toBukkitItemStack(net.minecraft.item.ItemStack stack) {
        return stack == null ? null : org.bukkit.craftbukkit.v1_7_R4.inventory.CraftItemStack.asCraftMirror(stack);
    }

    /**
     * @return true if the current thread is the server's primary (main) thread
     */
    public static boolean isPrimaryThread() {
        return Bukkit.isPrimaryThread();
    }
}
