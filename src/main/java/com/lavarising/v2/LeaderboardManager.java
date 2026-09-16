package com.lavarising.v2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public class LeaderboardManager {
    private static final String HOLOGRAM_PREFIX = "lavarising_lb_";
    private static final int DISPLAY_LIMIT = 10;

    private final LavaRisingPlugin plugin;
    private final Map<UUID, LeaderboardStats> playerStats = new HashMap<>();
    private final File statsFile;
    private final File configFile;
    private final Map<Location, LeaderboardType> leaderboards = new LinkedHashMap<>();
    private final Map<Location, String> displayHolograms = new HashMap<>();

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
                    int deaths = config.getInt("players." + key + ".deaths", 0);
                    int rounds = config.getInt("players." + key + ".rounds", 0);
                    playerStats.put(uuid, new LeaderboardStats(uuid, name, wins, kills, deaths, rounds));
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
            config.set(path + ".deaths", stats.deaths());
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
        leaderboards.clear();
        FileConfiguration config = YamlConfiguration.loadConfiguration(configFile);

        // Support legacy single leaderboard format
        if (config.contains("leaderboard.world")) {
            String worldName = config.getString("leaderboard.world");
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                double x = config.getDouble("leaderboard.x");
                double y = config.getDouble("leaderboard.y");
                double z = config.getDouble("leaderboard.z");
                String type = config.getString("leaderboard.type", "wins");
                LeaderboardType leaderboardType = LeaderboardType.byId(type);
                if (leaderboardType != null) {
                    Location loc = normalizeLocation(new Location(world, x, y, z));
                    leaderboards.put(loc, leaderboardType);
                    plugin.logGame("Loaded leaderboard: " + worldName + " " + x + "," + y + "," + z + " (" + type + ")");
                }
            }
        }

        // Load multiple leaderboards
        if (config.contains("leaderboards")) {
            for (String key : config.getConfigurationSection("leaderboards").getKeys(false)) {
                String worldName = config.getString("leaderboards." + key + ".world");
                World world = Bukkit.getWorld(worldName);
                if (world != null) {
                    double x = config.getDouble("leaderboards." + key + ".x");
                    double y = config.getDouble("leaderboards." + key + ".y");
                    double z = config.getDouble("leaderboards." + key + ".z");
                    String type = config.getString("leaderboards." + key + ".type", "wins");
                    LeaderboardType leaderboardType = LeaderboardType.byId(type);
                    if (leaderboardType != null) {
                        Location loc = normalizeLocation(new Location(world, x, y, z));
                        leaderboards.put(loc, leaderboardType);
                        plugin.logGame("Loaded leaderboard: " + worldName + " " + x + "," + y + "," + z + " (" + type + ")");
                    }
                }
            }
        }
    }

    public void reloadLeaderboards() {
        removeOldHolograms();
        leaderboards.clear();
        loadConfig();
        updateDisplay();
    }

    public void saveConfig() {
        FileConfiguration config = new YamlConfiguration();
        int index = 0;
        for (Map.Entry<Location, LeaderboardType> entry : leaderboards.entrySet()) {
            Location loc = entry.getKey();
            LeaderboardType type = entry.getValue();
            World world = loc.getWorld();
            String path = "leaderboards." + index;
            config.set(path + ".world", world != null ? world.getName() : "world");
            config.set(path + ".x", loc.getX());
            config.set(path + ".y", loc.getY());
            config.set(path + ".z", loc.getZ());
            config.set(path + ".type", type.id());
            index++;
        }
        try {
            config.save(configFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save leaderboard config: " + e);
        }
    }

    public Location getLeaderboardLocation() {
        return leaderboards.keySet().stream().findFirst().orElse(null);
    }

    public LeaderboardType getCurrentType() {
        Location loc = getLeaderboardLocation();
        return loc != null ? leaderboards.get(loc) : LeaderboardType.WINS;
    }

    public void clearLeaderboard() {
        removeOldHolograms();
        leaderboards.clear();
        saveConfig();
        plugin.logGame("All leaderboards cleared.");
    }

    public void setLeaderboardLocation(Location location, LeaderboardType type) {
        addOrReplaceLeaderboard(location, type, "Set");
    }

    public void addLeaderboard(Location location, LeaderboardType type) {
        addOrReplaceLeaderboard(location, type, "Added");
    }

    private void addOrReplaceLeaderboard(Location location, LeaderboardType type, String action) {
        Location storedLocation = normalizeLocation(location);
        leaderboards.put(storedLocation, type);
        saveConfig();
        plugin.logGame(action + " leaderboard (" + type.displayName() + ") at "
                + storedLocation.getX() + "," + storedLocation.getY() + "," + storedLocation.getZ());
        updateDisplay();
    }

    public void listLeaderboards(CommandSender sender) {
        if (leaderboards.isEmpty()) {
            sender.sendMessage(ChatColor.YELLOW + "No leaderboards exist.");
            return;
        }
        sender.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "=== Leaderboards ===");
        int index = 1;
        for (Map.Entry<Location, LeaderboardType> entry : leaderboards.entrySet()) {
            Location loc = entry.getKey();
            LeaderboardType type = entry.getValue();
            World world = loc.getWorld();
            String worldName = world != null ? world.getName() : "unknown";
            sender.sendMessage(ChatColor.YELLOW + "#" + index + " " + ChatColor.WHITE + type.displayName()
                    + ChatColor.GRAY + " at " + ChatColor.AQUA + worldName
                    + ChatColor.GRAY + " (" + ChatColor.WHITE
                    + (int)loc.getX() + ", " + (int)loc.getY() + ", " + (int)loc.getZ()
                    + ChatColor.GRAY + ")");
            index++;
        }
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

    public void recordPlayerDeath(UUID playerUuid, String playerName) {
        playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addDeath();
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
        removeOldHolograms();
        for (Map.Entry<Location, LeaderboardType> entry : leaderboards.entrySet()) {
            createHolograms(entry.getKey(), entry.getValue());
        }
    }

    public void removeDisplay() {
        removeOldHolograms();
    }

    private void removeOldHolograms() {
        for (String hologramName : displayHolograms.values()) {
            removeHologram(hologramName);
        }
        displayHolograms.clear();
    }

    private void createHolograms(Location displayLoc, LeaderboardType type) {
        Location hologramLocation = displayLoc.clone();
        World world = hologramLocation.getWorld();
        if (world == null) {
            plugin.logGame("World is null for leaderboard at " + displayLoc);
            return;
        }

        List<String> lines = buildLines(type);
        String hologramName = hologramName(displayLoc);

        try {
            if (DHAPI.getHologram(hologramName) != null) {
                DHAPI.removeHologram(hologramName);
            }
            Hologram hologram = DHAPI.createHologram(hologramName, hologramLocation, false, lines);
            hologram.setAlwaysFacePlayer(true);
            hologram.updateAll();
            displayHolograms.put(displayLoc.clone(), hologramName);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Failed to create DecentHolograms leaderboard " + hologramName + ": " + ex.getMessage());
        }
    }

    private List<String> buildLines(LeaderboardType type) {
        List<String> lines = new ArrayList<>();
        List<LeaderboardStats> topPlayers = getTopPlayers(DISPLAY_LIMIT, type);

        lines.add(type.displayName());
        int rank = 1;
        for (LeaderboardStats stats : topPlayers) {
            switch (type) {
                case WINS -> lines.add(ChatColor.GOLD + "#" + rank + " " + ChatColor.WHITE + stats.playerName()
                        + ChatColor.GRAY + " - " + ChatColor.GOLD + stats.wins() + " wins");
                case KILLS -> lines.add(ChatColor.RED + "#" + rank + " " + ChatColor.WHITE + stats.playerName()
                        + ChatColor.GRAY + " - " + ChatColor.RED + stats.kills() + " kills");
                case ROUNDS -> lines.add(ChatColor.AQUA + "#" + rank + " " + ChatColor.WHITE + stats.playerName()
                        + ChatColor.GRAY + " - " + ChatColor.AQUA + stats.roundsPlayed() + " rounds");
            }
            rank++;
        }

        if (topPlayers.isEmpty()) {
            lines.add(ChatColor.GRAY + "No stats yet");
        }
        return lines;
    }

    private void removeHologram(String hologramName) {
        try {
            if (DHAPI.getHologram(hologramName) != null) {
                DHAPI.removeHologram(hologramName);
            }
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Failed to remove DecentHolograms leaderboard " + hologramName + ": " + ex.getMessage());
        }
    }

    private String hologramName(Location location) {
        World world = location.getWorld();
        String worldName = world != null ? world.getName() : "world";
        String source = worldName + ":" + location.getX() + ":" + location.getY() + ":" + location.getZ();
        return HOLOGRAM_PREFIX + UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
    }

    private Location normalizeLocation(Location location) {
        Location copy = location.clone();
        copy.setYaw(0.0F);
        copy.setPitch(0.0F);
        return copy;
    }

    private List<LeaderboardStats> getTopPlayers(int limit, LeaderboardType type) {
        List<LeaderboardStats> stats = new ArrayList<>(playerStats.values());
        stats.sort((a, b) -> {
            switch (type) {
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
        return stats.stream().limit(limit).toList();
    }

    public int getTotalLeaderboards() {
        return leaderboards.size();
    }
}
