package io.github.haswellcore;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.cauldron.CauldronHooks;
import net.minecraftforge.common.DimensionManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.spigotmc.RestartCommand;

import java.io.File;
import java.lang.ref.WeakReference;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;

public class HaswellCoreCommand extends Command {

    private static final DecimalFormat timeFormat = new DecimalFormat("########0.000");
    private static WeakReference<MinecraftServer> serveReference;

    protected HaswellCoreCommand(MinecraftServer server) {
        // "haswell" stays registered as an alias: old scripts and habits keep working.
        super("haswellcore", "", "", Arrays.asList("haswell"));
        serveReference = new WeakReference<>(server);

        String usage = "&7&m-------------------&7[&bHaswellCore&7]&m-------------------\n" +
          "&b  >&e haswellcore tps &7-&a Show tps statistics.\n" +
          "&b  >&e haswellcore restart &7-&a Restart the server.\n" +
          "&b  >&e haswellcore info &7-&a Print some information about the server.\n" +
          "&b  >&e haswellcore chunks &7-&a Print some information about loaded chunks.\n" +
          "&b  >&e haswellcore heap &7-&a Dump the server heap.\n" +
          "&b  >&e haswellcore plugins &7-&a Shows all your loaded plugins and mod plugins.\n" +
          "&b  >&e haswellcore mods &7-&a Shows all your loaded mods.\n" +
          "&b  >&e haswellcore findChunks &7-&a Find and filter *loaded* chunks by their content.";
        setUsage(ChatColor.translateAlternateColorCodes('&', usage));
        setPermission("haswellcore");
    }

    public static String generateInfo() {
        String info = "This server is running &3HaswellCore&r [" + HaswellCoreModContainer.instance.getVersion() + "] (Bukkit/Forge hybrid for Minecraft 1.7.10).\n" +
          "&9https://github.com/Max-Haswell/HaswellCore\n&r" +
          "Bukkit API implemented: " + Bukkit.getBukkitVersion() + "\n" +
          "Plugins: " + Bukkit.getPluginManager().getPlugins().length + "\n&r" +
          "Mods: " + Loader.instance().getActiveModList().size() +
          " &r| Loaded: " + Loader.instance().getModList().size() + "\n&r" +
            String.format("Java is %s, version %s, running on %s:%s:%s, installed at %s", System.getProperty("java.vm.name"), System.getProperty("java.version"), System.getProperty("os.name"), System.getProperty("os.arch"), System.getProperty("os.version"), System.getProperty("java.home"));
        return ChatColor.translateAlternateColorCodes('&', info);
    }

    private static String getPluginList() {
        StringBuilder pluginList = new StringBuilder();
        Plugin[] plugins = Bukkit.getPluginManager().getPlugins();

        for (Plugin plugin : plugins) {
            if (pluginList.length() > 0) {
                pluginList.append(ChatColor.WHITE);
                pluginList.append(", ");
            }

            if (HaswellCoreModContainer.isModPlugin(plugin))
                pluginList.append(ChatColor.AQUA);
            else
                pluginList.append(plugin.isEnabled() ? ChatColor.GREEN : ChatColor.RED);

            pluginList.append(plugin.getDescription().getName()).append("@").append(plugin.getDescription().getVersion());
        }

        return "(" + plugins.length + "): " + pluginList;
    }

    private static String getModList() {
        StringBuilder modList = new StringBuilder();

        List<ModContainer> mods = Loader.instance().getModList();

        for (ModContainer mod : mods) {
            if (modList.length() > 0) {
                modList.append(ChatColor.WHITE);
                modList.append(", ");
            }

            modList.append(ChatColor.GREEN).append(mod.getName()).append("@").append(mod.getVersion());
        }

        return "(" + mods.size() + "): " + modList;
    }

    private static String getTps() {
        StringBuilder tps = new StringBuilder();
        tps.append("\n&8[&e&l\u26a1&r&8] &7TPS from last 1m, 5m, 15m: &r");

        double[] recentTps = MinecraftServer.getServer().recentTps;

        for (double t : recentTps) {
            tps.append(parseTps(t));
        }

        double meanTickTime = mean(getServer().tickTimeArray) * 1.0E-6D;
        tps.append("\n&r&8[&e&l\u26a1&r&8]&7 Mean tick time: &l").append(timeFormat.format(meanTickTime)).append("&r&7ms&r\n");

        for (Integer dimId : DimensionManager.getIDs()) {
            double worldTickTime = mean(getServer().worldTickTimes.get(dimId)) * 1.0E-6D;
            double worldTPS = Math.min(1000.0 / worldTickTime, HaswellCoreConfigs.configs.haswell_tickHandler_serverTickRate);
            WorldProvider worldProvider = DimensionManager.getProvider(dimId);
            String name = worldProvider.getDimensionName();
            if (name.equals("Overworld")) {
                name = worldProvider.worldObj.getSaveHandler().getWorldDirectoryName();
            }
            tps.append("&8(&2&l")
              .append(dimId)
              .append(" &r&7&o\u279c &r&b")
              .append(name).append("&r&8) &7Time: &l")
              .append(timeFormat.format(worldTickTime))
              .append("&r&7ms TPS: ")
              .append(parseTps(worldTPS))
              .append("&r\n");
        }

        return ChatColor.translateAlternateColorCodes('&', tps.toString());
    }

    private static String parseTps(double tps) {
        StringBuilder parsedTps = new StringBuilder();
        if (tps <= 10)
            parsedTps.append("&c&l");
        else if (tps <= 15)
            parsedTps.append("&e&l");
        else
            parsedTps.append("&a&l");

        parsedTps.append(String.format("%.2f", Math.min(Math.round(tps * 100.0) / 100.0, HaswellCoreConfigs.configs.haswell_tickHandler_serverTickRate))).append("&r ");
        return parsedTps.toString();
    }

    /*
     * Based on ForgeCommand
     */
    private static long mean(long[] values) {
        long sum = 0L;
        for (long v : values) {
            sum += v;
        }

        return sum / values.length;
    }

    /*
     * Based on ForgeCommand
     */
    private static MinecraftServer getServer() {
        return serveReference.get();
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        // Check both nodes silently so a legacy-granted sender never sees a false denial.
        if (!testPermissionSilent(sender) && !sender.hasPermission("haswell")) {
            sendPermissionDenied(sender);
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.BLUE + "[HaswellCore] " + ChatColor.GRAY + "Please specify action");
            sender.sendMessage(usageMessage);
            return true;
        }
        if (args[0].equalsIgnoreCase("tps")) {
            if (!haswellPermission(sender, "tps"))
                return true;
            sender.sendMessage(getTps());
        } else if (args[0].equalsIgnoreCase("restart")) {
            if (!haswellPermission(sender, "restart"))
                return true;
            RestartCommand.restart(true);
        } else if (args[0].equalsIgnoreCase("info")) {
            if (!haswellPermission(sender, "info"))
                return true;
            sender.sendMessage(generateInfo());
        } else if (args[0].equalsIgnoreCase("chunks")) {
            if (!haswellPermission(sender, "chunks"))
                return true;
            processChunks(sender, args);
        } else if (args[0].equalsIgnoreCase("heap")) {
            if (!haswellPermission(sender, "heap"))
                return true;
            processHeap(sender, args);
        } else if (args[0].equalsIgnoreCase("mods")) {
            if (!haswellPermission(sender, "mods"))
                return true;
            sender.sendMessage("Mods " + getModList());
        } else if (args[0].equalsIgnoreCase("plugins")) {
            if (!haswellPermission(sender, "plugins"))
                return true;
            sender.sendMessage("Plugins " + getPluginList());
        } else if (args[0].equalsIgnoreCase("findChunks")) {
            if (!haswellPermission(sender, "findChunks"))
                return true;
            findChunks(sender, args);
        } else if (args[0].equalsIgnoreCase("")) {
            if (!haswellPermission(sender, ""))
                return true;
        } else {
            sender.sendMessage(ChatColor.RED + "Unknown subcommand.");
            sender.sendMessage(usageMessage);
        }
        return true;
    }

    /**
     * HaswellCore permission check with a legacy fallback: the renamed {@code haswellcore.*}
     * node first, then the pre-rename {@code haswell.*} node, so permissions.yml entries from
     * older releases keep working after the rename.
     */
    private boolean haswellPermission(CommandSender sender, String suffix) {
        if (sender.hasPermission("haswellcore." + suffix) || sender.hasPermission("haswell." + suffix)) {
            return true;
        }
        sendPermissionDenied(sender);
        return false;
    }

    private void sendPermissionDenied(CommandSender sender) {
        sender.sendMessage(ChatColor.BLUE + "[HaswellCore] " + ChatColor.DARK_RED + "I'm sorry, but you do not have permission to perform this command. Please contact the server administrators if you believe that this is an error.");
    }

    private void findChunks(CommandSender sender, String[] args) {
        WorldServer world;
        if (args.length >= 2) {
            int id;
            try {
                id = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                sender.sendMessage(ChatColor.BLUE + "[HaswellCore] " + ChatColor.DARK_RED + "World ID is not a valid number!");
                return;
            }

            world = DimensionManager.getWorld(id);
            if (world == null) {
                sender.sendMessage(ChatColor.BLUE + "[HaswellCore] " + ChatColor.DARK_RED + "World not found!");
                return;
            }
        } else if (sender instanceof Player) {
            world = ((Player) sender).getWorld().getWorldServer();
        } else {
            world = FMLCommonHandler.instance().getMinecraftServerInstance().worldServers[0];
        }

        List<Chunk> chunks = new ArrayList<>(world.theChunkProviderServer.loadedChunkHashMap_KC.rawVanilla().values());
        chunks.sort(Collections.reverseOrder(Comparator.comparingInt(c -> c.chunkTileEntityMap.size())));
        for (int i = 0; i < Math.min(chunks.size(), 20); i++) {
            Chunk chunk = chunks.get(i);
            sender.sendMessage(String.format(ChatColor.translateAlternateColorCodes('&', "&7[&e%s&7, &e%s&7] &r Tile Entities:%s"),
              chunk.xPosition << 4, chunk.zPosition << 4, chunk.chunkTileEntityMap.size()));
        }
    }

    public boolean testPermission(CommandSender target, String permission) {
        if (testPermissionSilent(target, permission)) {
            return true;
        }
        sendPermissionDenied(target);
        return false;
    }

    public boolean testPermissionSilent(CommandSender target, String permission) {
        for (String p : permission.split(";")) {
            if (target.hasPermission(p)) {
                return true;
            }
        }
        return false;
    }

    private void processHeap(CommandSender sender, String[] args) {
        File file = new File(new File(new File("."), "dumps"), "heap-dump-" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date()) + "-server.hprof");
        sender.sendMessage("Writing heap dump to: " + file);
        if (CauldronHooks.tryDumpHeap(file, true)) {
            sender.sendMessage("Heap dump complete: " + file);
        } else {
            sender.sendMessage(ChatColor.RED + "Heap dump failed; see the server log.");
        }
    }

    private void processChunks(CommandSender sender, String[] args) {
        sender.sendMessage(ChatColor.GOLD + "Dimension stats: ");
        for (net.minecraft.world.WorldServer world : MinecraftServer.getServer().worlds) {
            sender.sendMessage(ChatColor.GOLD + "Dimension: " + ChatColor.GRAY + world.provider.dimensionId +
              ChatColor.GOLD + " Loaded Chunks: " + ChatColor.GRAY + world.theChunkProviderServer.loadedChunkHashMap_KC.size() +
              ChatColor.GOLD + " Active Chunks: " + ChatColor.GRAY + world.activeChunkSet.size() +
              ChatColor.GOLD + " Entities: " + ChatColor.GRAY + world.loadedEntityList.size() +
              ChatColor.GOLD + " Tile Entities: " + ChatColor.GRAY + world.loadedTileEntityList.size()
            );
            sender.sendMessage(ChatColor.GOLD + " Entities Last Tick: " + ChatColor.GRAY + world.entitiesTicked +
              ChatColor.GOLD + " Tiles Last Tick: " + ChatColor.GRAY + world.tilesTicked +
              ChatColor.GOLD + " Removed Entities: " + ChatColor.GRAY + world.unloadedEntityList.size() +
              ChatColor.GOLD + " Removed Tile Entities: " + ChatColor.GRAY + world.field_147483_b.size()
            );
        }

        if ((args.length < 2) || !"dump".equalsIgnoreCase(args[1])) {
            return;
        }
        boolean dumpAll = ((args.length > 2) && "all".equalsIgnoreCase(args[2]));

        File file = new File(new File(new File("."), "chunk-dumps"), "chunk-info-" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date()) + "-server.txt");
        sender.sendMessage("Writing chunk info to: " + file);
        if (CauldronHooks.tryWriteChunks(file, dumpAll)) {
            sender.sendMessage("Chunk info complete: " + file);
        } else {
            sender.sendMessage(ChatColor.RED + "Chunk info dump failed; see the server log.");
        }
    }

}
