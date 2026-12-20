package com.lavarising.v2;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class LavaRisingPlugin extends JavaPlugin {
   private LavaConfig settings;
   private ArenaStore arenaStore;
   private LobbyWorldService lobbyWorldService;
   private GamemodeService gamemodeService;
   private ArenaService arenaService;
   private GameManager gameManager;
   private LeaderboardManager leaderboardManager;
   private CelebrationNpcManager celebrationNpcManager;
   private ArenaLocationCache arenaLocationCache;
   private LuckyFeatures luckyFeatures;
   private long lastConfigModified = 0L;
   private static final String GLOBAL_CHAT_MAGIC = "COSMIQ_CHAT";
   private static final int LAVA_ANNOUNCEMENT_PROTOCOL_VERSION = 5;

   public void onEnable() {
      this.saveDefaultConfig();
      this.reloadConfig();
      this.migrateConfig();
      this.settings = LavaConfig.load(this.getConfig());
      this.arenaStore = new ArenaStore(this);
      this.arenaStore.load();
      this.lobbyWorldService = new LobbyWorldService(this);
      this.gamemodeService = new GamemodeService(this);
      this.gamemodeService.load();
      VoteGuiLayout.setActive(VoteGuiLayout.load(new File(this.getDataFolder(), "vote-gui.yml")));
      this.arenaService = new ArenaService(this, this.arenaStore);
      this.gameManager = new GameManager(this, this.arenaService, this.arenaStore);
      this.leaderboardManager = new LeaderboardManager(this);
      this.celebrationNpcManager = new CelebrationNpcManager(this);
      this.arenaLocationCache = new ArenaLocationCache(this);
      LavaCommand lavaCommand = new LavaCommand(this);
      PluginCommand command = this.getCommand("lava");
      if (command != null) {
         command.setExecutor(lavaCommand);
         command.setTabCompleter(lavaCommand);
      }

      PluginCommand startCommand;
      if ((startCommand = this.getCommand("start")) != null) {
         startCommand.setExecutor(lavaCommand);
         startCommand.setTabCompleter(lavaCommand);
      }

      PluginCommand adminCommand;
      if ((adminCommand = this.getCommand("admin")) != null) {
         adminCommand.setExecutor(lavaCommand);
         adminCommand.setTabCompleter(lavaCommand);
      }

      this.getServer().getMessenger().registerOutgoingPluginChannel(this, "cosmiq:chat");
      this.getServer().getPluginManager().registerEvents(new GameListener(this), this);
      this.luckyFeatures = new LuckyFeatures(this);
      this.getServer().getPluginManager().registerEvents(this.luckyFeatures, this);
      this.getServer().getPluginManager().registerEvents(new VoteGuiEditor.GuiListener(this), this);
      this.getServer().getPluginManager().registerEvents(new RoundLimits(this), this);
      if (this.getServer().getPluginManager().getPlugin("voicechat") != null) {
         try {
            VoiceGroupCleaner.register(this);
         } catch (LinkageError var7) {
            this.getLogger().warning("[LavaRising] Voice group cleanup unavailable: " + var7);
         }
      }
      this.startPlayerCountActionBar();
      this.startAutoReloadConfig();

      try {
         this.lobbyWorldService.ensureLobbyWorld();
      } catch (Throwable var6) {
         this.getLogger().warning("[LavaRising] Lobby dimension setup failed; plugin stays enabled. " + var6);
      }

      this.leaderboardManager.reloadLeaderboards();
      this.celebrationNpcManager.loadConfig();
      this.celebrationNpcManager.hideCelebrationNpcs();
      this.logGame(
         "Enabled LavaRising "
            + this.getDescription().getVersion()
            + ". Lobby dimension="
            + this.settings.lobby().dimensionKey()
            + ", minPlayers="
            + this.settings.start().minPlayers()
            + "."
      );
   }

   private void startPlayerCountActionBar() {
      this.getServer().getScheduler().runTaskTimer(this, () -> {
         if (this.gameManager.isWaiting() && !this.gameManager.isVoting()) {
            if (!this.gameManager.isStartCountdownActive()) {
               List<Player> lobbyPlayers = this.gameManager.lobbyPlayers();
               int current = lobbyPlayers.size();
               int needed = this.settings.start().minPlayers();
               boolean eventLocked = this.gameManager.isEventModeLocked();
               if (this.settings.start().showPlayerCountActionBar()) {
                  String message = ChatColor.AQUA + "Players: " + ChatColor.WHITE + current + ChatColor.DARK_GRAY + "/" + ChatColor.WHITE + needed;
                  if (eventLocked) {
                     message = message + ChatColor.DARK_GRAY + " | " + ChatColor.LIGHT_PURPLE + "Event: waiting for an admin to start";
                  } else if (current >= needed) {
                     message = message + ChatColor.DARK_GRAY + " | " + ChatColor.YELLOW + "Starting...";
                  }

                  for (Player player : lobbyPlayers) {
                     player.sendActionBar(message);
                  }
               }

               if (current >= needed && !eventLocked) {
                  this.gameManager.beginGamemodeVote();
               }
            }
         }
      }, 0L, 20L);
   }

   public void announceLavaMatchStarting() {
      Player source = (Player)Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
      if (source != null) {
         try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(bytes);
            output.writeUTF("COSMIQ_CHAT");
            output.writeInt(5);
            output.writeInt(1);
            output.flush();
            source.sendPluginMessage(this, "cosmiq:chat", bytes.toByteArray());
         } catch (IOException var4) {
            this.getLogger().warning("[LavaRising] Could not announce the upcoming match through the proxy: " + var4.getMessage());
         }
      }
   }

   private void startAutoReloadConfig() {
      File configFile = new File(this.getDataFolder(), "config.yml");
      this.lastConfigModified = configFile.lastModified();
      this.getServer().getScheduler().runTaskTimer(this, () -> {
         if (this.getConfig().getBoolean("autoReloadConfig", true)) {
            long currentModified = configFile.lastModified();
            if (currentModified > this.lastConfigModified) {
               this.lastConfigModified = currentModified;
               this.logGame("Config file changed, reloading automatically...");
               this.reloadSettings();
               this.logGame("Config auto-reloaded successfully.");
            }
         }
      }, 0L, 20L);
   }

   public void onDisable() {
      this.getServer().getMessenger().unregisterOutgoingPluginChannel(this, "cosmiq:chat");
      if (this.gameManager != null && !this.gameManager.isWaiting()) {
         this.gameManager.stopRound(false);
      }

      if (this.luckyFeatures != null) {
         this.luckyFeatures.shutdown();
      }

      if (this.leaderboardManager != null) {
         this.leaderboardManager.removeDisplay();
      }

      if (this.celebrationNpcManager != null) {
         this.celebrationNpcManager.hideCelebrationNpcs();
      }

      World world;
      if (this.arenaService != null && (world = this.arenaService.mainWorld()) != null) {
         world.removePluginChunkTickets(this);
      }
   }

   public void reloadSettings() {
      this.reloadConfig();
      this.migrateConfig();
      this.settings = LavaConfig.load(this.getConfig());
      if (this.gamemodeService != null) {
         this.gamemodeService.load();
      }

      VoteGuiLayout.setActive(VoteGuiLayout.load(new File(this.getDataFolder(), "vote-gui.yml")));

      if (this.celebrationNpcManager != null) {
         this.celebrationNpcManager.loadConfig();
      }

      if (this.lobbyWorldService != null) {
         try {
            this.lobbyWorldService.ensureLobbyWorld();
         } catch (Throwable var2) {
            this.getLogger().warning("[LavaRising] Lobby dimension setup failed during reload: " + var2);
         }
      }

      this.logGame("Config reloaded.");
   }

   public LavaConfig settings() {
      return this.settings;
   }

   public GamemodeService gamemodes() {
      return this.gamemodeService;
   }

   public LobbyWorldService lobbyWorld() {
      return this.lobbyWorldService;
   }

   public ArenaService arena() {
      return this.arenaService;
   }

   public GameManager game() {
      return this.gameManager;
   }

   public LeaderboardManager leaderboard() {
      return this.leaderboardManager;
   }

   public CelebrationNpcManager celebrationNpcs() {
      return this.celebrationNpcManager;
   }

   public ArenaLocationCache arenaLocationCache() {
      return this.arenaLocationCache;
   }

   public ArenaStore arenaStore() {
      return this.arenaStore;
   }

   public void logGame(String message) {
      if (this.settings == null || this.settings.consoleLogging()) {
         this.getLogger().info("[LavaRising] " + message);
      }
   }

   private void migrateConfig() {
      int configVersion = this.getConfig().getInt("configVersion", 1);
      boolean changed = false;
      if (configVersion < 3) {
         String previousLobbyWorld = this.getConfig().getString("lobby.world", "world");
         if (!this.getConfig().contains("round.world")) {
            this.getConfig().set("round.world", previousLobbyWorld != null && !previousLobbyWorld.isBlank() ? previousLobbyWorld : "world");
         }

         changed = true;
      }

      if (configVersion < 4) {
         this.setIfMissing("round.pvpEnableY", 60);
         changed = true;
      }

      if (configVersion < 5) {
         this.getConfig().set("lobby.voidWorld", null);
         this.getConfig().set("lobby.lockDaylightCycle", null);
         this.getConfig().set("lobby.time", null);
         this.getConfig().set("lobby.radius", null);
         changed = true;
      }

      if (configVersion < 6) {
         this.getConfig().set("lobby.world", "lobby");
         this.setIfMissing("lobby.namespace", "cr_lava");
         this.setIfMissing("lobby.platform.y", 64);
         this.setIfMissing("lobby.platform.radius", 16);
         this.setIfMissing("lobby.platform.material", "SMOOTH_STONE");
         this.getConfig().set("lobby.configured", false);
         changed = true;
      }

      if (configVersion < 7) {
         if (this.getConfig().getInt("celebration.maxFireworks", 8) >= 8) {
            this.getConfig().set("celebration.maxFireworks", 3);
         }

         if (this.getConfig().getInt("celebration.fireworkIntervalTicks", 10) <= 10) {
            this.getConfig().set("celebration.fireworkIntervalTicks", 20);
         }

         changed = true;
      }

      if (configVersion < 8) {
         if ("EASY".equalsIgnoreCase(this.getConfig().getString("round.countdownDifficulty", "EASY"))) {
            this.getConfig().set("round.countdownDifficulty", "PEACEFUL");
         }

         if ("HARD".equalsIgnoreCase(this.getConfig().getString("round.surfaceDifficulty", "HARD"))) {
            this.getConfig().set("round.surfaceDifficulty", "EASY");
         }

         String[] legacyKeys = new String[]{"startToY0", "y0ToY60", "y60ToY100", "y100ToDeathmatch", "deathmatchToTop"};

         for (int i = 0; i < legacyKeys.length; i++) {
            String legacyPath = "lava.speeds." + legacyKeys[i];
            String phasePath = "round.phase." + (i + 1);
            if (this.getConfig().contains(legacyPath) && !this.getConfig().contains(phasePath)) {
               this.getConfig().set(phasePath, this.getConfig().getDouble(legacyPath));
            }
         }

         this.getConfig().set("lava", null);
         changed = true;
      }

      if (configVersion < 9) {
         this.getConfig().set("lobby.platform", null);
         changed = true;
      }

      if (configVersion < 10) {
         this.setIfMissing("round.milestones.y0", "{white}{bold}Y=0 {gray}Lava is rising out of the caves.{rate}");
         this.setIfMissing("round.milestones.y60", "{green}{bold}Y=60 {green}Lava reached the surface - PVP is now ON!{rate}");
         this.setIfMissing("round.milestones.y100", "{red}{bold}Y=100 {gray}Lava is climbing into the sky.{rate}");
         this.setIfMissing("round.milestones.deathmatch", "{dark_red}{bold}DEATHMATCH {red}The border is closing in!");
         this.setIfMissing("celebration.configured", false);
         this.setIfMissing("celebration.world", this.getConfig().getString("lobby.world", "lobby"));
         this.setIfMissing("celebration.x", this.getConfig().getDouble("lobby.x", 0.5));
         this.setIfMissing("celebration.y", this.getConfig().getDouble("lobby.y", 65.0));
         this.setIfMissing("celebration.z", this.getConfig().getDouble("lobby.z", 0.5));
         this.setIfMissing("celebration.yaw", this.getConfig().getDouble("lobby.yaw", 0.0));
         this.setIfMissing("celebration.pitch", this.getConfig().getDouble("lobby.pitch", 0.0));
         changed = true;
      }

      if (configVersion < 11) {
         this.setIfMissing("celebration.keepCelebrationNPC", false);
         changed = true;
      }

      if (configVersion < 12) {
         this.setIfMissing("round.killClaimTime", 20);
         changed = true;
      }

      if (configVersion < 13) {
         this.getConfig().set("start.minPlayers", 5);
         this.getConfig().set("start.gamemodeVote", false);
         changed = true;
      }

      if (configVersion < 14) {
         this.getConfig().set("start.countdownSeconds", 30);
         changed = true;
      }

      if (configVersion < 15) {
         this.getConfig().set("start.minPlayers", 2);
         changed = true;
      }

      if (configVersion < 16) {
         this.setIfMissing("start.eventMode", false);
         changed = true;
      }

      if (configVersion < 17) {
         this.setIfMissing("voiceGroups.clearAfterRound", true);
         changed = true;
      }

      if (configVersion < 18) {
         this.setIfMissing("speedVote.enabled", true);
         this.setIfMissing("speedVote.afterSeconds", 180);
         this.setIfMissing("speedVote.percent", 80);
         this.setIfMissing("speedVote.speedMultiplier", 0.5);
         this.setIfMissing("speedVote.cooldownSeconds", 180);
         this.setIfMissing("speedVote.maxSpeedups", 3);
         changed = true;
      }

      if (configVersion < 19) {
         // Round flow rework: constant 1s/block lava, grace period, Y=200 build cap, sudden death at 200, lava tops at 204.
         for (int phase = 1; phase <= 5; phase++) {
            this.getConfig().set("round.phase." + phase, 1.0);
         }

         this.getConfig().set("round.maxLavaY", 204);
         this.getConfig().set("round.deathmatchStartY", 200);
         this.getConfig().set("round.milestones.deathmatch", "{dark_red}{bold}SUDDEN DEATH {red}The border closes in!");
         this.setIfMissing("round.buildCapY", 200);
         this.setIfMissing("round.gracePeriodSeconds", 300);
         this.setIfMissing("suddenDeath.seconds", 300);
         this.setIfMissing("suddenDeath.borderDiameter", 20);
         this.setIfMissing("suddenDeath.borderShrinkSeconds", 30);
         this.setIfMissing("suddenDeath.stalemateSeconds", 60);
         if (!this.getConfig().contains("border.phases")) {
            this.getConfig().set("border.phases", java.util.List.of(
               java.util.Map.of("lavaY", 64, "diameter", 85, "shrinkSeconds", 30),
               java.util.Map.of("lavaY", 100, "diameter", 65, "shrinkSeconds", 30),
               java.util.Map.of("lavaY", 150, "diameter", 45, "shrinkSeconds", 30)
            ));
         }

         changed = true;
      }

      if (changed) {
         this.getConfig().set("configVersion", 19);
         this.saveConfig();
         this.getLogger().info("[LavaRising] Migrated config to version 19.");
      }
   }

   private void setIfMissing(String path, Object value) {
      // ignoreDefault: the bundled config.yml is registered as defaults, which would make every key look present.
      if (!this.getConfig().contains(path, true)) {
         this.getConfig().set(path, value);
      }
   }
}
