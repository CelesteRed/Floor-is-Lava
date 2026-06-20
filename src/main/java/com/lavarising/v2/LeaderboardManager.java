package com.lavarising.v2;

import java.io.File;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.util.Vector;

public class LeaderboardManager {
    private final LavaRisingPlugin plugin;
    private final Map<UUID, LeaderboardStats> playerStats = new HashMap<>();
    private final File statsFile;
    private final File configFile;
    private LeaderboardType currentType = LeaderboardType.WINS;
    private Location leaderboardLocation;
    private List<ArmorStand> displayHolograms = new ArrayList<>();

    public LeaderboardManager(LavaRisingPlugin plugin) {
        this.plugin = plugin;
        this.statsFile = new File(plugin.getDataFolder(), "leaderboard-stats.yml");
        this.configFile = new File(plugin.getDataFolder(), "leaderboard-config.yml");
        ensureDataFolder();
        loadStats();
        loadConfig();
    }

    private void ensureDataFolder() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
    }

    public void loadStats() {
        playerStats.clear();
        if (!statsFile.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(statsFile);
        if (config.contains("players")) {
            for (String key : config.getConfigurationSection("players").getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    String name = config.getString("players." + key + ".name", "Unknown");
                    int wins = config.getInt("players." + key + ".wins", 0);
                    int kills = config.getInt("players." + key + ".kills", 0);
                    int rounds = config.getInt("players." + key + ".rounds", 0);
                    playerStats.put(uuid, new LeaderboardStats(uuid, name, wins, kills, rounds));
                } catch (IllegalArgumentException e) {
                    plugin.logGame("Invalid UUID in leaderboard stats: " + key);
                }
            }
        }
        plugin.logGame("Loaded leaderboard stats for " + playerStats.size() + " players");
    }

    public void saveStats() {
        FileConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, LeaderboardStats> entry : playerStats.entrySet()) {
            String path = "players." + entry.getKey().toString();
            LeaderboardStats stats = entry.getValue();
            config.set(path + ".name", stats.playerName());
            config.set(path + ".wins", stats.wins());
            config.set(path + ".kills", stats.kills());
            config.set(path + ".rounds", stats.roundsPlayed());
        }
        try {
            config.save(statsFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save leaderboard stats: " + e);
        }
    }

    private void loadConfig() {
        if (!configFile.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(configFile);
        if (config.contains("leaderboard.world")) {
            String worldName = config.getString("leaderboard.world");
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                double x = config.getDouble("leaderboard.x");
                double y = config.getDouble("leaderboard.y");
                double z = config.getDouble("leaderboard.z");
                leaderboardLocation = new Location(world, x, y, z);
                plugin.logGame("Loaded leaderboard location: " + worldName + " " + x + "," + y + "," + z);
            }
        }
        String type = config.getString("leaderboard.type", "wins");
        LeaderboardType loaded = LeaderboardType.byId(type);
        if (loaded != null) {
            currentType = loaded;
        }
    }

    public void saveConfig() {
        FileConfiguration config = new YamlConfiguration();
        if (leaderboardLocation != null) {
            World world = leaderboardLocation.getWorld();
            config.set("leaderboard.world", world != null ? world.getName() : "world");
            config.set("leaderboard.x", leaderboardLocation.getX());
            config.set("leaderboard.y", leaderboardLocation.getY());
            config.set("leaderboard.z", leaderboardLocation.getZ());
        }
        config.set("leaderboard.type", currentType.id());
        try {
            config.save(configFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save leaderboard config: " + e);
        }
    }

    public void setLeaderboardLocation(Location location, LeaderboardType type) {
        this.leaderboardLocation = location;
        this.currentType = type;
        saveConfig();
        updateDisplay();
        plugin.logGame("Leaderboard set at " + location.getBlockX() + "," + location.getBlockY() + ","
                + location.getBlockZ() + " type=" + type.id());
    }

    public Location getLeaderboardLocation() {
        return leaderboardLocation;
    }

    public LeaderboardType getCurrentType() {
        return currentType;
    }

    public void clearLeaderboard() {
        removeOldHolograms();
        leaderboardLocation = null;
        saveConfig();
        plugin.logGame("Leaderboard cleared.");
    }

    public void recordPlayerRound(UUID playerUuid, String playerName) {
        playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addRound();
    }

    public void recordPlayerWin(UUID playerUuid, String playerName) {
        playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addWin();
    }

    public void recordPlayerKills(UUID playerUuid, String playerName, int killCount) {
        if (killCount > 0) {
            playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName))
                    .addKills(killCount);
        }
    }

    public void setPlayerWins(UUID playerUuid, String playerName, int wins) {
        playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).setWins(wins);
    }

    public void setPlayerKills(UUID playerUuid, String playerName, int kills) {
        playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).setKills(kills);
    }

    public void setPlayerRounds(UUID playerUuid, String playerName, int rounds) {
        playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).setRoundsPlayed(rounds);
    }

    public void updateDisplay() {
        if (leaderboardLocation == null) {
            plugin.logGame("Leaderboard location not set, skipping display update");
            return;
        }
        removeOldHolograms();
        createHolograms();
    }

    private void removeOldHolograms() {
        for (ArmorStand hologram : displayHolograms) {
            hologram.remove();
        }
        displayHolograms.clear();
    }

    private void createHolograms() {
        if (leaderboardLocation == null) {
            return;
        }
        World world = leaderboardLocation.getWorld();
        if (world == null) {
            return;
        }

        List<LeaderboardStats> topPlayers = getTopPlayers(10);
        Location displayLoc = leaderboardLocation.clone().add(0, 2, 0);

        // Title
        ArmorStand titleStand = world.spawn(displayLoc, ArmorStand.class, stand -> {
            stand.setCustomName(currentType.displayName());
            stand.setCustomNameVisible(true);
            stand.setInvulnerable(true);
            stand.setVisible(false);
            stand.setGravity(false);
        });
        displayHolograms.add(titleStand);
        displayLoc.add(0, -0.3, 0);

        // Top 10 players
        int rank = 1;
        for (LeaderboardStats stats : topPlayers) {
            final String line;
            switch (currentType) {
                case WINS -> line = ChatColor.GOLD + "#" + rank + " " + ChatColor.WHITE + stats.playerName()
                        + ChatColor.GRAY + " - " + ChatColor.GOLD + stats.wins() + " wins";
                case KILLS -> line = ChatColor.RED + "#" + rank + " " + ChatColor.WHITE + stats.playerName()
                        + ChatColor.GRAY + " - " + ChatColor.RED + stats.kills() + " kills";
                case ROUNDS -> line = ChatColor.AQUA + "#" + rank + " " + ChatColor.WHITE + stats.playerName()
                        + ChatColor.GRAY + " - " + ChatColor.AQUA + stats.roundsPlayed() + " rounds";
                default -> line = "";
            }

            ArmorStand playerStand = world.spawn(displayLoc.clone(), ArmorStand.class, stand -> {
                stand.setCustomName(line);
                stand.setCustomNameVisible(true);
                stand.setInvulnerable(true);
                stand.setVisible(false);
                stand.setGravity(false);
            });
            displayHolograms.add(playerStand);
            displayLoc.add(0, -0.3, 0);
            rank++;
        }
    }

    private List<LeaderboardStats> getTopPlayers(int limit) {
        List<LeaderboardStats> stats = new ArrayList<>(playerStats.values());
        stats.sort((a, b) -> {
            switch (currentType) {
                case WINS -> {
                    return Integer.compare(b.wins(), a.wins());
                }
                case KILLS -> {
                    return Integer.compare(b.kills(), a.kills());
                }
                case ROUNDS -> {
                    return Integer.compare(b.roundsPlayed(), a.roundsPlayed());
                }
                default -> {
                    return 0;
                }
            }
        });
        return stats.subList(0, Math.min(limit, stats.size()));
    }
}
