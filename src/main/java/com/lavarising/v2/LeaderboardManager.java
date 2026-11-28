package com.lavarising.v2;

import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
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
      this.ensureDataFolder();
      this.loadStats();
      this.loadConfig();
   }

   private void ensureDataFolder() {
      if (!this.plugin.getDataFolder().exists()) {
         this.plugin.getDataFolder().mkdirs();
      }
   }

   public void loadStats() {
      this.playerStats.clear();
      if (this.statsFile.exists()) {
         YamlConfiguration config = YamlConfiguration.loadConfiguration(this.statsFile);
         if (config.contains("players")) {
            for (String key : config.getConfigurationSection("players").getKeys(false)) {
               try {
                  UUID uuid = UUID.fromString(key);
                  String name = config.getString("players." + key + ".name", "Unknown");
                  int wins = config.getInt("players." + key + ".wins", 0);
                  int kills = config.getInt("players." + key + ".kills", 0);
                  int deaths = config.getInt("players." + key + ".deaths", 0);
                  int rounds = config.getInt("players." + key + ".rounds", 0);
                  this.playerStats.put(uuid, new LeaderboardStats(uuid, name, wins, kills, deaths, rounds));
               } catch (IllegalArgumentException var10) {
                  this.plugin.logGame("Invalid UUID in leaderboard stats: " + key);
               }
            }
         }

         this.plugin.logGame("Loaded leaderboard stats for " + this.playerStats.size() + " players");
      }
   }

   public void saveStats() {
      YamlConfiguration config = new YamlConfiguration();

      for (Entry<UUID, LeaderboardStats> entry : this.playerStats.entrySet()) {
         String path = "players." + entry.getKey().toString();
         LeaderboardStats stats = entry.getValue();
         config.set(path + ".name", stats.playerName());
         config.set(path + ".wins", stats.wins());
         config.set(path + ".kills", stats.kills());
         config.set(path + ".deaths", stats.deaths());
         config.set(path + ".rounds", stats.roundsPlayed());
      }

      try {
         config.save(this.statsFile);
      } catch (Exception var6) {
         this.plugin.getLogger().warning("Failed to save leaderboard stats: " + var6);
      }
   }

   private void loadConfig() {
      if (this.configFile.exists()) {
         this.leaderboards.clear();
         YamlConfiguration config = YamlConfiguration.loadConfiguration(this.configFile);
         String worldName;
         World world;
         if (config.contains("leaderboard.world") && (world = Bukkit.getWorld(worldName = config.getString("leaderboard.world"))) != null) {
            double x = config.getDouble("leaderboard.x");
            double y = config.getDouble("leaderboard.y");
            double z = config.getDouble("leaderboard.z");
            String type = config.getString("leaderboard.type", "wins");
            LeaderboardType leaderboardType = LeaderboardType.byId(type);
            if (leaderboardType != null) {
               Location loc = this.normalizeLocation(new Location(world, x, y, z));
               this.leaderboards.put(loc, leaderboardType);
               this.plugin.logGame("Loaded leaderboard: " + worldName + " " + x + "," + y + "," + z + " (" + type + ")");
            }
         }

         if (config.contains("leaderboards")) {
            for (String key : config.getConfigurationSection("leaderboards").getKeys(false)) {
               String worldName2 = config.getString("leaderboards." + key + ".world");
               World world2 = Bukkit.getWorld(worldName2);
               if (world2 != null) {
                  double x = config.getDouble("leaderboards." + key + ".x");
                  double y = config.getDouble("leaderboards." + key + ".y");
                  double z = config.getDouble("leaderboards." + key + ".z");
                  String type = config.getString("leaderboards." + key + ".type", "wins");
                  LeaderboardType leaderboardType = LeaderboardType.byId(type);
                  if (leaderboardType != null) {
                     Location loc = this.normalizeLocation(new Location(world2, x, y, z));
                     this.leaderboards.put(loc, leaderboardType);
                     this.plugin.logGame("Loaded leaderboard: " + worldName2 + " " + x + "," + y + "," + z + " (" + type + ")");
                  }
               }
            }
         }
      }
   }

   public void reloadLeaderboards() {
      this.removeOldHolograms();
      this.leaderboards.clear();
      this.loadConfig();
      this.updateDisplay();
   }

   public void saveConfig() {
      YamlConfiguration config = new YamlConfiguration();
      int index = 0;

      for (Entry<Location, LeaderboardType> entry : this.leaderboards.entrySet()) {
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
         config.save(this.configFile);
      } catch (Exception var9) {
         this.plugin.getLogger().warning("Failed to save leaderboard config: " + var9);
      }
   }

   public Location getLeaderboardLocation() {
      return this.leaderboards.keySet().stream().findFirst().orElse(null);
   }

   public LeaderboardType getCurrentType() {
      Location loc = this.getLeaderboardLocation();
      return loc != null ? this.leaderboards.get(loc) : LeaderboardType.WINS;
   }

   public void clearLeaderboard() {
      this.removeOldHolograms();
      this.leaderboards.clear();
      this.saveConfig();
      this.plugin.logGame("All leaderboards cleared.");
   }

   public void resetStats() {
      int resetCount = this.playerStats.size();
      this.playerStats.clear();
      this.saveStats();
      this.updateDisplay();
      this.plugin.logGame("Reset leaderboard stats for " + resetCount + " players.");
   }

   public void setLeaderboardLocation(Location location, LeaderboardType type) {
      this.addOrReplaceLeaderboard(location, type, "Set");
   }

   public void addLeaderboard(Location location, LeaderboardType type) {
      this.addOrReplaceLeaderboard(location, type, "Added");
   }

   private void addOrReplaceLeaderboard(Location location, LeaderboardType type, String action) {
      Location storedLocation = this.normalizeLocation(location);
      this.leaderboards.put(storedLocation, type);
      this.saveConfig();
      this.plugin
         .logGame(action + " leaderboard (" + type.displayName() + ") at " + storedLocation.getX() + "," + storedLocation.getY() + "," + storedLocation.getZ());
      this.updateDisplay();
   }

   public void listLeaderboards(CommandSender sender) {
      if (this.leaderboards.isEmpty()) {
         sender.sendMessage(ChatColor.YELLOW + "No leaderboards exist.");
      } else {
         sender.sendMessage("" + ChatColor.GOLD + ChatColor.BOLD + "=== Leaderboards ===");
         int index = 1;

         for (Entry<Location, LeaderboardType> entry : this.leaderboards.entrySet()) {
            Location loc = entry.getKey();
            LeaderboardType type = entry.getValue();
            World world = loc.getWorld();
            String worldName = world != null ? world.getName() : "unknown";
            sender.sendMessage(
               ChatColor.YELLOW
                  + "#"
                  + index
                  + " "
                  + ChatColor.WHITE
                  + type.displayName()
                  + ChatColor.GRAY
                  + " at "
                  + ChatColor.AQUA
                  + worldName
                  + ChatColor.GRAY
                  + " ("
                  + ChatColor.WHITE
                  + (int)loc.getX()
                  + ", "
                  + (int)loc.getY()
                  + ", "
                  + (int)loc.getZ()
                  + ChatColor.GRAY
                  + ")"
            );
            index++;
         }
      }
   }

   public void recordPlayerRound(UUID playerUuid, String playerName) {
      this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addRound();
   }

   public void recordPlayerWin(UUID playerUuid, String playerName) {
      this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addWin();
   }

   public void recordPlayerKills(UUID playerUuid, String playerName, int killCount) {
      if (killCount > 0) {
         this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addKills(killCount);
      }
   }

   public void recordPlayerDeath(UUID playerUuid, String playerName) {
      this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).addDeath();
   }

   public void setPlayerWins(UUID playerUuid, String playerName, int wins) {
      this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).setWins(wins);
   }

   public void setPlayerKills(UUID playerUuid, String playerName, int kills) {
      this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).setKills(kills);
   }

   public void setPlayerRounds(UUID playerUuid, String playerName, int rounds) {
      this.playerStats.computeIfAbsent(playerUuid, k -> new LeaderboardStats(playerUuid, playerName)).setRoundsPlayed(rounds);
   }

   public void updateDisplay() {
      this.removeOldHolograms();

      for (Entry<Location, LeaderboardType> entry : this.leaderboards.entrySet()) {
         this.createHolograms(entry.getKey(), entry.getValue());
      }
   }

   public void removeDisplay() {
      this.removeOldHolograms();
   }

   private void removeOldHolograms() {
      for (String hologramName : this.displayHolograms.values()) {
         this.removeHologram(hologramName);
      }

      this.displayHolograms.clear();
   }

   private void createHolograms(Location displayLoc, LeaderboardType type) {
      Location hologramLocation = displayLoc.clone();
      World world = hologramLocation.getWorld();
      if (world == null) {
         this.plugin.logGame("World is null for leaderboard at " + displayLoc);
      } else {
         List<String> lines = this.buildLines(type);
         String hologramName = this.hologramName(displayLoc);

         try {
            if (DHAPI.getHologram(hologramName) != null) {
               DHAPI.removeHologram(hologramName);
            }

            Hologram hologram = DHAPI.createHologram(hologramName, hologramLocation, false, lines);
            hologram.setAlwaysFacePlayer(true);
            hologram.updateAll();
            this.displayHolograms.put(displayLoc.clone(), hologramName);
         } catch (IllegalArgumentException var8) {
            this.plugin.getLogger().warning("Failed to create DecentHolograms leaderboard " + hologramName + ": " + var8.getMessage());
         }
      }
   }

   private List<String> buildLines(LeaderboardType type) {
      ArrayList<String> lines = new ArrayList<>();
      List<LeaderboardStats> topPlayers = this.getTopPlayers(10, type);
      lines.add(type.displayName());
      int rank = 1;

      for (LeaderboardStats stats : topPlayers) {
         switch (type) {
            case WINS:
               lines.add(
                  ChatColor.GOLD + "#" + rank + " " + ChatColor.WHITE + stats.playerName() + ChatColor.GRAY + " - " + ChatColor.GOLD + stats.wins() + " wins"
               );
               break;
            case KILLS:
               lines.add(
                  ChatColor.RED + "#" + rank + " " + ChatColor.WHITE + stats.playerName() + ChatColor.GRAY + " - " + ChatColor.RED + stats.kills() + " kills"
               );
               break;
            case ROUNDS:
               lines.add(
                  ChatColor.AQUA
                     + "#"
                     + rank
                     + " "
                     + ChatColor.WHITE
                     + stats.playerName()
                     + ChatColor.GRAY
                     + " - "
                     + ChatColor.AQUA
                     + stats.roundsPlayed()
                     + " rounds"
               );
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
      } catch (IllegalArgumentException var3) {
         this.plugin.getLogger().warning("Failed to remove DecentHolograms leaderboard " + hologramName + ": " + var3.getMessage());
      }
   }

   private String hologramName(Location location) {
      World world = location.getWorld();
      String worldName = world != null ? world.getName() : "world";
      String source = worldName + ":" + location.getX() + ":" + location.getY() + ":" + location.getZ();
      return "lavarising_lb_" + UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
   }

   private Location normalizeLocation(Location location) {
      Location copy = location.clone();
      copy.setYaw(0.0F);
      copy.setPitch(0.0F);
      return copy;
   }

   private List<LeaderboardStats> getTopPlayers(int limit, LeaderboardType type) {
      ArrayList<LeaderboardStats> stats = new ArrayList<>(this.playerStats.values());
      stats.sort((a, b) -> {
         switch (type) {
            case WINS:
               return Integer.compare(b.wins(), a.wins());
            case KILLS:
               return Integer.compare(b.kills(), a.kills());
            case ROUNDS:
               return Integer.compare(b.roundsPlayed(), a.roundsPlayed());
            default:
               return 0;
         }
      });
      return stats.stream().limit(limit).toList();
   }

   public int getTotalLeaderboards() {
      return this.leaderboards.size();
   }
}
