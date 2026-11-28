package com.lavarising.v2;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Difficulty;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Biome;
import org.bukkit.configuration.file.FileConfiguration;

public final class LavaConfig {
   private final boolean consoleLogging;
   private final int autoResetWorldAfterGames;
   private final LavaConfig.Lobby lobby;
   private final LavaConfig.Start start;
   private final LavaConfig.Round round;
   private final EnumMap<LavaPhase, Double> lavaSpeeds;
   private final LavaConfig.Deathmatch deathmatch;
   private final LavaConfig.Celebration celebration;
   private final LavaConfig.ArenaSelectionSettings arenaSelection;
   private final LavaConfig.Performance performance;
   private final LavaConfig.BuildLimits buildLimits;

   private LavaConfig(
      boolean consoleLogging,
      int autoResetWorldAfterGames,
      LavaConfig.Lobby lobby,
      LavaConfig.Start start,
      LavaConfig.Round round,
      EnumMap<LavaPhase, Double> lavaSpeeds,
      LavaConfig.Deathmatch deathmatch,
      LavaConfig.Celebration celebration,
      LavaConfig.ArenaSelectionSettings arenaSelection,
      LavaConfig.Performance performance,
      LavaConfig.BuildLimits buildLimits
   ) {
      this.consoleLogging = consoleLogging;
      this.autoResetWorldAfterGames = autoResetWorldAfterGames;
      this.lobby = lobby;
      this.start = start;
      this.round = round;
      this.lavaSpeeds = lavaSpeeds;
      this.deathmatch = deathmatch;
      this.celebration = celebration;
      this.arenaSelection = arenaSelection;
      this.performance = performance;
      this.buildLimits = buildLimits;
   }

   public static LavaConfig load(FileConfiguration config) {
      boolean consoleLogging = config.getBoolean("logging.console", true);
      int autoResetWorldAfterGames = Math.max(0, config.getInt("autoResetWorldAfterGames", 20));
      LavaConfig.Lobby lobby = new LavaConfig.Lobby(
         config.getString("lobby.world", "lobby"),
         sanitizeNamespace(config.getString("lobby.namespace", "cr_lava")),
         config.getDouble("lobby.x", 0.5),
         config.getDouble("lobby.y", 65.0),
         config.getDouble("lobby.z", 0.5),
         (float)config.getDouble("lobby.yaw", 0.0),
         (float)config.getDouble("lobby.pitch", 0.0),
         config.getBoolean("lobby.configured", false)
      );
      LavaConfig.Start start = new LavaConfig.Start(
         clamp(config.getInt("start.minPlayers", 5), 1, 200),
         config.getBoolean("start.publicStartWhenNoAdminOnline", true),
         clamp(config.getInt("start.countdownSeconds", 30), 3, 60),
         config.getBoolean("start.gamemodeVote", false),
         clamp(config.getInt("start.voteSeconds", 15), 3, 120),
         config.getBoolean("start.showPlayerCountActionBar", true)
      );
      int startLavaY = clamp(config.getInt("round.startLavaY", -64), -256, 319);
      int maxLavaY = clamp(config.getInt("round.maxLavaY", 319), startLavaY + 1, 319);
      int deathmatchStartY = clamp(config.getInt("round.deathmatchStartY", 314), startLavaY + 1, maxLavaY);
      int pvpEnableY = clamp(config.getInt("round.pvpEnableY", 60), startLavaY, maxLavaY);
      Material defaultBlock = material(config.getString("round.defaultBlock", "DIRT"), Material.DIRT);
      Material sandBlock = material(config.getString("round.sandMayhemBlock", "SAND"), Material.SAND);
      LavaConfig.Round round = new LavaConfig.Round(
         config.getString("round.world", "world"),
         clamp(config.getInt("round.arenaDiameter", 100), 32, 2000),
         clamp(config.getInt("round.minSpawnY", 60), -64, 300),
         startLavaY,
         maxLavaY,
         deathmatchStartY,
         pvpEnableY,
         clamp(config.getInt("round.killClaimTime", 20), 0, 300),
         difficulty(config.getString("round.countdownDifficulty", "PEACEFUL"), Difficulty.PEACEFUL),
         difficulty(config.getString("round.surfaceDifficulty", "EASY"), Difficulty.EASY),
         config.getBoolean("round.giveBlocks", true),
         clamp(config.getInt("round.blockGiveRate", 16), 0, 2304),
         clamp(config.getInt("round.maxGivenBlocks", 256), 0, 2304),
         clamp(config.getInt("round.sandMayhemChance", 10), 0, 100),
         clamp(config.getInt("round.villageStartChance", 10), 0, 100),
         defaultBlock,
         sandBlock,
         config.getBoolean("round.milestoneMessages", true),
         milestoneMessages(config),
         config.getBoolean("round.sounds", true),
         config.getBoolean("round.clearItemsOnLavaRise", false),
         config.getBoolean("round.phaseTitles", true)
      );
      EnumMap<LavaPhase, Double> lavaSpeeds = new EnumMap<>(LavaPhase.class);

      for (LavaPhase phase : LavaPhase.values()) {
         double defaultSpeed = phase == LavaPhase.DEATHMATCH_TO_TOP
            ? 10.0
            : (phase != LavaPhase.Y60_TO_Y100 && phase != LavaPhase.Y100_TO_DEATHMATCH ? 2.0 : 1.0);
         double legacy = config.getDouble("lava.speeds." + phase.configKey(), defaultSpeed);
         double speed = config.getDouble("round.phase." + (phase.ordinal() + 1), legacy);
         lavaSpeeds.put(phase, clamp(speed, 0.05, 600.0));
      }

      LavaConfig.Deathmatch deathmatch = new LavaConfig.Deathmatch(
         clamp(config.getInt("deathmatch.borderRadius", 1), 1, 500),
         clamp(config.getInt("deathmatch.borderShrinkSeconds", 300), 1, 3600),
         config.getBoolean("deathmatch.borderDamage", true)
      );
      String celebrationWorld = config.getString("celebration.world", lobby.world());
      if (celebrationWorld == null || celebrationWorld.isBlank()) {
         celebrationWorld = lobby.world();
      }

      LavaConfig.Celebration celebration = new LavaConfig.Celebration(
         clamp(config.getInt("celebration.seconds", 15), 1, 120),
         clamp(config.getInt("celebration.fireworkIntervalTicks", 20), 1, 200),
         clamp(config.getInt("celebration.minFireworks", 1), 1, 8),
         clamp(config.getInt("celebration.maxFireworks", 3), 1, 32),
         config.getBoolean("celebration.lobbyCelebration", true),
         config.getBoolean("celebration.keepCelebrationNPC", false),
         celebrationWorld,
         config.getBoolean("celebration.configured", false),
         config.getDouble("celebration.x", lobby.x()),
         config.getDouble("celebration.y", lobby.y()),
         config.getDouble("celebration.z", lobby.z()),
         (float)config.getDouble("celebration.yaw", lobby.yaw()),
         (float)config.getDouble("celebration.pitch", lobby.pitch())
      );
      LavaConfig.ArenaSelectionSettings arenaSelection = new LavaConfig.ArenaSelectionSettings(
         clamp(config.getInt("arenaSelection.minDistanceFromLobby", 512), 0, 50000),
         clamp(config.getInt("arenaSelection.minDistanceFromUsedArenas", 512), 0, 50000),
         clamp(config.getInt("arenaSelection.searchMinRadius", 700), 0, 100000),
         clamp(config.getInt("arenaSelection.searchMaxRadius", 5000), 1, 200000),
         clamp(config.getInt("arenaSelection.maxAttempts", 96), 1, 2000),
         clamp(config.getInt("arenaSelection.treeCheckRadius", 32), 0, 256),
         clamp(config.getInt("arenaSelection.villageSearchRadiusChunks", 320), 1, 2000),
         clamp(config.getInt("arenaSelection.villageSearchAttempts", 12), 0, 200),
         config.getBoolean("arenaSelection.biomeWhitelistEnabled", true),
         biomes(config.getStringList("arenaSelection.biomeWhitelist"))
      );
      LavaConfig.Performance performance = new LavaConfig.Performance(
         config.getBoolean("performance.forceLoadArenaChunks", true),
         clamp(config.getInt("performance.forceLoadedChunkRadius", 4), 0, 32),
         clamp(config.getInt("performance.lavaChunksPerTick", 2), 1, 64),
         clamp(config.getDouble("performance.fastLavaSpeedThreshold", 0.15), 0.0, 5.0),
         clamp(config.getInt("performance.fastLavaChunksPerTick", 256), 1, 2048),
         clamp(config.getInt("performance.integrityChunksPerTick", 1), 1, 64),
         clamp(config.getInt("performance.integrityVerticalBatch", 24), 1, 384)
      );
      LavaConfig.BuildLimits buildLimits = new LavaConfig.BuildLimits(
         config.getBoolean("buildLimits.enabled", true),
         clamp(config.getInt("buildLimits.lockY", 160), -64, 319),
         clamp(config.getInt("buildLimits.unlockWhenLavaY", 60), -64, 319),
         clamp(config.getInt("buildLimits.warningY", 200), -64, 319)
      );
      return new LavaConfig(
         consoleLogging,
         autoResetWorldAfterGames,
         lobby,
         start,
         round,
         lavaSpeeds,
         deathmatch,
         celebration.normalized(),
         arenaSelection.normalized(),
         performance,
         buildLimits
      );
   }

   public boolean consoleLogging() {
      return this.consoleLogging;
   }

   public int autoResetWorldAfterGames() {
      return this.autoResetWorldAfterGames;
   }

   public LavaConfig.Lobby lobby() {
      return this.lobby;
   }

   public LavaConfig.Start start() {
      return this.start;
   }

   public LavaConfig.Round round() {
      return this.round;
   }

   public double lavaSpeed(LavaPhase phase) {
      return this.lavaSpeeds.getOrDefault(phase, 2.0);
   }

   public LavaConfig.Deathmatch deathmatch() {
      return this.deathmatch;
   }

   public LavaConfig.Celebration celebration() {
      return this.celebration;
   }

   public LavaConfig.ArenaSelectionSettings arenaSelection() {
      return this.arenaSelection;
   }

   public LavaConfig.Performance performance() {
      return this.performance;
   }

   public LavaConfig.BuildLimits buildLimits() {
      return this.buildLimits;
   }

   private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
   }

   private static long clamp(long value, long min, long max) {
      return Math.max(min, Math.min(max, value));
   }

   private static double clamp(double value, double min, double max) {
      return !Double.isFinite(value) ? min : Math.max(min, Math.min(max, value));
   }

   private static Difficulty difficulty(String raw, Difficulty fallback) {
      if (raw == null) {
         return fallback;
      } else {
         try {
            return Difficulty.valueOf(raw.trim().toUpperCase(Locale.ROOT));
         } catch (IllegalArgumentException var3) {
            return fallback;
         }
      }
   }

   private static String sanitizeNamespace(String raw) {
      if (raw != null && !raw.isBlank()) {
         String cleaned = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
         return cleaned.isEmpty() ? "cr_lava" : cleaned;
      } else {
         return "cr_lava";
      }
   }

   private static Material material(String raw, Material fallback) {
      if (raw == null) {
         return fallback;
      } else {
         Material material = Material.matchMaterial(raw.trim());
         return material != null && material.isBlock() ? material : fallback;
      }
   }

   private static Set<Biome> biomes(List<String> rawBiomes) {
      HashSet<Biome> parsed = new HashSet<>();

      for (String rawBiome : rawBiomes) {
         if (rawBiome != null && !rawBiome.isBlank()) {
            try {
               parsed.add(Biome.valueOf(rawBiome.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException var5) {
            }
         }
      }

      if (parsed.isEmpty()) {
         Collections.addAll(parsed, Biome.FOREST, Biome.BIRCH_FOREST, Biome.OLD_GROWTH_BIRCH_FOREST, Biome.FLOWER_FOREST, Biome.PLAINS, Biome.SUNFLOWER_PLAINS);
      }

      return Set.copyOf(parsed);
   }

   private static Map<LavaPhase, String> milestoneMessages(FileConfiguration config) {
      EnumMap<LavaPhase, String> messages = new EnumMap<>(LavaPhase.class);
      messages.put(LavaPhase.Y0_TO_Y60, config.getString("round.milestones.y0", "{white}{bold}Y=0 {gray}Lava is rising out of the caves.{rate}"));
      messages.put(LavaPhase.Y60_TO_Y100, config.getString("round.milestones.y60", "{green}{bold}Y=60 {green}Lava reached the surface - PVP is now ON!{rate}"));
      messages.put(LavaPhase.Y100_TO_DEATHMATCH, config.getString("round.milestones.y100", "{red}{bold}Y=100 {gray}Lava is climbing into the sky.{rate}"));
      messages.put(LavaPhase.DEATHMATCH_TO_TOP, config.getString("round.milestones.deathmatch", "{dark_red}{bold}DEATHMATCH {red}The border is closing in!"));
      return Map.copyOf(messages);
   }

   public record ArenaSelectionSettings(
      int minDistanceFromLobby,
      int minDistanceFromUsedArenas,
      int searchMinRadius,
      int searchMaxRadius,
      int maxAttempts,
      int treeCheckRadius,
      int villageSearchRadiusChunks,
      int villageSearchAttempts,
      boolean biomeWhitelistEnabled,
      Set<Biome> biomeWhitelist
   ) {
      LavaConfig.ArenaSelectionSettings normalized() {
         return new LavaConfig.ArenaSelectionSettings(
            this.minDistanceFromLobby,
            this.minDistanceFromUsedArenas,
            Math.min(this.searchMinRadius, this.searchMaxRadius),
            Math.max(this.searchMinRadius + 1, this.searchMaxRadius),
            this.maxAttempts,
            this.treeCheckRadius,
            this.villageSearchRadiusChunks,
            this.villageSearchAttempts,
            this.biomeWhitelistEnabled,
            this.biomeWhitelist
         );
      }
   }

   public record BuildLimits(boolean enabled, int lockY, int unlockWhenLavaY, int warningY) {
   }

   public record Celebration(
      int seconds,
      int fireworkIntervalTicks,
      int minFireworks,
      int maxFireworks,
      boolean lobbyCelebration,
      boolean keepCelebrationNPC,
      String world,
      boolean configured,
      double x,
      double y,
      double z,
      float yaw,
      float pitch
   ) {
      LavaConfig.Celebration normalized() {
         return new LavaConfig.Celebration(
            this.seconds,
            this.fireworkIntervalTicks,
            this.minFireworks,
            Math.max(this.minFireworks, this.maxFireworks),
            this.lobbyCelebration,
            this.keepCelebrationNPC,
            this.world,
            this.configured,
            this.x,
            this.y,
            this.z,
            this.yaw,
            this.pitch
         );
      }
   }

   public record Deathmatch(int borderRadius, int borderShrinkSeconds, boolean borderDamage) {
      public int borderDiameter() {
         return Math.max(2, this.borderRadius * 2);
      }
   }

   public record Lobby(String world, String namespace, double x, double y, double z, float yaw, float pitch, boolean configured) {
      public NamespacedKey dimensionKey() {
         String value = this.world.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
         return new NamespacedKey(this.namespace, value.isEmpty() ? "lobby" : value);
      }
   }

   public record Performance(
      boolean forceLoadArenaChunks,
      int forceLoadedChunkRadius,
      int lavaChunksPerTick,
      double fastLavaSpeedThreshold,
      int fastLavaChunksPerTick,
      int integrityChunksPerTick,
      int integrityVerticalBatch
   ) {
   }

   public record Round(
      String world,
      int arenaDiameter,
      int minSpawnY,
      int startLavaY,
      int maxLavaY,
      int deathmatchStartY,
      int pvpEnableY,
      int killClaimTime,
      Difficulty countdownDifficulty,
      Difficulty surfaceDifficulty,
      boolean giveBlocks,
      int blockGiveRate,
      int maxGivenBlocks,
      int sandMayhemChance,
      int villageStartChance,
      Material defaultBlock,
      Material sandMayhemBlock,
      boolean milestoneMessages,
      Map<LavaPhase, String> milestoneMessageTemplates,
      boolean sounds,
      boolean clearItemsOnLavaRise,
      boolean phaseTitles
   ) {
   }

   public record Start(
      int minPlayers, boolean publicStartWhenNoAdminOnline, int countdownSeconds, boolean gamemodeVote, int voteSeconds, boolean showPlayerCountActionBar
   ) {
   }
}
