package me.redslime;

import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class RedSumo extends JavaPlugin implements Listener {

    private Queue<Player> queue = new LinkedList<>();
    private Map<UUID, UUID> matches = new HashMap<>();
    private Map<UUID, Location> matchLocations = new HashMap<>();
    private Map<UUID, Location> matchPlatform = new HashMap<>();
    private World sumoWorld;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        createSumoWorld();

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginCommand("sumo").setExecutor(new SumoCommand());

        getLogger().info("RedSumo enabled!");
    }

    @Override
    public void onDisable() {
        getLogger().info("RedSumo disabled!");
    }

    private void createSumoWorld() {
        WorldCreator creator = new WorldCreator("sumoworld");
        creator.generator(new VoidGenerator());
        creator.environment(World.Environment.NORMAL);
        sumoWorld = creator.createWorld();
        sumoWorld.setDifficulty(Difficulty.PEACEFUL);
        sumoWorld.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
    }

    @EventHandler
    public void onPlayerLeave(PlayerQuitEvent event) {
        // LEAVE LOGIC TODO
    }

    @EventHandler
    public void onPlayerDead(PlayerDeathEvent event) {
        Player p = event.getEntity();
        if (p.getWorld().getName().equals("sumoworld")){
            UUID oppId = matches.remove(p.getUniqueId());
            UUID loserId = p.getUniqueId();
            Location loserLoc = matchLocations.remove(loserId);
            Location winnerLoc = matchLocations.remove(oppId);
            Location platform = matchPlatform.remove(loserId);
            matchPlatform.remove(oppId);

            if (oppId != null) {
                Player opp = getServer().getPlayer(oppId);
                if (opp != null && opp.isOnline()) {
                    opp.sendMessage(ChatColor.GOLD + "You win!");
                    if (platform != null) removePlatform(platform);
                    if (winnerLoc != null) opp.teleport(winnerLoc);
                }
            }
            p.sendMessage(ChatColor.RED + "You lost!");
            p.spigot().respawn();
            p.setFallDistance(0);
            if (loserLoc != null) p.teleport(loserLoc);
        }
    }

    public class SumoCommand implements CommandExecutor {
        @Override
        public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("Only players can use this.");
                return true;
            }
            Player p = (Player) sender;

            if (cmd.getName().equalsIgnoreCase("sumo")) {
                if (args.length == 0) return false;

                switch (args[0].toLowerCase()) {

                    case "join":
                        handleJoin(p);
                        break;

                    case "setblock":
                        if (args.length < 2) {
                            p.sendMessage("Usage: /sumo setblock <block>");
                            return true;
                        }
                        getConfig().set("platform.block", args[1].toUpperCase());
                        saveConfig();
                        p.sendMessage("Platform block set to " + args[1]);
                        break;

                    case "radius":
                        if (args.length < 2) {
                            p.sendMessage("Usage: /sumo radius <radius>");
                            return true;
                        }
                        try {
                            int r = Integer.parseInt(args[1]);
                            getConfig().set("platform.radius", r);
                            saveConfig();
                            p.sendMessage("Platform radius set to " + r);
                        } catch (NumberFormatException e) {
                            p.sendMessage("Not a number!");
                        }
                        break;

                    case "reload":
                        reloadConfig();
                        p.sendMessage("Config reloaded!");
                        break;

                    default:
                        p.sendMessage("Unknown sumo command.");
                }
            }
            return true;
        }
    }

    private void handleJoin(Player p) {
        if (queue.contains(p)) {
            p.sendMessage("You're already in the queue!");
            return;
        }
        queue.add(p);
        p.sendMessage("Added to sumo queue!");

        if (queue.size() >= 2) startMatch();
    }

    private void startMatch() {
        Player p1 = queue.poll();
        Player p2 = queue.poll();
        if (p1 == null || p2 == null) return;

        matches.put(p1.getUniqueId(), p2.getUniqueId());
        matches.put(p2.getUniqueId(), p1.getUniqueId());

        matchLocations.put(p1.getUniqueId(), p1.getLocation().clone());
        matchLocations.put(p2.getUniqueId(), p2.getLocation().clone());

        int radius = getConfig().getInt("platform.radius", 7);

        Location center = new Location(sumoWorld, 0, 50, 0);
        buildPlatform(center);

        matchPlatform.put(p1.getUniqueId(), center);
        matchPlatform.put(p2.getUniqueId(), center);

        Location p1Spawn = center.clone().add(radius - 1, 1, 0);
        Location p2Spawn = center.clone().add(-(radius - 1), 1, 0);

        p1.teleport(p1Spawn);
        p2.teleport(p2Spawn);

        p1Spawn.setDirection(p2Spawn.toVector().subtract(p1Spawn.toVector()));
        p2Spawn.setDirection(p1Spawn.toVector().subtract(p2Spawn.toVector()));

        p1.teleport(p1Spawn);
        p2.teleport(p2Spawn);

        p1.sendMessage(ChatColor.GREEN + "Fight!");
        p2.sendMessage(ChatColor.GREEN + "Fight!");
    }

    private void buildPlatform(Location center) {
        World w = center.getWorld();
        int radius = getConfig().getInt("platform.radius", 7);
        Material block = Material.getMaterial(getConfig().getString("platform.block", "RED_CONCRETE"));
        if (block == null) block = Material.WHITE_CONCRETE;

        double radiusSq = radius * radius;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radiusSq) {
                    w.getBlockAt(center.clone().add(dx, 0, dz)).setType(block);
                }
            }
        }
    }

    private void removePlatform(Location center) {
        World w = center.getWorld();
        int radius = getConfig().getInt("platform.radius", 7);

        double radiusSq = radius * radius;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz <= radiusSq) {
                    w.getBlockAt(center.clone().add(dx, 0, dz)).setType(Material.AIR);
                }
            }
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();

        if (!matches.containsKey(p.getUniqueId())) return;
        if (!"sumoworld".equals(p.getWorld().getName())) return;

        if (p.getLocation().getY() <= -16) {
            UUID oppId = matches.remove(p.getUniqueId());
            UUID loserId = p.getUniqueId();
            Location loserLoc = matchLocations.remove(loserId);
            Location winnerLoc = matchLocations.remove(oppId);
            Location platform = matchPlatform.remove(loserId);
            matchPlatform.remove(oppId);



            if (oppId != null) {
                Player opp = getServer().getPlayer(oppId);
                if (opp != null && opp.isOnline()) {
                    opp.sendMessage(ChatColor.GOLD + "You win!");
                    if (platform != null) removePlatform(platform);
                    if (winnerLoc != null) opp.teleport(winnerLoc);
                }
            }
            p.sendMessage(ChatColor.RED + "You lost!");
            p.setFallDistance(0);
            if (loserLoc != null) p.teleport(loserLoc);
        }
    }

    public static class VoidGenerator extends ChunkGenerator {
        @Override
        public ChunkData generateChunkData(World world, Random random, int cx, int cz,
                                           org.bukkit.generator.ChunkGenerator.BiomeGrid biome) {
            return createChunkData(world);
        }
    }
}
