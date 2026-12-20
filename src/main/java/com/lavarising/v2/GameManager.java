package com.lavarising.v2;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.FireworkEffect.Type;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;

public final class GameManager {
   private static final String COSMIQ_ITEM_NAMESPACE = "cosmiqpaper";
   private static final NamespacedKey COSMIQ_LAVA_PLUS_KEY = new NamespacedKey("cosmiqpaper", "lava-plus");
   private static final NamespacedKey COSMIQ_LAVA_PLUS_KIT_KEY = new NamespacedKey("cosmiqpaper", "lava-plus-kit");
   private static final NamespacedKey ROUND_DROP_KEY = new NamespacedKey("lavarising", "round-drop");
   private static final Set<String> COSMIQ_DELIVERY_KEYS = Set.of("item-instance-id", "item-catalog-id");
   private final LavaRisingPlugin plugin;
   private final ArenaService arenaService;
   private final ArenaStore arenaStore;
   private final BedrockPlayerDetector bedrockPlayerDetector;
   private final Random random = new Random();
   private final Set<UUID> roundParticipants = new HashSet<>();
   private final Set<UUID> activePlayers = new HashSet<>();
   private final Set<UUID> eliminatedPlayers = new HashSet<>();
   private final Set<ChunkKey> forceLoadedChunks = new HashSet<>();
   private final List<BukkitTask> tasks = new ArrayList<>();
   private final Map<UUID, FlightState> savedFlightStates = new HashMap<>();
   private final Queue<ChunkKey> integrityQueue = new ArrayDeque<>();
   private final Map<ChunkKey, Integer> integrityRepairCursor = new HashMap<>();
   private BukkitTask searchActionBarTask;
   private boolean arenaSearchFound;
   private GameState state = GameState.WAITING;
   private int currentY = -65;
   private int gamesPlayedSinceReset = 0;
   private ArenaCenter arenaCenter;
   private ArenaBounds arenaBounds;
   private Material buildingBlock = Material.DIRT;
   private boolean sandMayhemRound;
   private UUID juggernaut;
   private UUID currentRoundId;
   private boolean roundEndEventFired;
   private boolean soloRound;
   private JuggernautKits juggernautKits;
   private final Map<UUID, String> playerTeams = new HashMap<>();
   private final Map<UUID, String> teamChaosRoles = new HashMap<>();
   private final Map<UUID, Integer> kills = new HashMap<>();
   private final Map<UUID, GameManager.KillClaim> killClaims = new HashMap<>();
   private boolean wallActive;
   private int wallX;
   private int wallMinZ;
   private int wallMaxZExclusive;
   private int wallBaseY;
   private int wallTopY;
   private final Set<Attribute> managedAttributes = new HashSet<>();
   private boolean roundPvpEnabled;
   private GameModeType activeMode = GameModeType.CLASSIC;
   private GamemodeVote currentVote;
   private boolean currentVoteForceStart;
   private boolean startCountdownPending;
   private boolean startCountdownActive;
   private LavaPhase lastLavaPhase = LavaPhase.START_TO_Y0;
   private Double lavaSpeedBypassSeconds;
   private Double savedBorderSize;
   private double lavaSpeedMultiplier = 1.0;
   /** Round flow: grace period (no lava), constant rise, border phases, sudden death hold at round.deathmatchStartY. */
   private boolean inGrace;
   private int graceSecondsLeft;
   private boolean suddenDeathHold;
   private int suddenDeathSecondsLeft;
   private int borderPhaseApplied = -1;
   private boolean stalemateScheduled;
   private final LavaSpeedVote speedVote = new LavaSpeedVote();
   private Location savedBorderCenter;
   private Difficulty savedDifficulty;
   private Boolean savedPvp;
   private Boolean savedImmediateRespawn;

   public GameManager(LavaRisingPlugin plugin, ArenaService arenaService, ArenaStore arenaStore) {
      this.plugin = plugin;
      this.arenaService = arenaService;
      this.arenaStore = arenaStore;
      this.bedrockPlayerDetector = new BedrockPlayerDetector(plugin);
   }

   public GameState state() {
      return this.state;
   }

   public int currentY() {
      return this.currentY;
   }

   public boolean isWaiting() {
      return this.state == GameState.WAITING;
   }

   public boolean isStartCountdownActive() {
      return this.startCountdownPending || this.startCountdownActive;
   }

   public boolean isRoundActive() {
      return this.state == GameState.COUNTDOWN || this.state == GameState.RUNNING || this.state == GameState.DEATHMATCH;
   }

   public Location lobbyLocation() {
      return this.arenaService.lobbyLocation();
   }

   public boolean isLavaRising() {
      return this.state == GameState.RUNNING || this.state == GameState.DEATHMATCH;
   }

   public boolean isCombatLive() {
      return this.state == GameState.RUNNING || this.state == GameState.DEATHMATCH;
   }

   public boolean isPvpEnabled() {
      return this.roundPvpEnabled && this.isCombatLive();
   }

   public void ensureRoundPvpState() {
      World world = this.arenaService.mainWorld();
      if (world != null && this.isRoundActive()) {
         boolean expected = this.isPvpEnabled();
         if (world.getPVP() != expected) {
            world.setPVP(expected);
            this.plugin.logGame("Corrected game world PVP: enabled=" + expected + ", state=" + this.state + ".");
         }

         Difficulty expectedDifficulty = this.pvpDifficulty(expected);
         if (world.getDifficulty() != expectedDifficulty) {
            world.setDifficulty(expectedDifficulty);
         }
      }
   }

   public boolean isActivePlayer(Player player) {
      return this.activePlayers.contains(player.getUniqueId());
   }

   public boolean isRoundParticipant(Player player) {
      return this.roundParticipants.contains(player.getUniqueId());
   }

   public boolean isEliminated(Player player) {
      return this.eliminatedPlayers.contains(player.getUniqueId());
   }

   public boolean canFight(Player player) {
      return !this.eliminatedPlayers.contains(player.getUniqueId()) && player.getGameMode() != GameMode.SPECTATOR;
   }

   public boolean shouldManageGameMode(Player player) {
      return true;
   }

   public boolean isAdmin(CommandSender sender) {
      return sender.isOp() || sender.hasPermission("lavarising.admin");
   }

   /** Event mode (start.eventMode): while an admin is online, rounds only start when an admin starts them. */
   public boolean isEventMode() {
      return this.plugin.getConfig().getBoolean("start.eventMode", false);
   }

   public boolean hasOnlineAdmin() {
      return Bukkit.getOnlinePlayers().stream().anyMatch(this::isAdmin);
   }

   public boolean isEventModeLocked() {
      return this.isEventMode() && this.hasOnlineAdmin();
   }

   public List<Player> lobbyPlayers() {
      return Bukkit.getOnlinePlayers()
         .stream()
         .filter(player -> player.getGameMode() != GameMode.SPECTATOR)
         .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER))
         .collect(Collectors.toList());
   }

   public List<Player> alivePlayers() {
      return this.activePlayers
         .stream()
         .<Player>map(Bukkit::getPlayer)
         .filter(player -> player != null && player.isOnline() && !player.isDead())
         .filter(player -> !this.eliminatedPlayers.contains(player.getUniqueId()))
         .collect(Collectors.toList());
   }

   public void showStartingFeedback() {
      for (Player player : Bukkit.getOnlinePlayers()) {
         player.sendTitle(ChatColor.GRAY + "Starting...", "", 5, 120, 20);
         player.sendActionBar(ChatColor.GRAY + "[Loading World...]");
      }
   }

   public boolean isVoting() {
      return this.currentVote != null;
   }

   public GamemodeVote currentVote() {
      return this.currentVote;
   }

   public GameModeType activeMode() {
      return this.activeMode;
   }

   private List<Player> votingPlayers() {
      return Bukkit.getOnlinePlayers().stream().filter(player -> player.getGameMode() != GameMode.SPECTATOR).collect(Collectors.toList());
   }

   public void beginGamemodeVote() {
      this.beginGamemodeVote(false);
   }

   public void beginGamemodeVote(boolean forceStart) {
      if (this.state != GameState.WAITING || this.currentVote != null || this.isStartCountdownActive()) {
         return;
      }
      int lobbyCount = this.lobbyPlayers().size();
      if (lobbyCount == 0) {
         this.broadcast(ChatColor.RED + "There must be at least one player in the lobby.");
         return;
      }
      int minPlayers = this.plugin.settings().start().minPlayers();
      if (!forceStart && lobbyCount < minPlayers) {
         this.broadcast(ChatColor.RED + "Need " + minPlayers + " players in lobby. Current: " + lobbyCount + ".");
         return;
      }
      List<GameModeType> options = new ArrayList<>(this.plugin.gamemodes().enabledModes());
      if (options.isEmpty()) {
         this.broadcast(ChatColor.RED + "Cannot start a round: no gamemodes are enabled. Enable a gamemode and try again.");
      } else if (!this.plugin.settings().start().gamemodeVote()) {
         this.startRoundWithFeedback(options.contains(GameModeType.CLASSIC) ? GameModeType.CLASSIC : options.get(0), forceStart);
      } else {
         if (options.size() > 9) {
            options = new ArrayList<>(options.subList(0, 9));
         }

         int seconds = this.plugin.settings().start().voteSeconds();
         this.currentVote = new GamemodeVote(this.plugin.gamemodes(), options);
         this.currentVoteForceStart = forceStart;
         this.broadcast("" + ChatColor.LIGHT_PURPLE + ChatColor.BOLD + "Vote for the next gamemode!" + ChatColor.RESET + ChatColor.GRAY + " (" + seconds + " seconds)");
         this.playSound(Sound.BLOCK_NOTE_BLOCK_PLING, 1.0F, 1.2F);

         for (Player player : this.votingPlayers()) {
            this.currentVote.open(player);
         }

         this.scheduleVoteCountdown(seconds);
         this.tasks.add(Bukkit.getScheduler().runTaskLater(this.plugin, this::finishVote, seconds * 20L));
      }
   }

   private void scheduleVoteCountdown(int seconds) {
      int countdownFrom;
      int left = countdownFrom = Math.min(10, seconds);

      while (left >= 1) {
         int secondsLeft = left--;
         BukkitTask task = Bukkit.getScheduler()
            .runTaskLater(
               this.plugin,
               () -> {
                  if (this.currentVote != null) {
                     if (secondsLeft == countdownFrom) {
                        this.broadcast("" + ChatColor.LIGHT_PURPLE + ChatColor.BOLD + secondsLeft + ChatColor.RESET + ChatColor.GRAY + " seconds left to vote!");
                        this.playSound(Sound.BLOCK_NOTE_BLOCK_PLING, 1.0F, 1.4F);
                     } else {
                        this.playSound(Sound.BLOCK_NOTE_BLOCK_HAT, 1.0F, secondsLeft <= 3 ? 1.6F : 1.0F);
                     }

                     for (Player player : this.votingPlayers()) {
                        player.sendActionBar(
                           ChatColor.YELLOW
                              + "Voting ends in "
                              + ChatColor.WHITE
                              + secondsLeft
                              + ChatColor.YELLOW
                              + " second"
                              + (secondsLeft == 1 ? "" : "s")
                              + "!"
                        );
                     }
                  }
               },
               (seconds - secondsLeft) * 20L
            );
         this.tasks.add(task);
      }
   }

   public void openVoteFor(Player player) {
      if (this.currentVote != null && player.getGameMode() != GameMode.SPECTATOR) {
         this.currentVote.open(player);
      }
   }

   public void cancelVote() {
      if (this.currentVote != null) {
         this.currentVote.closeAll();
         this.currentVote = null;
      }
      this.currentVoteForceStart = false;
   }

   private void finishVote() {
      if (this.currentVote != null) {
         GameModeType fallback = this.plugin.gamemodes().isEnabled(GameModeType.CLASSIC) ? GameModeType.CLASSIC : null;
         GameModeType winner = this.currentVote.winner(this.random, fallback);
         boolean forceStart = this.currentVoteForceStart;
         this.cancelVote();
         if (winner == null || !this.plugin.gamemodes().isEnabled(winner)) {
            this.broadcast(ChatColor.RED + "Cannot start a round: the chosen gamemode is no longer enabled. Start a new vote.");
            return;
         }
         this.broadcast(ChatColor.GRAY + "Gamemode chosen: " + this.plugin.gamemodes().settings(winner).coloredName());
         this.startRoundWithFeedback(winner, forceStart);
      }
   }

   public void startRoundWithFeedback(GameModeType mode) {
      this.startRoundWithFeedback(mode, false);
   }

   public void forceStartRoundWithFeedback(GameModeType mode) {
      this.startRoundWithFeedback(mode, true);
   }

   private void startRoundWithFeedback(GameModeType mode, boolean forceStart) {
      if (this.state == GameState.WAITING && !this.isStartCountdownActive()) {
         this.startCountdownPending = true;
         this.showStartingFeedback();
         BukkitTask task = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            this.startCountdownPending = false;
            this.beginStartCountdown(mode, forceStart);
         }, 2L);
         this.tasks.add(task);
      }
   }

   private void beginStartCountdown(GameModeType mode, boolean forceStart) {
      if (this.state == GameState.WAITING && !this.startCountdownActive) {
         List<Player> participants = this.lobbyPlayers();
         if (!participants.isEmpty() && (forceStart || participants.size() >= this.plugin.settings().start().minPlayers())) {
            this.startCountdownActive = true;
            this.plugin.announceLavaMatchStarting();
            int seconds = this.plugin.settings().start().countdownSeconds();
            this.broadcast(ChatColor.YELLOW + "Floor is Lava starts in " + ChatColor.WHITE + seconds + ChatColor.YELLOW + " seconds.");
            int[] secondsLeft = new int[]{seconds};
            BukkitTask[] countdownTask = new BukkitTask[]{null};
            countdownTask[0] = Bukkit.getScheduler()
               .runTaskTimer(
                  this.plugin,
                  () -> {
                     if (this.state == GameState.WAITING && this.startCountdownActive) {
                        List<Player> currentParticipants = this.lobbyPlayers();
                        if (!currentParticipants.isEmpty() && (forceStart || currentParticipants.size() >= this.plugin.settings().start().minPlayers())) {
                           if (secondsLeft[0] <= 0) {
                              this.startCountdownActive = false;
                              countdownTask[0].cancel();
                              this.tasks.remove(countdownTask[0]);
                              StartResult result = this.startRound(mode, forceStart);
                              if (result != StartResult.STARTED && result != StartResult.SEARCHING) {
                                 this.broadcast(ChatColor.RED + "Could not start the round: " + this.describeStartFailure(result));
                              }
                           } else {
                              String message = ChatColor.YELLOW
                                 + "Floor is Lava starting in "
                                 + ChatColor.WHITE
                                 + secondsLeft[0]
                                 + ChatColor.YELLOW
                                 + " second"
                                 + (secondsLeft[0] == 1 ? "" : "s")
                                 + "!";

                              for (Player player : currentParticipants) {
                                 player.sendActionBar(message);
                              }

                              if (secondsLeft[0] <= 5) {
                                 this.playSound(Sound.BLOCK_NOTE_BLOCK_PLING, 1.0F, secondsLeft[0] <= 3 ? 1.6F : 1.0F);
                              }

                              secondsLeft[0]--;
                           }
                        } else {
                           this.startCountdownActive = false;
                           countdownTask[0].cancel();
                           this.tasks.remove(countdownTask[0]);
                           this.broadcast(ChatColor.RED + "Floor is Lava start cancelled because there are not enough players.");
                        }
                     } else {
                        countdownTask[0].cancel();
                        this.tasks.remove(countdownTask[0]);
                     }
                  },
                  0L,
                  20L
               );
            this.tasks.add(countdownTask[0]);
         }
      }
   }

   private String describeStartFailure(StartResult result) {
      return switch (result) {
         case ALREADY_ACTIVE -> "a round is already active.";
         case NO_WORLD -> "the game world is missing.";
         case NOT_ENOUGH_PLAYERS -> "not enough players are in the lobby.";
         case NO_ARENA_FOUND -> "no fresh arena could be found.";
         case SEARCHING -> "searching for an arena.";
         case STARTED -> "started.";
      };
   }

   private void startSearchActionBar() {
      this.stopSearchActionBar(false);
      this.arenaSearchFound = false;
      int[] frame = new int[]{0};
      this.searchActionBarTask = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
         if (this.state != GameState.SEARCHING && !this.arenaSearchFound) {
            this.stopSearchActionBar(true);
         } else {
            String message;
            if (this.arenaSearchFound) {
               message = ChatColor.GREEN + "[ found! ]";
            } else {
               int dots = frame[0] % 4;
               message = ChatColor.GRAY + "[ searching" + ".".repeat(dots) + " ]";
               frame[0]++;
            }

            for (Player player : this.lobbyPlayers()) {
               player.sendActionBar(message);
            }
         }
      }, 0L, 10L);
   }

   private void markArenaFound() {
      this.arenaSearchFound = true;

      for (Player player : this.lobbyPlayers()) {
         player.sendActionBar(ChatColor.GREEN + "[ found! ]");
      }
   }

   private void stopSearchActionBar(boolean clear) {
      if (this.searchActionBarTask != null) {
         this.searchActionBarTask.cancel();
         this.searchActionBarTask = null;
      }

      this.arenaSearchFound = false;
      if (clear) {
         for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendActionBar(" ");
         }
      }
   }

   public StartResult startRound(GameModeType mode) {
      return this.startRound(mode, false);
   }

   private StartResult startRound(GameModeType mode, boolean forceStart) {
      if (this.state != GameState.WAITING) {
         return StartResult.ALREADY_ACTIVE;
      } else {
         World world = this.arenaService.mainWorld();
         if (world == null) {
            return StartResult.NO_WORLD;
         } else {
            List<Player> participants = this.lobbyPlayers();
            if (!forceStart && participants.size() < this.plugin.settings().start().minPlayers()) {
               this.plugin.logGame("Start failed: lobbyPlayers=" + participants.size() + "/" + this.plugin.settings().start().minPlayers() + ".");
               return StartResult.NOT_ENOUGH_PLAYERS;
            } else {
               this.activeMode = mode;
               GamemodeSettings modeSettings = this.plugin.gamemodes().settings(mode);
               boolean forceVillage = modeSettings.config().getBoolean("forceVillage", false);
               Set<Biome> extraBiomes = modeSettings.config().getBoolean("preferDesert", false) ? this.desertBiomes() : Set.of();
               this.state = GameState.SEARCHING;
               this.broadcast(ChatColor.GRAY + "Finding a fresh arena...");
               this.startSearchActionBar();
               this.plugin.logGame("Arena search started (async): mode=" + mode.id() + ", forceVillage=" + forceVillage + ".");
               this.arenaService.selectArenaAsync(forceVillage, extraBiomes, selection -> this.finishStart(mode, selection, forceStart));
               return StartResult.SEARCHING;
            }
         }
      }
   }

   private void finishStart(GameModeType mode, ArenaSelection selection, boolean forceStart) {
      if (this.state != GameState.SEARCHING) {
         this.plugin.logGame("Arena search result ignored: state=" + this.state + ".");
         this.stopSearchActionBar(true);
      } else {
         World world = this.arenaService.mainWorld();
         if (world == null) {
            this.broadcast(ChatColor.RED + "Could not start the round: " + this.describeStartFailure(StartResult.NO_WORLD));
            this.stopSearchActionBar(true);
            this.state = GameState.WAITING;
         } else if (selection == null) {
            this.broadcast(ChatColor.RED + "Could not start the round: " + this.describeStartFailure(StartResult.NO_ARENA_FOUND));
            this.stopSearchActionBar(true);
            this.state = GameState.WAITING;
         } else {
            this.markArenaFound();
            List<Player> participants = this.lobbyPlayers();
            if (!forceStart && participants.size() < this.plugin.settings().start().minPlayers()) {
               this.broadcast(ChatColor.RED + "Could not start the round: " + this.describeStartFailure(StartResult.NOT_ENOUGH_PLAYERS));
               this.stopSearchActionBar(true);
               this.state = GameState.WAITING;
            } else {
               int clearedBeforeRound = this.clearEveryOnlinePlayerInventory();
               this.plugin.logGame("Cleared " + clearedBeforeRound + " inventory/ender-chest stacks from every online player before the round.");
               this.stopTasks();
               this.cleanupRoundMemory();
               this.activeMode = mode;
               this.state = GameState.COUNTDOWN;
               this.currentRoundId = UUID.randomUUID();
               this.roundEndEventFired = false;
               this.currentY = this.roundStartLavaY() - 1;
               this.arenaCenter = selection.center();
               this.arenaBounds = this.boundsFor(selection.center());
               this.forceLoadedChunks.addAll(this.arenaService.forceLoadArena(world, selection.center()));
               this.arenaStore.remember(selection.center());
               this.saveWorldState(world);
               world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
               this.setRoundPvp(world, false, "countdown");
               this.prepareBorder(world, selection.center(), this.plugin.settings().round().arenaDiameter());
               this.applyGamemodeBlock();
               this.activePlayers.clear();
               this.eliminatedPlayers.clear();
               this.roundParticipants.clear();
               participants.forEach(player -> {
                  this.activePlayers.add(player.getUniqueId());
                  this.roundParticipants.add(player.getUniqueId());
               });
               this.soloRound = participants.size() == 1;
               GamemodeSettings modeSettings = this.plugin.gamemodes().settings(this.activeMode);
               if (modeSettings.countRound()) {
                  for (Player participant : participants) {
                     this.plugin.leaderboard().recordPlayerRound(participant.getUniqueId(), participant.getName());
                  }

                  this.plugin.leaderboard().saveStats();
                  this.plugin.leaderboard().updateDisplay();
               }

               this.selectJuggernaut(participants);
               this.setupTeamChaos();
               this.teleportParticipants(world, participants, selection.center());
               this.stopSearchActionBar(true);
               this.startBedrockLowGravityLoop();
               this.buildTeamChaosWall(world);
               this.broadcast(
                  ""
                     + ChatColor.AQUA
                     + ChatColor.BOLD
                     + "NEW ARENA "
                     + ChatColor.RESET
                     + ChatColor.GRAY
                     + "— "
                     + ChatColor.WHITE
                     + this.capitalizeWords(selection.biome().name())
                     + ChatColor.DARK_GRAY
                     + " ("
                     + selection.source()
                     + ")"
               );
               if (this.soloRound) {
                  this.broadcast(
                     ChatColor.YELLOW
                        + "Solo round: survive until the lava reaches the top at Y="
                        + ChatColor.WHITE
                        + this.plugin.settings().round().maxLavaY()
                        + ChatColor.YELLOW
                        + "."
                  );
               }
               this.announceNoBlockRoundIfNeeded();
               this.beginRound();
               this.plugin
                  .logGame(
                     "Round started after lobby countdown: mode="
                        + mode.id()
                        + ", participants="
                        + participants.size()
                        + " ["
                        + participants.stream().<CharSequence>map(Player::getName).collect(Collectors.joining(", "))
                        + "], center="
                        + selection.center().x()
                        + ","
                        + selection.center().z()
                        + ", biome="
                        + selection.biome().name()
                        + ", block="
                        + this.buildingBlock
                        + ", pvp=false."
                  );
            }
         }
      }
   }

   private Set<Biome> desertBiomes() {
      return Set.of(Biome.DESERT);
   }

   public void stopRound(boolean returnPlayersToLobby) {
      this.plugin.logGame("=== STOP ROUND START === returnPlayersToLobby=" + returnPlayersToLobby);
      HashSet<UUID> participantsToClean = new HashSet<>(this.roundParticipants);
      ArenaBounds arenaToClean = this.arenaBounds;
      this.plugin.logGame("Cancelling vote");
      this.cancelVote();
      this.plugin.logGame("Cancelling arena search");
      this.arenaService.cancelSearch();
      this.stopSearchActionBar(true);
      this.plugin.logGame("Stopping all tasks");
      this.stopTasks();
      World world = this.arenaService.mainWorld();
      this.plugin.logGame("World: " + (world != null ? world.getName() : "null"));
      if (world != null) {
         this.plugin.logGame("Restoring world state");
         this.restoreWorldState(world);
      }

      this.cleanupCelebrationNpcs();
      this.plugin.logGame("Releasing force-loaded chunks");
      this.arenaService.releaseForceLoadedChunks(this.forceLoadedChunks);
      this.plugin.logGame("Cleaning up round memory");
      this.cleanupRoundMemory();
      this.state = GameState.WAITING;
      if (returnPlayersToLobby) {
         this.plugin.logGame("Calling finalLobbyCleanup");
         this.finalLobbyCleanup(participantsToClean, arenaToClean);
      }

      this.plugin.logGame("=== STOP ROUND COMPLETE ===");
   }

   public void sendPlayerToLobby(Player player) {
      this.plugin.logGame("sendPlayerToLobby() called for: " + player.getName());
      Location lobby = this.arenaService.lobbyLocation();
      this.plugin.logGame("  - Lobby location: " + (lobby != null ? this.formatLocation(lobby) : "null"));
      if (lobby != null && player.isOnline()) {
         this.plugin.logGame("  - Loading lobby chunk");
         lobby.getChunk().load(true);
         this.plugin.logGame("  - Current gamemode: " + player.getGameMode());
         if (player.getGameMode() == GameMode.SPECTATOR || this.shouldManageGameMode(player)) {
            this.plugin.logGame("  - Setting gamemode to ADVENTURE");
            player.setGameMode(GameMode.ADVENTURE);
         }

         this.plugin.logGame("  - Disabling flight");
         player.setAllowFlight(false);
         player.setFlying(false);
         this.plugin.logGame("  - Clearing gamemode effects");
         this.clearGamemodeEffects(player);
         this.plugin.logGame("  - Teleporting to: " + this.formatLocation(lobby));
         player.teleport(lobby);
         this.plugin.logGame("Lobby teleport complete: player=" + player.getName() + ", op=" + player.isOp() + ", loc=" + this.formatLocation(lobby) + ".");
      } else {
         this.plugin.logGame("  - ABORT: lobby=" + (lobby != null) + ", online=" + player.isOnline());
      }
   }

   public void handleJoin(Player player) {
      if (this.state == GameState.WAITING) {
         this.clearRoundDropItems(player);
         this.sendPlayerToLobby(player);
         this.openVoteFor(player);
      } else if (this.state != GameState.CELEBRATION && this.state != GameState.SEARCHING) {
         if (this.isRoundActive()) {
            if (this.spectateArena(player, ChatColor.GRAY + "A round is in progress, so you're spectating. You'll join the lobby when it ends.")) {
               this.plugin.logGame("Join during active round: " + player.getName() + " is spectating the arena.");
            } else {
               this.eliminatedPlayers.remove(player.getUniqueId());
               this.sendPlayerToLobby(player);
               this.plugin.logGame("Join during active round: " + player.getName() + " sent to the lava lobby.");
            }
         }
      } else {
         this.sendPlayerToLobby(player);
      }
   }

   public void handleDeath(Player player) {
      this.plugin.logGame("handleDeath() called for: " + player.getName());
      this.plugin.logGame("  - Was in activePlayers: " + this.activePlayers.contains(player.getUniqueId()));
      if (!this.activePlayers.remove(player.getUniqueId())) {
         this.plugin.logGame("  - Player was not in activePlayers, ignoring");
      } else {
         this.plugin.logGame("  - Removed from activePlayers, adding to eliminatedPlayers");
         this.eliminatedPlayers.add(player.getUniqueId());
         List<Player> alive = this.alivePlayers();
         this.plugin.logGame("Player eliminated: " + player.getName() + ", aliveRemaining=" + alive.size() + ".");
         this.plugin.logGame("  - Scheduling checkWinCondition");
         Bukkit.getScheduler().runTask(this.plugin, this::checkWinCondition);
      }
   }

   public void handleRespawn(Player player) {
      if (this.eliminatedPlayers.contains(player.getUniqueId())) {
         if (this.state == GameState.CELEBRATION) {
            this.prepareCelebrationParticipant(player);
         } else if (this.isRoundActive() && this.spectateArena(player, ChatColor.GRAY + "You were eliminated. You're spectating until the round ends.")) {
            this.plugin.logGame("Respawn after elimination: " + player.getName() + " is spectating the arena.");
         } else {
            this.eliminatedPlayers.remove(player.getUniqueId());
            this.sendPlayerToLobby(player);
            player.sendMessage(ChatColor.GRAY + "You are eliminated and have been returned to the lava lobby.");
            this.plugin.logGame("Respawn after elimination: " + player.getName() + " returned to the lava lobby.");
         }
      }
   }

   /**
    * Puts a dead or late-joining player in spectator mode above the arena (spectators.enabled, default on). They are
    * not in the round (can't win, can't be counted alive) and go back to the lobby in adventure mode with everyone else
    * at round end. Returns false (caller falls back to the lobby) when spectating is off or there is no arena.
    */
   boolean spectateArena(Player player, String message) {
      if (!this.plugin.getConfig().getBoolean("spectators.enabled", true)) {
         return false;
      } else {
         Location location = this.spectatorRespawnLocation();
         if (location == null || !player.isOnline()) {
            return false;
         } else {
            this.clearGamemodeEffects(player);
            player.setGameMode(GameMode.SPECTATOR);
            player.teleport(location);
            player.sendMessage(message);
            return true;
         }
      }
   }

   private void teleportToLivingPlayer(Player player) {
      List<Player> alive = this.alivePlayers();
      if (!alive.isEmpty()) {
         player.teleport(alive.get(this.random.nextInt(alive.size())).getLocation());
      }
   }

   public Location spectatorRespawnLocation() {
      World world = this.arenaService.mainWorld();
      if (world != null && this.arenaCenter != null) {
         Location location = this.arenaService.safeSurfaceLocation(world, this.arenaCenter.x() + 0.5, this.arenaCenter.z() + 0.5);
         if (location == null) {
            location = this.arenaService.emergencyAboveGround(world, this.arenaCenter.x() + 0.5, this.arenaCenter.z() + 0.5);
         }

         location.setY(Math.min((double)(world.getMaxHeight() - 2), location.getY() + 12.0));
         return location;
      } else {
         return null;
      }
   }

   public ReviveResult revive(Player player, Player requestedAnchor) {
      if (this.state != GameState.RUNNING && this.state != GameState.DEATHMATCH) {
         return new ReviveResult(ReviveStatus.NOT_RUNNING, null);
      } else if (!player.isOnline()) {
         return new ReviveResult(ReviveStatus.PLAYER_NOT_ONLINE, null);
      } else if (player.isDead()) {
         return new ReviveResult(ReviveStatus.PLAYER_NOT_RESPAWNED, null);
      } else if (this.activePlayers.contains(player.getUniqueId()) && player.getGameMode() != GameMode.SPECTATOR) {
         return new ReviveResult(ReviveStatus.ALREADY_ALIVE, null);
      } else {
         Player anchor = requestedAnchor;
         if (requestedAnchor != null && !this.activePlayers.contains(requestedAnchor.getUniqueId())) {
            return new ReviveResult(ReviveStatus.ANCHOR_NOT_ALIVE, requestedAnchor);
         } else {
            if (requestedAnchor == null) {
               List<Player> anchors = this.alivePlayers();
               if (anchors.isEmpty()) {
                  return new ReviveResult(ReviveStatus.NO_ALIVE_ANCHOR, null);
               }

               anchor = anchors.get(this.random.nextInt(anchors.size()));
            }

            this.eliminatedPlayers.remove(player.getUniqueId());
            this.activePlayers.add(player.getUniqueId());
            this.roundParticipants.add(player.getUniqueId());
            if (player.getGameMode() == GameMode.SPECTATOR || this.shouldManageGameMode(player)) {
               player.setGameMode(GameMode.SURVIVAL);
            }

            player.setFireTicks(0);
            player.setFallDistance(0.0F);
            player.teleport(anchor.getLocation());
            this.plugin.logGame("Player revived: player=" + player.getName() + ", anchor=" + anchor.getName() + ".");
            return new ReviveResult(ReviveStatus.REVIVED, anchor);
         }
      }
   }

   public void setLavaSpeedBypass(Double seconds) {
      this.lavaSpeedBypassSeconds = seconds == null ? null : Math.max(0.05, Math.min(600.0, seconds));
      this.plugin.logGame("Lava speed bypass=" + (this.lavaSpeedBypassSeconds == null ? "off" : this.formatSeconds(this.lavaSpeedBypassSeconds) + "s") + ".");
   }

   public Double lavaSpeedBypassSeconds() {
      return this.lavaSpeedBypassSeconds;
   }

   /** Where the lava starts this round: the gamemode's startLavaY, else round.startLavaY (clamped below maxLavaY). */
   public int roundStartLavaY() {
      int global = this.plugin.settings().round().startLavaY();
      int start = this.plugin.gamemodes().settings(this.activeMode).config().getInt("startLavaY", global);
      return Math.min(start, this.plugin.settings().round().maxLavaY());
   }

   public LavaPhase phaseForNextLayer() {
      return this.phaseForLayer(this.currentY + 1);
   }

   public LavaPhase phaseForLayer(int y) {
      int layer = Math.min(y, this.plugin.settings().round().maxLavaY());
      if (layer >= this.plugin.settings().round().deathmatchStartY()) {
         return LavaPhase.DEATHMATCH_TO_TOP;
      } else if (layer >= 100) {
         return LavaPhase.Y100_TO_DEATHMATCH;
      } else if (layer >= 60) {
         return LavaPhase.Y60_TO_Y100;
      } else {
         return layer >= 0 ? LavaPhase.Y0_TO_Y60 : LavaPhase.START_TO_Y0;
      }
   }

   public boolean isCoveredByActiveLava(Block block) {
      return this.arenaBounds != null
         && block.getWorld().equals(this.arenaService.mainWorld())
         && this.arenaBounds.contains(block.getX(), block.getZ())
         && block.getY() >= this.roundStartLavaY()
         && block.getY() <= this.currentY;
   }

   public boolean forceLavaAtCoveredBlock(Block block) {
      if (this.isCoveredByActiveLava(block) && this.isLavaFillTarget(block.getType())) {
         this.setCoveredBlockToLava(block);
         return true;
      } else {
         return false;
      }
   }

   public int repairCoveredLavaInChunk(Chunk chunk) {
      return this.isLavaRising() && this.arenaBounds != null && this.currentY >= this.roundStartLavaY()
         ? this.repairChunkVerticalRange(chunk, this.roundStartLavaY(), this.currentY)
         : 0;
   }

   public void handleSurfaceDifficulty() {
      World world = this.arenaService.mainWorld();
      if (world != null && !this.roundPvpEnabled && this.currentY >= this.plugin.settings().round().pvpEnableY()) {
         this.setRoundPvp(world, true, "lava reached Y=" + this.currentY);
      }
   }

   private void teleportParticipants(World world, List<Player> participants, ArenaCenter center) {
      List<Location> spawns = this.arenaService.participantSpawns(world, center, participants.size());
      Map<UUID, Location> teamSpawns = this.activeMode == GameModeType.TEAM_CHAOS ? this.computeTeamChaosSpawns(world, center, participants) : null;

      for (int index = 0; index < participants.size(); index++) {
         Player player = participants.get(index);
         Location spawn = teamSpawns != null ? teamSpawns.getOrDefault(player.getUniqueId(), spawns.get(index)) : spawns.get(index);
         if (this.shouldManageGameMode(player)) {
            player.setGameMode(GameMode.ADVENTURE);
         }

         player.setInvulnerable(false);
         player.setAllowFlight(false);
         player.setFlying(false);

         for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
         }

         player.setFireTicks(0);
         player.setFallDistance(0.0F);
         player.teleport(spawn);
         this.applyStartKit(player);
         this.applyGamemodeEffects(player);
         this.plugin.logGame("Participant spawn: player=" + player.getName() + ", loc=" + this.formatLocation(spawn) + ".");
      }
   }

   private void applyGamemodeBlock() {
      GamemodeSettings modeSettings = this.plugin.gamemodes().settings(this.activeMode);
      this.buildingBlock = modeSettings.buildingBlock(this.plugin.settings().round().defaultBlock());
      this.sandMayhemRound = this.activeMode == GameModeType.SAND_MAYHEM;
   }

   private void selectJuggernaut(List<Player> participants) {
      this.juggernaut = null;
      this.juggernautKits = null;
      if (this.activeMode == GameModeType.JUGGERNAUT && !participants.isEmpty()) {
         Player chosen = participants.get(this.random.nextInt(participants.size()));
         this.juggernaut = chosen.getUniqueId();
         this.juggernautKits = new JuggernautKits(this.plugin.gamemodes().settings(this.activeMode).config());
         this.setupTeams();
         this.broadcast("" + ChatColor.DARK_RED + ChatColor.BOLD + chosen.getName() + ChatColor.RED + " is the JUGGERNAUT! Everyone else, take them down!");
         chosen.sendTitle("" + ChatColor.DARK_RED + ChatColor.BOLD + "JUGGERNAUT", ChatColor.RED + "Double health & gear — survive the horde!", 10, 70, 20);
         this.plugin.logGame("Juggernaut selected: " + chosen.getName() + ".");
      }
   }

   public boolean isJuggernaut(Player player) {
      return this.activeMode == GameModeType.JUGGERNAUT && player.getUniqueId().equals(this.juggernaut);
   }

   public boolean isFriendlyFire(Player attacker, Player target) {
      String team = this.playerTeams.get(attacker.getUniqueId());
      return team != null && team.equals(this.playerTeams.get(target.getUniqueId()));
   }

   private void setupTeams() {
      ScoreboardManager manager = Bukkit.getScoreboardManager();
      if (manager != null) {
         Scoreboard scoreboard = manager.getMainScoreboard();
         Team naut = this.getOrCreateTeam(scoreboard, "lr_naut", ChatColor.RED, true);
         Team hunters = this.getOrCreateTeam(scoreboard, "lr_hunters", ChatColor.BLUE, false);
         this.clearTeam(naut);
         this.clearTeam(hunters);

         for (UUID id : this.activePlayers) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
               (id.equals(this.juggernaut) ? naut : hunters).addEntry(player.getName());
               this.playerTeams.put(id, id.equals(this.juggernaut) ? "lr_naut" : "lr_hunters");
            }
         }
      }
   }

   private Team getOrCreateTeam(Scoreboard scoreboard, String name, ChatColor color, boolean friendlyFire) {
      Team team = scoreboard.getTeam(name);
      if (team == null) {
         team = scoreboard.registerNewTeam(name);
      }

      team.setColor(color);
      team.setAllowFriendlyFire(friendlyFire);
      return team;
   }

   private void clearTeam(Team team) {
      for (String entry : new ArrayList<>(team.getEntries())) {
         team.removeEntry(entry);
      }
   }

   private void removeFromTeams(Player player) {
      this.playerTeams.remove(player.getUniqueId());
      ScoreboardManager manager = Bukkit.getScoreboardManager();
      if (manager != null) {
         Scoreboard scoreboard = manager.getMainScoreboard();

         for (String teamName : new String[]{"lr_naut", "lr_hunters", "lr_red", "lr_blue"}) {
            Team team = scoreboard.getTeam(teamName);
            if (team != null && team.hasEntry(player.getName())) {
               team.removeEntry(player.getName());
            }
         }
      }
   }

   private void applyJuggernautGlow() {
      if (this.activeMode == GameModeType.JUGGERNAUT && this.juggernaut != null) {
         Player jugg = Bukkit.getPlayer(this.juggernaut);
         if (jugg != null) {
            jugg.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 72000, 0, false, false, false));
         }
      }
   }

   private void announceJuggernautKill() {
      this.playSound(Sound.ENTITY_WITHER_SPAWN, 1.0F, 1.0F);
      long hunters = this.activePlayers.stream().filter(id -> !id.equals(this.juggernaut)).count();
      Player jugg = this.juggernaut == null ? null : Bukkit.getPlayer(this.juggernaut);
      String hp = jugg == null ? "?" : Integer.toString((int)Math.ceil(jugg.getHealth()));
      String message = ChatColor.DARK_RED
         + "☠ "
         + ChatColor.RED
         + "Juggernaut HP: "
         + ChatColor.WHITE
         + hp
         + ChatColor.DARK_GRAY
         + " | "
         + ChatColor.BLUE
         + "Blue team left: "
         + ChatColor.WHITE
         + hunters;

      for (Player player : Bukkit.getOnlinePlayers()) {
         player.sendActionBar(message);
      }
   }

   private void setupTeamChaos() {
      if (this.activeMode == GameModeType.TEAM_CHAOS) {
         ScoreboardManager manager = Bukkit.getScoreboardManager();
         if (manager != null) {
            Scoreboard scoreboard = manager.getMainScoreboard();
            Team red = this.getOrCreateTeam(scoreboard, "lr_red", ChatColor.RED, false);
            Team blue = this.getOrCreateTeam(scoreboard, "lr_blue", ChatColor.BLUE, false);
            this.clearTeam(red);
            this.clearTeam(blue);
            ArrayList<Player> players = new ArrayList<>();

            for (UUID id : this.activePlayers) {
               Player player = Bukkit.getPlayer(id);
               if (player != null) {
                  players.add(player);
               }
            }

            Collections.shuffle(players, this.random);
            ArrayList<Player> reds = new ArrayList<>();
            ArrayList<Player> blues = new ArrayList<>();

            for (int i = 0; i < players.size(); i++) {
               Player player = players.get(i);
               boolean isRed = i % 2 == 0;
               (isRed ? red : blue).addEntry(player.getName());
               this.playerTeams.put(player.getUniqueId(), isRed ? "lr_red" : "lr_blue");
               (isRed ? reds : blues).add(player);
            }

            this.assignTeamChaosRoles(reds);
            this.assignTeamChaosRoles(blues);
            this.broadcast(
               ""
                  + ChatColor.GOLD
                  + ChatColor.BOLD
                  + "TEAM CHAOS! "
                  + ChatColor.RED
                  + "Red "
                  + ChatColor.GRAY
                  + "vs "
                  + ChatColor.BLUE
                  + "Blue"
                  + ChatColor.GRAY
                  + " — the wall drops at lava Y100!"
            );
         }
      }
   }

   private void assignTeamChaosRoles(List<Player> team) {
      for (int i = 0; i < team.size(); i++) {
         String role = i == 0 ? "TNT_BOW" : (i % 2 == 1 ? "BOW" : "SWORD");
         this.teamChaosRoles.put(team.get(i).getUniqueId(), role);
      }
   }

   private Map<UUID, Location> computeTeamChaosSpawns(World world, ArenaCenter center, List<Player> participants) {
      HashMap<UUID, Location> result = new HashMap<>();
      int offset = Math.max(6, this.plugin.settings().round().arenaDiameter() / 4);
      int redIndex = 0;
      int blueIndex = 0;

      for (Player player : participants) {
         boolean red = "lr_red".equals(this.playerTeams.get(player.getUniqueId()));
         int idx = red ? redIndex++ : blueIndex++;
         int x = red ? center.x() - offset : center.x() + offset;
         int z;
         Location loc = this.arenaService.safeSurfaceLocation(world, x + 0.5, (z = center.z() + (idx % 2 == 0 ? 1 : -1) * ((idx + 1) / 2) * 2) + 0.5);
         if (loc == null) {
            loc = this.arenaService.emergencyAboveGround(world, x + 0.5, z + 0.5);
         }

         result.put(player.getUniqueId(), loc);
      }

      return result;
   }

   private void giveTeamChaosKit(Player player) {
      boolean red = "lr_red".equals(this.playerTeams.get(player.getUniqueId()));
      int protection = this.plugin.gamemodes().settings(this.activeMode).config().getInt("teamChaos.protectionLevel", 1);
      Color color = red ? Color.RED : Color.BLUE;
      PlayerInventory inv = player.getInventory();
      inv.setHelmet(this.teamArmorPiece(Material.LEATHER_HELMET, color, protection));
      inv.setChestplate(this.teamArmorPiece(Material.LEATHER_CHESTPLATE, color, protection));
      inv.setLeggings(this.teamArmorPiece(Material.LEATHER_LEGGINGS, color, protection));
      inv.setBoots(this.teamArmorPiece(Material.LEATHER_BOOTS, color, protection));
      String var6 = this.teamChaosRoles.getOrDefault(player.getUniqueId(), "SWORD");
      switch (var6) {
         case "TNT_BOW":
            inv.addItem(new ItemStack[]{this.makeTntBow()});
            inv.addItem(new ItemStack[]{new ItemStack(Material.ARROW, 1)});
            break;
         case "BOW":
            inv.addItem(new ItemStack[]{new ItemStack(Material.BOW)});
            inv.addItem(new ItemStack[]{new ItemStack(Material.ARROW, 1)});
            break;
         default:
            inv.addItem(new ItemStack[]{new ItemStack(Material.IRON_SWORD)});
      }
   }

   private ItemStack teamArmorPiece(Material material, Color color, int protection) {
      ItemStack item = new ItemStack(material);
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         if (meta instanceof LeatherArmorMeta leather) {
            leather.setColor(color);
         }

         meta.addEnchant(Enchantment.BINDING_CURSE, 1, true);
         if (protection > 0) {
            meta.addEnchant(Enchantment.PROTECTION, protection, true);
         }

         item.setItemMeta(meta);
      }

      return item;
   }

   private ItemStack makeTntBow() {
      ItemStack bow = new ItemStack(Material.BOW);
      ItemMeta meta = bow.getItemMeta();
      if (meta != null) {
         meta.setDisplayName("" + ChatColor.RED + ChatColor.BOLD + "TNT Bow");
         if (meta instanceof Damageable damageable) {
            damageable.setDamage(Material.BOW.getMaxDurability() - 1);
         }

         bow.setItemMeta(meta);
      }

      return bow;
   }

   private void buildTeamChaosWall(World world) {
      if (this.activeMode == GameModeType.TEAM_CHAOS && world != null && this.arenaCenter != null && this.arenaBounds != null) {
         FileConfiguration config = this.plugin.gamemodes().settings(this.activeMode).config();
         this.wallX = this.arenaCenter.x();
         this.wallMinZ = this.arenaBounds.minZ();
         this.wallMaxZExclusive = this.arenaBounds.maxZExclusive();
         this.wallBaseY = Math.max(world.getMinHeight(), config.getInt("teamChaos.wallBaseY", -64));
         this.wallTopY = Math.min(world.getMaxHeight() - 1, config.getInt("teamChaos.wallTopY", 180));
         this.wallActive = true;
         this.fillWall(Material.OBSIDIAN, false, null);
         this.plugin
            .logGame(
               "Team Chaos wall building: x="
                  + this.wallX
                  + ", z="
                  + this.wallMinZ
                  + ".."
                  + this.wallMaxZExclusive
                  + ", y="
                  + this.wallBaseY
                  + ".."
                  + this.wallTopY
                  + "."
            );
      }
   }

   private void maybeRemoveTeamChaosWall() {
      if (this.wallActive) {
         FileConfiguration config = this.plugin.gamemodes().settings(this.activeMode).config();
         int removeAt = config.getInt("teamChaos.wallRemoveLavaY", 100);
         if (this.currentY >= removeAt) {
            this.wallActive = false;
            int warning = Math.max(0, config.getInt("teamChaos.wallWarningSeconds", 10));
            this.plugin.logGame("Team Chaos wall warning started at lavaY=" + this.currentY + " (" + warning + "s).");
            if (warning == 0) {
               this.dropTeamChaosWall();
            } else {
               this.startWallCountdown(warning);
            }
         }
      }
   }

   /** Counts down before the wall drops: chat at the start and the last 5 seconds, a title and a tick every second. */
   private void startWallCountdown(final int seconds) {
      BukkitTask task = new BukkitRunnable() {
         int left = seconds;

         public void run() {
            if (!GameManager.this.isLavaRising()) {
               this.cancel();
            } else if (this.left <= 0) {
               this.cancel();
               GameManager.this.dropTeamChaosWall();
            } else {
               if (this.left == seconds || this.left <= 5) {
                  GameManager.this.broadcast(
                     ChatColor.RED + "" + ChatColor.BOLD + "The wall falls in " + this.left + " second" + (this.left == 1 ? "" : "s") + "!"
                  );
               }

               for (Player player : Bukkit.getOnlinePlayers()) {
                  player.sendTitle(ChatColor.RED + "" + ChatColor.BOLD + this.left, ChatColor.GOLD + "The wall is about to fall!", 0, 25, 5);
               }

               GameManager.this.playSound(Sound.BLOCK_NOTE_BLOCK_PLING, 1.0F, this.left <= 3 ? 1.6F : 1.0F);
               this.left--;
            }
         }
      }.runTaskTimer(this.plugin, 0L, 20L);
      this.tasks.add(task);
   }

   private void dropTeamChaosWall() {
      this.fillWall(
         Material.AIR, true, () -> this.broadcast("" + ChatColor.GOLD + ChatColor.BOLD + "THE WALL HAS FALLEN! " + ChatColor.GRAY + "Open combat!")
      );
      this.plugin.logGame("Team Chaos wall removal started at lavaY=" + this.currentY + ".");
   }

   private void fillWall(final Material target, final boolean onlyObsidian, final Runnable onDone) {
      final World world = this.arenaService.mainWorld();
      if (world == null) {
         if (onDone != null) {
            onDone.run();
         }
      } else {
         final int x = this.wallX;
         final int maxZExclusive = this.wallMaxZExclusive;
         final int baseY = this.wallBaseY;
         final int topY = this.wallTopY;
         BukkitTask task = (new BukkitRunnable() {
            int z;
            final GameManager this$0;

            {
               Objects.requireNonNull(GameManager.this);
               this.this$0 = GameManager.this;
               this.z = this.this$0.wallMinZ;
            }

            public void run() {
               int processed = 0;

               while (processed < 8 && this.z < maxZExclusive) {
                  for (int y = baseY; y <= topY; y++) {
                     Block block = world.getBlockAt(x, y, this.z);
                     if (!onlyObsidian || block.getType() == Material.OBSIDIAN) {
                        block.setType(target, false);
                     }
                  }

                  processed++;
                  this.z++;
               }

               if (this.z >= maxZExclusive) {
                  this.cancel();
                  if (onDone != null) {
                     onDone.run();
                  }
               }
            }
         }).runTaskTimer(this.plugin, 0L, 1L);
         this.tasks.add(task);
      }
   }

   private void applyGamemodeEffects(Player player) {
      FileConfiguration config = this.plugin.gamemodes().settings(this.activeMode).config();
      this.setScale(player, config.getDouble("scale", 1.0));
      int ticks = 72000;
      if (this.activeMode == GameModeType.LOW_GRAVITY || config.getBoolean("slowFalling", false)) {
         player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, ticks, 0, false, false, false));
      }

      int jumpBoost = config.getInt("jumpBoostLevel", 0);
      if (this.activeMode == GameModeType.LOW_GRAVITY && this.bedrockLowGravityFallbackEnabled() && this.bedrockPlayerDetector.isBedrockPlayer(player)) {
         jumpBoost = Math.max(jumpBoost, config.getInt("bedrockFallback.jumpBoostLevel", 3));
         player.addPotionEffect(
            new PotionEffect(PotionEffectType.SLOW_FALLING, ticks, Math.max(0, config.getInt("bedrockFallback.slowFallingLevel", 1) - 1), false, false, false)
         );
      }

      if (jumpBoost > 0) {
         player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ticks, jumpBoost - 1, false, false, false));
      }

      double maxHealth = 20.0;
      if (this.activeMode == GameModeType.JUGGERNAUT && player.getUniqueId().equals(this.juggernaut)) {
         maxHealth = 20.0 * config.getDouble("juggernautHealthMultiplier", 2.0);
         int resistance = config.getInt("juggernautResistanceLevel", 2);
         if (resistance > 0) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, resistance - 1, false, false, false));
         }
      }

      this.setMaxHealth(player, maxHealth);
      if (maxHealth > 20.0) {
         player.setHealth(maxHealth);
      }

      this.resetConfiguredAttributes(player);
      this.applyConfiguredAttributes(player);
   }

   private boolean bedrockLowGravityFallbackEnabled() {
      return this.plugin.gamemodes().settings(GameModeType.LOW_GRAVITY).config().getBoolean("bedrockFallback.enabled", true);
   }

   private void startBedrockLowGravityLoop() {
      if (this.activeMode == GameModeType.LOW_GRAVITY && this.bedrockLowGravityFallbackEnabled()) {
         FileConfiguration config = this.plugin.gamemodes().settings(GameModeType.LOW_GRAVITY).config();
         final double maxFallSpeed = -Math.abs(config.getDouble("bedrockFallback.maxFallSpeed", 0.12));
         BukkitTask task = (new BukkitRunnable() {
               final GameManager this$0;

               {
                  Objects.requireNonNull(GameManager.this);
                  this.this$0 = GameManager.this;
               }

               public void run() {
                  if (this.this$0.activeMode == GameModeType.LOW_GRAVITY && this.this$0.isRoundActive()) {
                     for (Player player : this.this$0.alivePlayers()) {
                        Vector velocity;
                        if (this.this$0.bedrockPlayerDetector.isBedrockPlayer(player)
                           && !player.isOnGround()
                           && !player.isFlying()
                           && !player.isGliding()
                           && (velocity = player.getVelocity()).getY() < maxFallSpeed) {
                           player.setVelocity(velocity.setY(maxFallSpeed));
                        }
                     }
                  } else {
                     this.cancel();
                  }
               }
            })
            .runTaskTimer(this.plugin, 0L, Math.max(1L, config.getLong("bedrockFallback.velocityIntervalTicks", 2L)));
         this.tasks.add(task);
      }
   }

   private void clearGamemodeEffects(Player player) {
      this.plugin.logGame("clearGamemodeEffects() for: " + player.getName());
      this.plugin.logGame("  - Resetting scale to 1.0");
      this.setScale(player, 1.0);
      this.plugin.logGame("  - Resetting max health to 20.0");
      this.setMaxHealth(player, 20.0);
      this.plugin.logGame("  - Removing potion effects");
      player.removePotionEffect(PotionEffectType.SLOW_FALLING);
      player.removePotionEffect(PotionEffectType.JUMP_BOOST);
      player.removePotionEffect(PotionEffectType.FIRE_RESISTANCE);
      player.removePotionEffect(PotionEffectType.RESISTANCE);
      player.removePotionEffect(PotionEffectType.ABSORPTION);
      player.removePotionEffect(PotionEffectType.REGENERATION);
      player.removePotionEffect(PotionEffectType.GLOWING);
      this.plugin.logGame("  - Removing from teams");
      this.removeFromTeams(player);
      this.plugin.logGame("  - Resetting configured attributes");
      this.resetConfiguredAttributes(player);
      this.plugin.logGame("clearGamemodeEffects() complete");
   }

   private void applyCelebrationEffects(Player player) {
      int ticks = (this.plugin.settings().celebration().seconds() + 10) * 20;
      player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, ticks, 0, false, false, false));
      player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 0, false, false, false));
      player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, ticks, 3, false, false, false));
      player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, ticks, 1, false, false, false));
   }

   private void setScale(Player player, double scale) {
      AttributeInstance attribute = player.getAttribute(Attribute.SCALE);
      if (attribute != null) {
         attribute.setBaseValue(Math.max(0.0625, Math.min(16.0, scale)));
      }
   }

   private void setMaxHealth(Player player, double maxHealth) {
      AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
      if (attribute != null) {
         attribute.setBaseValue(maxHealth);
         if (player.getHealth() > maxHealth) {
            player.setHealth(maxHealth);
         }
      }
   }

   private void applyConfiguredAttributes(Player player) {
      ConfigurationSection section = this.plugin.gamemodes().settings(this.activeMode).config().getConfigurationSection("attributes");
      if (section != null) {
         for (String key : section.getKeys(false)) {
            Attribute attribute = this.resolveAttribute(key);
            if (attribute == null) {
               this.plugin.getLogger().warning("[LavaRising] Unknown attribute '" + key + "' in " + this.activeMode.id() + ".yml");
            } else {
               AttributeInstance instance = player.getAttribute(attribute);
               if (instance != null) {
                  instance.setBaseValue(section.getDouble(key));
                  this.managedAttributes.add(attribute);
               }
            }
         }
      }
   }

   private void resetConfiguredAttributes(Player player) {
      for (Attribute attribute : this.managedAttributes) {
         AttributeInstance instance = player.getAttribute(attribute);
         if (instance != null) {
            instance.setBaseValue(instance.getDefaultValue());
         }
      }
   }

   private Attribute resolveAttribute(String key) {
      try {
         String name = key.trim().toLowerCase(Locale.ROOT);
         if (name.startsWith("minecraft:")) {
            name = name.substring("minecraft:".length());
         }

         return (Attribute)Registry.ATTRIBUTE.get(NamespacedKey.minecraft(name));
      } catch (RuntimeException var3) {
         return null;
      }
   }

   private void announceGamemode(GameModeType mode) {
      GamemodeSettings modeSettings = this.plugin.gamemodes().settings(mode);
      this.broadcast(ChatColor.GRAY + "Gamemode: " + modeSettings.coloredName());
      List<String> description = modeSettings.description();
      String subtitle = description.isEmpty() ? "" : ChatColor.GRAY + description.get(0);

      for (Player player : Bukkit.getOnlinePlayers()) {
         player.sendTitle(modeSettings.coloredName(), subtitle, 10, 60, 20);
      }

      this.plugin.logGame("Gamemode announced: " + mode.id() + ".");
   }

   private void announceNoBlockRoundIfNeeded() {
      if (!this.buildingBlocksGivenThisRound()) {
         this.broadcast("" + ChatColor.RED + ChatColor.BOLD + "NO BLOCKS ARE GIVEN THIS ROUND, GATHER YOUR OWN!");
      }
   }

   private boolean buildingBlocksGivenThisRound() {
      LavaConfig.Round round = this.plugin.settings().round();
      return this.plugin.gamemodes().settings(this.activeMode).givesBuildingBlocks()
         && round.giveBlocks()
         && round.blockGiveRate() > 0
         && round.maxGivenBlocks() > 0;
   }

   private void scheduleCountdown() {
      int seconds;
      for (int left = seconds = this.plugin.settings().start().countdownSeconds(); left >= 1; left--) {
         int secondsLeft = left;
         BukkitTask task = Bukkit.getScheduler()
            .runTaskLater(
               this.plugin,
               () -> {
                  if (this.state == GameState.COUNTDOWN) {
                     String message = ChatColor.YELLOW
                        + "Game starting in "
                        + ChatColor.WHITE
                        + secondsLeft
                        + ChatColor.YELLOW
                        + " second"
                        + (secondsLeft == 1 ? "" : "s")
                        + ".";
                     this.broadcast(message);

                     for (Player player : this.alivePlayers()) {
                        player.sendActionBar(message);
                     }

                     this.playSound(Sound.BLOCK_NOTE_BLOCK_PLING, 1.0F, secondsLeft <= 3 ? 1.6F : 1.0F);
                  }
               },
               (seconds - left) * 20L
            );
         this.tasks.add(task);
      }

      BukkitTask begin = Bukkit.getScheduler().runTaskLater(this.plugin, this::beginRound, seconds * 20L);
      this.tasks.add(begin);
   }

   private void beginRound() {
      if (this.state == GameState.COUNTDOWN) {
         this.state = GameState.RUNNING;
         this.plugin.getServer().getPluginManager().callEvent(new LavaRoundStartedEvent(this.currentRoundId, this.roundParticipants));
         World world = this.arenaService.mainWorld();
         this.setRoundPvp(world, false, "round live until lava Y=" + this.plugin.settings().round().pvpEnableY());

         for (Player player : this.alivePlayers()) {
            if (this.shouldManageGameMode(player)) {
               player.setGameMode(GameMode.SURVIVAL);
            }
         }

         this.broadcast("" + ChatColor.RED + ChatColor.BOLD + "LAVA RISING HAS STARTED!");
         this.startActionBarLoop();
         this.scheduleIntegrityLoop();
         this.startLuckyLoop();
         this.startGracePeriod();
         this.scheduleSpeedVote(this.plugin.getConfig().getInt("speedVote.afterSeconds", 180));
         this.plugin
            .logGame(
               "Round live: pvp=false until lavaY="
                  + this.plugin.settings().round().pvpEnableY()
                  + ", lavaStartY="
                  + this.roundStartLavaY()
                  + ", deathmatchStartY="
                  + this.plugin.settings().round().deathmatchStartY()
                  + ", maxY="
                  + this.plugin.settings().round().maxLavaY()
                  + "."
            );
      }
   }

   private void scheduleNextLavaRise() {
      if (this.isLavaRising() && !this.inGrace && !this.suddenDeathHold && this.currentY < this.plugin.settings().round().maxLavaY()) {
         LavaPhase phase = this.phaseForNextLayer();
         double seconds = this.lavaSpeedBypassSeconds == null ? this.plugin.settings().lavaSpeed(phase) * this.lavaSpeedMultiplier : this.lavaSpeedBypassSeconds;
         long delay = Math.max(1L, Math.round(seconds * 20.0));
         BukkitTask task = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (this.isLavaRising() && this.currentY < this.plugin.settings().round().maxLavaY()) {
               this.currentY++;
               if (this.state == GameState.RUNNING && this.currentY >= this.plugin.settings().round().deathmatchStartY()) {
                  this.startDeathmatch();
               }

               this.applyBorderPhase();
               this.maybeRemoveTeamChaosWall();
               this.handleSurfaceDifficulty();
               this.announcePhaseChange();
               this.fillLavaLayerBatched(this.currentY, seconds, () -> {
                  this.broadcastMilestone(this.currentY);
                  this.giveRoundBlocks();
                  this.checkWinCondition();
                  this.scheduleNextLavaRise();
               });
            }
         }, delay);
         this.tasks.add(task);
      }
   }

   private void fillLavaLayerBatched(final int y, double secondsPerLayer, final Runnable whenDone) {
      if (this.arenaBounds != null && this.arenaCenter != null) {
         final Queue<ChunkKey> chunks = this.arenaChunks();
         final int chunksThisTick = this.lavaChunkBudgetFor(secondsPerLayer);
         if (chunksThisTick >= chunks.size()) {
            int changed = 0;

            while (!chunks.isEmpty()) {
               ChunkKey key = chunks.remove();
               World world = Bukkit.getWorld(key.worldName());
               if (world != null) {
                  changed += this.fillLavaLayerInChunk(world.getChunkAt(key.x(), key.z()), y);
               }
            }

            this.plugin
               .logGame(
                  "Lava layer filled: y="
                     + y
                     + ", changedBlocks="
                     + changed
                     + ", phase="
                     + this.phaseForNextLayer().configKey()
                     + ", chunksPerTick=instant, alive="
                     + this.alivePlayers().size()
                     + "."
               );
            whenDone.run();
         } else {
            BukkitRunnable runnable = new BukkitRunnable() {
               private int changed;
               final GameManager this$0;

               {
                  Objects.requireNonNull(GameManager.this);
                  this.this$0 = GameManager.this;
               }

               public void run() {
                  if (!this.this$0.isLavaRising()) {
                     this.cancel();
                  } else {
                     for (int i = 0; i < chunksThisTick && !chunks.isEmpty(); i++) {
                        ChunkKey key = chunks.remove();
                        World world = Bukkit.getWorld(key.worldName());
                        if (world != null) {
                           this.changed = this.changed + this.this$0.fillLavaLayerInChunk(world.getChunkAt(key.x(), key.z()), y);
                        }
                     }

                     if (chunks.isEmpty()) {
                        this.cancel();
                        this.this$0
                           .plugin
                           .logGame(
                              "Lava layer filled: y="
                                 + y
                                 + ", changedBlocks="
                                 + this.changed
                                 + ", phase="
                                 + this.this$0.phaseForNextLayer().configKey()
                                 + ", chunksPerTick="
                                 + chunksThisTick
                                 + ", alive="
                                 + this.this$0.alivePlayers().size()
                                 + "."
                           );
                        whenDone.run();
                     }
                  }
               }
            };
            BukkitTask task = runnable.runTaskTimer(this.plugin, 0L, 1L);
            this.tasks.add(task);
         }
      } else {
         whenDone.run();
      }
   }

   private int lavaChunkBudgetFor(double secondsPerLayer) {
      LavaConfig.Performance performance = this.plugin.settings().performance();
      return this.lavaSpeedBypassSeconds == null && !(secondsPerLayer <= performance.fastLavaSpeedThreshold())
         ? performance.lavaChunksPerTick()
         : Math.max(performance.lavaChunksPerTick(), performance.fastLavaChunksPerTick());
   }

   private int fillLavaLayerInChunk(Chunk chunk, int y) {
      if (this.arenaBounds == null) {
         return 0;
      } else {
         int minX = Math.max(this.arenaBounds.minX(), chunk.getX() << 4);
         int maxX = Math.min(this.arenaBounds.maxXExclusive() - 1, (chunk.getX() << 4) + 15);
         int minZ = Math.max(this.arenaBounds.minZ(), chunk.getZ() << 4);
         int maxZ = Math.min(this.arenaBounds.maxZExclusive() - 1, (chunk.getZ() << 4) + 15);
         int changed = 0;
         World world = chunk.getWorld();

         for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
               Block block = world.getBlockAt(x, y, z);
               if (this.isLavaFillTarget(block.getType())) {
                  this.setCoveredBlockToLava(block);
                  changed++;
               }
            }
         }

         return changed;
      }
   }

   private void scheduleIntegrityLoop() {
      BukkitTask task = (new BukkitRunnable() {
         final GameManager this$0;

         {
            Objects.requireNonNull(GameManager.this);
            this.this$0 = GameManager.this;
         }

         public void run() {
            if (this.this$0.isLavaRising() && this.this$0.arenaBounds != null && this.this$0.currentY >= this.this$0.roundStartLavaY()) {
               if (this.this$0.integrityQueue.isEmpty()) {
                  this.this$0.integrityQueue.addAll(this.this$0.arenaChunks());
               }

               int repairs = 0;
               int limit = this.this$0.plugin.settings().performance().integrityChunksPerTick();

               for (int i = 0; i < limit && !this.this$0.integrityQueue.isEmpty(); i++) {
                  ChunkKey key = this.this$0.integrityQueue.remove();
                  World world = Bukkit.getWorld(key.worldName());
                  if (world != null && world.isChunkLoaded(key.x(), key.z())) {
                     int startY = this.this$0.integrityRepairCursor.getOrDefault(key, this.this$0.roundStartLavaY());
                     int endY = Math.min(this.this$0.currentY, startY + this.this$0.plugin.settings().performance().integrityVerticalBatch() - 1);
                     repairs += this.this$0.repairChunkVerticalRange(world.getChunkAt(key.x(), key.z()), startY, endY);
                     if (endY >= this.this$0.currentY) {
                        this.this$0.integrityRepairCursor.put(key, this.this$0.roundStartLavaY());
                     } else {
                        this.this$0.integrityRepairCursor.put(key, endY + 1);
                        this.this$0.integrityQueue.add(key);
                     }
                  }
               }

               if (repairs > 0) {
                  this.this$0.plugin.logGame("Lava integrity background repair: repairedBlocks=" + repairs + ".");
               }
            }
         }
      }).runTaskTimer(this.plugin, 40L, 40L);
      this.tasks.add(task);
   }

   private int repairChunkVerticalRange(Chunk chunk, int minY, int maxY) {
      if (this.arenaBounds == null) {
         return 0;
      } else {
         World world = chunk.getWorld();
         int minX = Math.max(this.arenaBounds.minX(), chunk.getX() << 4);
         int maxX = Math.min(this.arenaBounds.maxXExclusive() - 1, (chunk.getX() << 4) + 15);
         int minZ = Math.max(this.arenaBounds.minZ(), chunk.getZ() << 4);
         int maxZ = Math.min(this.arenaBounds.maxZExclusive() - 1, (chunk.getZ() << 4) + 15);
         int yStart = Math.max(minY, world.getMinHeight());
         int yEnd = Math.min(maxY, world.getMaxHeight() - 1);
         int changed = 0;

         for (int y = yStart; y <= yEnd; y++) {
            for (int x = minX; x <= maxX; x++) {
               for (int z = minZ; z <= maxZ; z++) {
                  Block block = world.getBlockAt(x, y, z);
                  if (this.isLavaFillTarget(block.getType())) {
                     this.setCoveredBlockToLava(block);
                     changed++;
                  }
               }
            }
         }

         return changed;
      }
   }

   /**
    * Sudden death at round.deathmatchStartY: PVP forced on, the border closes to suddenDeath.borderDiameter, and the
    * lava holds for suddenDeath.seconds. Then it rises to round.maxLavaY (above round.buildCapY), so whoever is left
    * burns; the lowest health goes first. suddenDeath.stalemateSeconds after the top is reached, any survivors draw.
    */
   private void startDeathmatch() {
      if (this.state == GameState.RUNNING) {
         this.state = GameState.DEATHMATCH;
         FileConfiguration config = this.plugin.getConfig();
         int seconds = Math.max(0, config.getInt("suddenDeath.seconds", 300));
         double diameter = Math.max(1.0, config.getDouble("suddenDeath.borderDiameter", 20.0));
         long shrink = Math.max(1L, config.getLong("suddenDeath.borderShrinkSeconds", 30L));
         World world = this.arenaService.mainWorld();
         if (world != null && this.arenaCenter != null) {
            this.setRoundPvp(world, true, "sudden death");
            WorldBorder border = world.getWorldBorder();
            border.setDamageAmount(this.plugin.settings().deathmatch().borderDamage() ? 0.2 : 0.0);
            border.setCenter(this.arenaCenter.x() + 0.5, this.arenaCenter.z() + 0.5);
            border.setSize(diameter, TimeUnit.SECONDS, shrink);
         }

         this.speedVote.close();
         this.broadcast(
            ChatColor.DARK_RED + "" + ChatColor.BOLD + "SUDDEN DEATH! " + ChatColor.RED + "The border closes to " + (int)diameter + " blocks. "
               + (seconds > 0 ? "In " + formatClock(seconds) + " the lava rises to the top and the lowest health burns first!" : "The lava rises to the top!")
         );
         if (seconds > 0) {
            this.suddenDeathHold = true;
            this.suddenDeathSecondsLeft = seconds;
            BukkitTask task = new BukkitRunnable() {
               public void run() {
                  GameManager game = GameManager.this;
                  if (!game.suddenDeathHold || !game.isLavaRising()) {
                     this.cancel();
                  } else if (--game.suddenDeathSecondsLeft <= 0) {
                     this.cancel();
                     game.suddenDeathHold = false;
                     game.broadcast(ChatColor.DARK_RED + "" + ChatColor.BOLD + "TIME'S UP! " + ChatColor.RED + "The lava is rising to the top!");
                     game.playSound(Sound.ENTITY_WITHER_SPAWN, 1.0F, 0.8F);
                     game.scheduleNextLavaRise();
                  } else if (game.suddenDeathSecondsLeft == 60 || game.suddenDeathSecondsLeft == 30 || game.suddenDeathSecondsLeft <= 10) {
                     game.broadcast(ChatColor.RED + "The lava rises to the top in " + ChatColor.WHITE + formatClock(game.suddenDeathSecondsLeft) + ChatColor.RED + "!");
                  }
               }
            }.runTaskTimer(this.plugin, 20L, 20L);
            this.tasks.add(task);
         }

         this.plugin.logGame("Sudden death started at lavaY=" + this.currentY + ": border=" + diameter + ", hold=" + seconds + "s.");
      }
   }

   private int gracePeriodSeconds() {
      int global = this.plugin.getConfig().getInt("round.gracePeriodSeconds", 300);
      return Math.max(0, this.plugin.gamemodes().settings(this.activeMode).config().getInt("gracePeriodSeconds", global));
   }

   /** The lava waits gracePeriodSeconds (per gamemode) before it starts rising; PVP stays off until pvpEnableY as usual. */
   private void startGracePeriod() {
      int seconds = this.gracePeriodSeconds();
      if (seconds <= 0) {
         this.scheduleNextLavaRise();
      } else {
         this.inGrace = true;
         this.graceSecondsLeft = seconds;
         this.broadcast(
            ChatColor.GOLD + "" + ChatColor.BOLD + "GRACE PERIOD " + ChatColor.WHITE + formatClock(seconds) + ChatColor.GRAY
               + " - gear up! The lava starts rising when it ends."
         );
         BukkitTask task = new BukkitRunnable() {
            public void run() {
               GameManager game = GameManager.this;
               if (!game.inGrace || !game.isLavaRising()) {
                  this.cancel();
               } else if (--game.graceSecondsLeft <= 0) {
                  this.cancel();
                  game.endGracePeriod();
               } else if (game.graceSecondsLeft == 60 || game.graceSecondsLeft == 30 || game.graceSecondsLeft <= 10) {
                  game.broadcast(ChatColor.GOLD + "The lava starts rising in " + ChatColor.WHITE + formatClock(game.graceSecondsLeft) + ChatColor.GOLD + "!");
               }
            }
         }.runTaskTimer(this.plugin, 20L, 20L);
         this.tasks.add(task);
         this.plugin.logGame("Grace period started: " + seconds + "s (mode " + this.activeMode.id() + ").");
      }
   }

   void endGracePeriod() {
      if (this.inGrace) {
         this.inGrace = false;
         this.graceSecondsLeft = 0;
         this.broadcast(ChatColor.RED + "" + ChatColor.BOLD + "THE GRACE PERIOD IS OVER! " + ChatColor.GOLD + "The lava is rising!");

         for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendTitle(ChatColor.RED + "" + ChatColor.BOLD + "LAVA RISING", ChatColor.GOLD + "The grace period is over", 5, 40, 10);
         }

         this.playSound(Sound.ENTITY_BLAZE_SHOOT, 1.0F, 0.6F);
         this.plugin.logGame("Grace period over at lavaY=" + this.currentY + ".");
         this.scheduleNextLavaRise();
      }
   }

   boolean isInGrace() {
      return this.inGrace;
   }

   static String formatClock(int seconds) {
      int s = Math.max(0, seconds);
      return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
   }

   /** Index of the last border phase (sorted by lavaY) whose lavaY the lava has reached, or -1. */
   static int borderPhaseFor(int lavaY, List<int[]> phases) {
      int found = -1;

      for (int i = 0; i < phases.size(); i++) {
         if (lavaY >= phases.get(i)[0]) {
            found = i;
         }
      }

      return found;
   }

   /** border.phases: [{lavaY, diameter, shrinkSeconds}], sorted by lavaY. */
   private List<int[]> borderPhases() {
      List<int[]> phases = new ArrayList<>();

      for (Map<?, ?> raw : this.plugin.getConfig().getMapList("border.phases")) {
         try {
            int y = Integer.parseInt(String.valueOf(raw.get("lavaY")));
            int diameter = (int)Math.round(Double.parseDouble(String.valueOf(raw.get("diameter"))));
            Object shrinkRaw = raw.get("shrinkSeconds");
            int shrink = shrinkRaw == null ? 30 : Integer.parseInt(String.valueOf(shrinkRaw));
            phases.add(new int[]{y, Math.max(1, diameter), Math.max(1, shrink)});
         } catch (RuntimeException var8) {
            this.plugin.getLogger().warning("[LavaRising] Ignoring bad border.phases entry: " + raw);
         }
      }

      phases.sort(Comparator.comparingInt(phase -> phase[0]));
      return phases;
   }

   private void applyBorderPhase() {
      if (this.state == GameState.RUNNING && this.arenaCenter != null) {
         List<int[]> phases = this.borderPhases();
         int index = borderPhaseFor(this.currentY, phases);
         World world = this.arenaService.mainWorld();
         if (index > this.borderPhaseApplied && world != null) {
            this.borderPhaseApplied = index;
            int[] phase = phases.get(index);
            WorldBorder border = world.getWorldBorder();
            border.setCenter(this.arenaCenter.x() + 0.5, this.arenaCenter.z() + 0.5);
            border.setSize(phase[1], TimeUnit.SECONDS, phase[2]);
            this.broadcast(ChatColor.YELLOW + "" + ChatColor.BOLD + "The border is closing in! " + ChatColor.GRAY + "It shrinks to " + phase[1] + " blocks.");
            this.playSound(Sound.BLOCK_BEACON_DEACTIVATE, 1.0F, 0.8F);
            this.plugin.logGame("Border phase " + index + " at lavaY=" + this.currentY + ": " + phase[1] + " blocks over " + phase[2] + "s.");
         }
      }
   }

   /** After the lava tops out, survivors get suddenDeath.stalemateSeconds; anyone still alive then means a draw. */
   private void scheduleStalemate() {
      if (!this.stalemateScheduled && this.isLavaRising()) {
         this.stalemateScheduled = true;
         int seconds = Math.max(1, this.plugin.getConfig().getInt("suddenDeath.stalemateSeconds", 60));
         BukkitTask task = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (this.isLavaRising() && !this.soloRound) {
               this.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "STALEMATE! " + ChatColor.GRAY + "Nobody outlasted the lava - the round is a draw.");
               this.plugin.logGame("Stalemate: " + this.alivePlayers().size() + " players still alive " + seconds + "s after the lava topped out.");
               this.startCelebration(null, null);
            }
         }, seconds * 20L);
         this.tasks.add(task);
      }
   }

   private void startActionBarLoop() {
      BukkitTask task = (new BukkitRunnable() {
            final GameManager this$0;

            {
               Objects.requireNonNull(GameManager.this);
               this.this$0 = GameManager.this;
            }

            public void run() {
               if (!this.this$0.isLavaRising()) {
                  this.cancel();
               } else {
                  this.this$0.ensureRoundPvpState();
                  String pvp = this.this$0.isPvpEnabled() ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF";
                  String clock = this.this$0.inGrace
                     ? ChatColor.GOLD + "Grace " + ChatColor.WHITE + GameManager.formatClock(this.this$0.graceSecondsLeft) + ChatColor.DARK_GRAY + " | "
                     : (this.this$0.suddenDeathHold
                        ? ChatColor.DARK_RED + "" + ChatColor.BOLD + "SUDDEN DEATH " + ChatColor.WHITE + GameManager.formatClock(this.this$0.suddenDeathSecondsLeft) + ChatColor.DARK_GRAY + " | "
                        : "");
                  String message = clock
                     + ChatColor.RED
                     + "Lava Y "
                     + ChatColor.WHITE
                     + this.this$0.currentY
                     + ChatColor.DARK_GRAY
                     + " | "
                     + ChatColor.GRAY
                     + "PVP "
                     + pvp;

                  for (Player player : Bukkit.getOnlinePlayers()) {
                     player.sendActionBar(message);
                  }
               }
            }
         })
         .runTaskTimer(this.plugin, 0L, 20L);
      this.tasks.add(task);
   }

   private void giveRoundBlocks() {
      if (this.buildingBlocksGivenThisRound()) {
         LavaConfig.Round round = this.plugin.settings().round();
         int juggernautMultiplier = this.activeMode == GameModeType.JUGGERNAUT
            ? Math.max(1, this.plugin.gamemodes().settings(this.activeMode).config().getInt("juggernautBlockMultiplier", 2))
            : 1;

         for (Player player : this.alivePlayers()) {
            int multiplier = player.getUniqueId().equals(this.juggernaut) ? juggernautMultiplier : 1;
            int currentAmount = this.countMaterial(player, this.buildingBlock);
            int missing = round.maxGivenBlocks() * multiplier - currentAmount;
            if (missing > 0) {
               int amount = Math.min(round.blockGiveRate() * multiplier, missing);
               player.getInventory().addItem(new ItemStack[]{new ItemStack(this.buildingBlock, amount)});
            }
         }
      }
   }

   private void applyStartKit(Player player) {
      FileConfiguration config = this.plugin.gamemodes().settings(this.activeMode).config();
      if (this.activeMode == GameModeType.RANGE_RAMPAGE) {
         if (config.getBoolean("startBow", true)) {
            ItemStack bow = new ItemStack(Material.BOW);
            int punch = config.getInt("bowPunchLevel", 1);
            if (punch > 0) {
               bow.addUnsafeEnchantment(Enchantment.PUNCH, punch);
            }

            player.getInventory().addItem(new ItemStack[]{bow});
         }

         int arrows;
         if ((arrows = config.getInt("startArrows", 8)) > 0) {
            player.getInventory().addItem(new ItemStack[]{new ItemStack(Material.ARROW, arrows)});
         }
      } else if (this.activeMode == GameModeType.JUGGERNAUT && player.getUniqueId().equals(this.juggernaut)) {
         if (this.juggernautKits != null && !this.juggernautKits.isEmpty()) {
            this.juggernautKits.giveRandom(player, this.random);
         } else {
            int iron = config.getInt("juggernautIron", 8);
            if (iron > 0) {
               player.getInventory().addItem(new ItemStack[]{new ItemStack(Material.IRON_INGOT, iron)});
            }

            player.getInventory().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
            player.getInventory().setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
            player.getInventory().setBoots(new ItemStack(Material.DIAMOND_BOOTS));
            player.getInventory().setHelmet(new ItemStack(Material.WITHER_SKELETON_SKULL));
         }
      } else if (this.activeMode == GameModeType.TEAM_CHAOS) {
         this.giveTeamChaosKit(player);
      }

      this.applyLavaPlusKit(player);
   }

   private void applyLavaPlusKit(Player player) {
      if (player.getPersistentDataContainer().has(COSMIQ_LAVA_PLUS_KEY, PersistentDataType.BYTE)) {
         this.removeLavaPlusKitItems(player);
         player.getInventory().setChestplate(this.markLavaPlusKitItem(new ItemStack(Material.IRON_CHESTPLATE)));
         player.getInventory().addItem(new ItemStack[]{this.markLavaPlusKitItem(new ItemStack(Material.IRON_PICKAXE))});
         player.getInventory().addItem(new ItemStack[]{this.markLavaPlusKitItem(this.createLavaPlusFireResistancePotion())});
      }
   }

   private ItemStack createLavaPlusFireResistancePotion() {
      ItemStack potion = new ItemStack(Material.POTION);
      PotionMeta meta = (PotionMeta)potion.getItemMeta();
      meta.setBasePotionType(PotionType.AWKWARD);
      meta.addCustomEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 600, 0, false, true, true), true);
      meta.setDisplayName(ChatColor.RED + "Fire Resistance Potion " + ChatColor.GRAY + "(30s)");
      potion.setItemMeta(meta);
      return potion;
   }

   private ItemStack markLavaPlusKitItem(ItemStack item) {
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         meta.getPersistentDataContainer().set(COSMIQ_LAVA_PLUS_KIT_KEY, PersistentDataType.BYTE, (byte)1);
         item.setItemMeta(meta);
      }

      return item;
   }

   private void removeLavaPlusKitItems(Player player) {
      ItemStack[] contents = player.getInventory().getContents();

      for (int index = 0; index < contents.length; index++) {
         ItemStack item = contents[index];
         ItemMeta meta;
         if (item != null
            && !item.getType().isAir()
            && (meta = item.getItemMeta()) != null
            && meta.getPersistentDataContainer().has(COSMIQ_LAVA_PLUS_KIT_KEY, PersistentDataType.BYTE)) {
            contents[index] = null;
         }
      }

      player.getInventory().setContents(contents);
   }

   int clearCosmiqDeliveryItems(Player player) {
      int cleared = 0;
      ItemStack[] contents = player.getInventory().getContents();

      for (int index = 0; index < contents.length; index++) {
         ItemStack item = contents[index];
         if (item != null && !item.getType().isAir() && this.isCosmiqDeliveryItem(item)) {
            contents[index] = null;
            cleared++;
         }
      }

      player.getInventory().setContents(contents);
      return cleared;
   }

   public void handleKill(Player killer) {
      if (killer != null) {
         this.handleKill(new GameManager.KillCredit(killer.getUniqueId(), killer.getName(), GameManager.KillCreditType.DIRECT, 0L));
      }
   }

   public void handleKill(GameManager.KillCredit credit) {
      if (credit != null && this.canCreditKill(credit.killerUuid())) {
         int roundKills = this.kills.merge(credit.killerUuid(), 1, Integer::sum);
         boolean countKill = this.plugin.gamemodes().settings(this.activeMode).countKill();
         if (countKill) {
            this.plugin.leaderboard().recordPlayerKills(credit.killerUuid(), credit.killerName(), 1);
            this.plugin.leaderboard().saveStats();
            this.plugin.leaderboard().updateDisplay();
         }

         this.plugin
            .logGame(
               "Kill credited: player="
                  + credit.killerName()
                  + ", type="
                  + credit.type()
                  + ", roundKills="
                  + roundKills
                  + ", leaderboardKillsIncrement="
                  + (countKill ? "1" : "0")
                  + "."
            );
         Player killer = credit.onlineKiller();
         if (killer != null && this.isActivePlayer(killer)) {
            if (this.activeMode == GameModeType.RANGE_RAMPAGE) {
               int arrows = this.plugin.gamemodes().settings(this.activeMode).config().getInt("arrowsPerKill", 2);
               if (arrows > 0) {
                  killer.getInventory().addItem(new ItemStack[]{new ItemStack(Material.ARROW, arrows)});
                  killer.sendActionBar(ChatColor.GREEN + "+" + arrows + " arrows");
               }
            } else if (this.activeMode == GameModeType.JUGGERNAUT && this.isJuggernaut(killer)) {
               Bukkit.getScheduler().runTask(this.plugin, this::announceJuggernautKill);
            }
         }
      }
   }

   public void recordKillClaim(Player attacker, Player victim) {
      if (attacker != null && victim != null && !attacker.getUniqueId().equals(victim.getUniqueId())) {
         if (this.isPvpEnabled()
            && this.isActivePlayer(attacker)
            && this.isActivePlayer(victim)
            && this.canFight(attacker)
            && this.canFight(victim)
            && !this.isFriendlyFire(attacker, victim)) {
            int claimSeconds = this.plugin.settings().round().killClaimTime();
            if (claimSeconds <= 0) {
               this.killClaims.remove(victim.getUniqueId());
            } else {
               long now = System.currentTimeMillis();
               this.cleanupExpiredKillClaims(now);
               long expiresAt = now + TimeUnit.SECONDS.toMillis(claimSeconds);
               this.killClaims.put(victim.getUniqueId(), new GameManager.KillClaim(attacker.getUniqueId(), attacker.getName(), now, expiresAt));
            }
         }
      }
   }

   public GameManager.KillCredit resolveDeathCredit(Player deadPlayer, Player eventKiller) {
      if (deadPlayer == null) {
         return null;
      } else {
         UUID victimUuid = deadPlayer.getUniqueId();
         GameManager.KillClaim claim = this.killClaims.remove(victimUuid);
         if (eventKiller != null && !eventKiller.getUniqueId().equals(victimUuid) && this.canCreditKill(eventKiller.getUniqueId())) {
            return new GameManager.KillCredit(eventKiller.getUniqueId(), eventKiller.getName(), GameManager.KillCreditType.DIRECT, 0L);
         } else if (claim != null && !claim.attackerUuid().equals(victimUuid)) {
            long now = System.currentTimeMillis();
            return claim.expiresAtMillis() >= now && this.canCreditKill(claim.attackerUuid())
               ? new GameManager.KillCredit(claim.attackerUuid(), claim.attackerName(), GameManager.KillCreditType.CLAIMED, now - claim.hitAtMillis())
               : null;
         } else {
            return null;
         }
      }
   }

   public String deathMessage(Player victim, GameManager.KillCredit credit) {
      if (victim != null && credit != null) {
         GamemodeSettings modeSettings = this.plugin.gamemodes().settings(this.activeMode);
         List<String> messages = modeSettings.deathMessages();
         if (messages.isEmpty()) {
            return null;
         } else {
            String template = messages.get(this.random.nextInt(messages.size()));
            return ChatColor.translateAlternateColorCodes(
               '&',
               template.replace("{killer}", credit.killerName())
                  .replace("{victim}", victim.getName())
                  .replace("{gamemode}", modeSettings.displayName())
                  .replace("{mode}", modeSettings.displayName())
            );
         }
      } else {
         return null;
      }
   }

   private boolean canCreditKill(UUID killerUuid) {
      return this.isCombatLive() && this.roundParticipants.contains(killerUuid);
   }

   private void cleanupExpiredKillClaims(long now) {
      this.killClaims.entrySet().removeIf(entry -> entry.getValue().expiresAtMillis() < now);
   }

   private void startLuckyLoop() {
      if (this.activeMode == GameModeType.LUCKY_LAVA_RUSH) {
         FileConfiguration config = this.plugin.gamemodes().settings(this.activeMode).config();
         final LuckyLootTable loot = new LuckyLootTable(config);
         if (!loot.isEmpty()) {
            int intervalTicks = Math.max(20, config.getInt("luckyIntervalSeconds", 1) * 20);
            final int perDrop = Math.max(1, config.getInt("luckyItemsPerDrop", 1));
            BukkitTask task = (new BukkitRunnable() {
               final GameManager this$0;

               {
                  Objects.requireNonNull(GameManager.this);
                  this.this$0 = GameManager.this;
               }

               public void run() {
                  if (!this.this$0.isLavaRising()) {
                     this.cancel();
                  } else {
                     for (Player player : this.this$0.alivePlayers()) {
                        for (int i = 0; i < perDrop; i++) {
                           for (ItemStack stack : loot.rollFor(this.this$0.random, player.getUniqueId(), this.this$0.currentY, GameManager.holdingsOf(player))) {
                              player.getInventory().addItem(new ItemStack[]{stack});
                           }

                           if (loot.pityLevel(player.getUniqueId()) == 1) {
                              player.sendMessage(ChatColor.LIGHT_PURPLE + "Your luck is rising! " + ChatColor.GRAY + "Better loot gets more likely with every drop until you get an " + ChatColor.LIGHT_PURPLE + ChatColor.BOLD + "ULTRA" + ChatColor.GRAY + ".");
                           }
                        }
                     }
                  }
               }
            }).runTaskTimer(this.plugin, intervalTicks, intervalTicks);
            this.tasks.add(task);
         }
      }
   }

   /** A snapshot of what a player holds (inventory, armor and off-hand) for Lucky Lava Rush's hidden caps and armor matching. */
   static LuckyLootTable.Holdings holdingsOf(Player player) {
      Map<Material, Integer> counts = new HashMap<>();
      int swap = 0;
      int armor = 0;

      for (ItemStack item : player.getInventory().getContents()) {
         if (item != null && !item.getType().isAir()) {
            if (LuckyLootTable.isSwapSnowball(item)) {
               swap += item.getAmount();
            } else {
               counts.merge(item.getType(), item.getAmount(), Integer::sum);
            }

            armor = Math.max(armor, LuckyLootTable.armorLevel(item.getType()));
         }
      }

      ItemStack cursor = player.getItemOnCursor();
      if (cursor != null && !cursor.getType().isAir()) {
         if (LuckyLootTable.isSwapSnowball(cursor)) {
            swap += cursor.getAmount();
         } else {
            counts.merge(cursor.getType(), cursor.getAmount(), Integer::sum);
         }
      }

      final int swapCount = swap;
      final int armorLevel = armor;
      return new LuckyLootTable.Holdings() {
         public int count(Material material) {
            return counts.getOrDefault(material, 0);
         }

         public int swapSnowballs() {
            return swapCount;
         }

         public int armorLevel() {
            return armorLevel;
         }
      };
   }

   private int countMaterial(Player player, Material material) {
      int count = 0;

      for (ItemStack item : player.getInventory().getContents()) {
         if (item != null && item.getType() == material) {
            count += item.getAmount();
         }
      }

      return count;
   }

   private void broadcastMilestone(int y) {
      if (y == this.plugin.settings().round().maxLavaY()) {
         if (this.plugin.settings().round().milestoneMessages()) {
            this.broadcast(ChatColor.DARK_RED + "Lava has reached the top at Y=" + ChatColor.WHITE + y + ChatColor.DARK_RED + ".");
         }

         this.playSound(Sound.BLOCK_BELL_USE, 1.0F, 0.5F);
         this.scheduleStalemate();
      }
   }

   private void announcePhaseChange() {
      LavaPhase phase = this.phaseForLayer(this.currentY);
      if (phase != this.lastLavaPhase) {
         this.lastLavaPhase = phase;
         double speed = this.lavaSpeedBypassSeconds == null ? this.plugin.settings().lavaSpeed(phase) : this.lavaSpeedBypassSeconds;
         String message;
         if (this.plugin.settings().round().milestoneMessages() && (message = this.phaseChatMessage(phase, speed)) != null) {
            this.broadcast(message);
         }

         this.playSound(this.phaseSound(phase), 1.0F, this.phasePitch(phase));
         String title;
         if (this.plugin.settings().round().phaseTitles() && (title = this.phaseTitle(phase)) != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
               player.sendTitle(title, "", 10, 50, 20);
            }
         }

         this.plugin.logGame("Lava phase reached: " + phase.configKey() + " at Y=" + this.currentY + ", speed=" + this.formatSeconds(speed) + "s.");
      }
   }

   private String phaseTitle(LavaPhase phase) {
      return switch (phase) {
         case Y0_TO_Y60 -> "" + ChatColor.WHITE + ChatColor.BOLD + "Y=0";
         case Y60_TO_Y100 -> "" + ChatColor.GREEN + ChatColor.BOLD + "Y=60";
         case Y100_TO_DEATHMATCH -> "" + ChatColor.RED + ChatColor.BOLD + "Y=100";
         case DEATHMATCH_TO_TOP -> "" + ChatColor.DARK_RED + ChatColor.BOLD + "SUDDEN DEATH";
         case START_TO_Y0 -> null;
      };
   }

   private String phaseChatMessage(LavaPhase phase, double speed) {
      String rate = ChatColor.DARK_GRAY + " (1 block / " + this.formatSeconds(speed) + "s)";
      String template = this.plugin.settings().round().milestoneMessageTemplates().get(phase);
      if (template != null && !template.isBlank()) {
         String y = switch (phase) {
            case Y0_TO_Y60 -> "0";
            case Y60_TO_Y100 -> "60";
            case Y100_TO_DEATHMATCH -> "100";
            case DEATHMATCH_TO_TOP -> Integer.toString(this.plugin.settings().round().deathmatchStartY());
            case START_TO_Y0 -> Integer.toString(this.roundStartLavaY());
         };
         return this.colorTemplate(template).replace("{rate}", rate).replace("{speed}", this.formatSeconds(speed)).replace("{y}", y);
      } else {
         return null;
      }
   }

   private String colorTemplate(String template) {
      String colored = template.replace("{white}", ChatColor.WHITE.toString())
         .replace("{gray}", ChatColor.GRAY.toString())
         .replace("{dark_gray}", ChatColor.DARK_GRAY.toString())
         .replace("{green}", ChatColor.GREEN.toString())
         .replace("{red}", ChatColor.RED.toString())
         .replace("{dark_red}", ChatColor.DARK_RED.toString())
         .replace("{yellow}", ChatColor.YELLOW.toString())
         .replace("{aqua}", ChatColor.AQUA.toString())
         .replace("{gold}", ChatColor.GOLD.toString())
         .replace("{bold}", ChatColor.BOLD.toString())
         .replace("{reset}", ChatColor.RESET.toString());
      return ChatColor.translateAlternateColorCodes('&', colored);
   }

   private Sound phaseSound(LavaPhase phase) {
      return switch (phase) {
         case Y0_TO_Y60 -> Sound.ENTITY_WARDEN_ROAR;
         case Y60_TO_Y100 -> Sound.ENTITY_WITHER_SPAWN;
         case Y100_TO_DEATHMATCH -> Sound.ENTITY_ENDER_DRAGON_GROWL;
         case DEATHMATCH_TO_TOP -> Sound.BLOCK_SCULK_SHRIEKER_SHRIEK;
         case START_TO_Y0 -> Sound.BLOCK_BELL_USE;
      };
   }

   private float phasePitch(LavaPhase phase) {
      return switch (phase) {
         case Y0_TO_Y60 -> 0.8F;
         case DEATHMATCH_TO_TOP -> 0.7F;
         default -> 1.0F;
      };
   }

   private void checkWinCondition() {
      this.plugin.logGame("checkWinCondition() called, state=" + this.state);
      if (this.state != GameState.RUNNING && this.state != GameState.DEATHMATCH) {
         this.plugin.logGame("  - State is not RUNNING/DEATHMATCH, returning early");
      } else {
         List<Player> alive = this.alivePlayers();
         this.plugin.logGame("  - Alive players: " + alive.size());
         if (this.soloRound) {
            // A force-started round with one player never "wins" by being the last one alive; it runs
            // until that player dies (or leaves) or the lava reaches the height limit.
            int maxY = this.plugin.settings().round().maxLavaY();
            if (alive.isEmpty()) {
               this.plugin.logGame("  - Solo round: player is gone, ending round");
               this.startCelebration(null, null);
            } else if (this.currentY >= maxY) {
               this.plugin.logGame("  - Solo round: lava reached maxLavaY=" + maxY + ", ending round");
               this.startCelebration(alive.getFirst(), null);
            } else {
               this.plugin.logGame("  - Solo round: continuing, lavaY=" + this.currentY + "/" + maxY);
            }
            return;
         }

         if (this.isTeamMode()) {
            this.plugin.logGame("  - Team mode detected");
            HashSet<String> teams = new HashSet<>();

            for (Player player : alive) {
               String team = this.playerTeams.get(player.getUniqueId());
               if (team != null) {
                  teams.add(team);
               }
            }

            this.plugin.logGame("  - Teams remaining: " + teams.size() + " " + teams);
            if (teams.size() <= 1) {
               this.plugin.logGame("  - Win condition met! Starting celebration");
               this.startCelebration(alive.isEmpty() ? null : alive.getFirst(), teams.isEmpty() ? null : teams.iterator().next());
            }
         } else {
            this.plugin.logGame("  - Free-for-all mode");
            if (alive.size() > 1) {
               this.plugin.logGame("  - More than 1 player alive, no winner yet");
            } else {
               this.plugin.logGame("  - Win condition met! Starting celebration");
               this.startCelebration(alive.isEmpty() ? null : alive.getFirst(), null);
            }
         }
      }
   }

   private boolean isTeamMode() {
      return this.activeMode == GameModeType.TEAM_CHAOS || this.activeMode == GameModeType.JUGGERNAUT;
   }

   private String teamDisplayName(String teamName) {
      return switch (teamName) {
         case "lr_red" -> ChatColor.RED + "Red Team";
         case "lr_blue" -> ChatColor.BLUE + "Blue Team";
         case "lr_naut" -> ChatColor.DARK_RED + "The Juggernaut";
         case "lr_hunters" -> ChatColor.BLUE + "The Hunters";
         default -> ChatColor.GRAY + "A team";
      };
   }

   private void showWinnerTitle(String winnerName) {
      for (Player player : Bukkit.getOnlinePlayers()) {
         player.sendTitle("" + ChatColor.GOLD + ChatColor.BOLD + winnerName, ChatColor.YELLOW + "has won the round!", 5, 20, 5);
      }
   }

   private void broadcastTopKills() {
      List top = this.kills.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(3L).toList();
      if (!top.isEmpty()) {
         this.broadcast("" + ChatColor.GRAY + ChatColor.BOLD + "Top Kills Leaderboard");

         for (int i = 0; i < top.size(); i++) {
            Player player = Bukkit.getPlayer((UUID)((Entry)top.get(i)).getKey());
            String name = player != null ? player.getName() : Bukkit.getOfflinePlayer((UUID)((Entry)top.get(i)).getKey()).getName();
            this.broadcast(ChatColor.GRAY + "#" + (i + 1) + " " + (name == null ? "?" : name) + " - " + ((Entry)top.get(i)).getValue() + " kills");
         }
      }
   }

   private List<CelebrationNpcManager.PlayerResult> topKillerResults() {
      return this.kills
         .entrySet()
         .stream()
         .filter(entry -> entry.getValue() > 0)
         .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
         .limit(3L)
         .map(entry -> new CelebrationNpcManager.PlayerResult(entry.getKey(), this.playerName(entry.getKey()), entry.getValue()))
         .toList();
   }

   private String playerName(UUID uuid) {
      Player online = Bukkit.getPlayer(uuid);
      if (online != null) {
         return online.getName();
      } else {
         String offline = Bukkit.getOfflinePlayer(uuid).getName();
         return offline == null ? "Unknown" : offline;
      }
   }

   private void startCelebration(Player winner, String winningTeam) {
      this.plugin.logGame("=== CELEBRATION START ===");
      this.plugin.logGame("Winner: " + (winner != null ? winner.getName() : "none") + ", WinningTeam: " + winningTeam);
      if (this.state != GameState.CELEBRATION && this.state != GameState.WAITING) {
         this.plugin.logGame("Stopping tasks...");
         this.stopTasks();
         this.state = GameState.CELEBRATION;
         this.killClaims.clear();
         World world = this.arenaService.mainWorld();
         this.plugin.logGame("Setting round PVP to false for celebration");
         this.setRoundPvp(world, false, "celebration");
         this.plugin.logGame("Clearing saved flight states");
         this.savedFlightStates.clear();
         this.plugin.logGame("Showing all players");
         this.showAllPlayers();
         if (this.soloRound) {
            this.plugin.logGame("Solo round: leaderboard win not recorded");
         } else {
            this.plugin.logGame("Recording leaderboard stats...");
            this.recordLeaderboardStats(winner, winningTeam);
         }

         if (this.soloRound) {
            if (winner != null) {
               this.broadcast("" + ChatColor.GOLD + ChatColor.BOLD + winner.getName() + " survived until the lava reached the top!");
               for (Player player : Bukkit.getOnlinePlayers()) {
                  player.sendTitle("" + ChatColor.GOLD + ChatColor.BOLD + winner.getName(), ChatColor.YELLOW + "survived the lava!", 5, 20, 5);
               }
            } else {
               this.broadcast("" + ChatColor.GOLD + ChatColor.BOLD + "Solo round over: the lava won.");
            }
         } else if (winningTeam != null) {
            this.broadcast("" + ChatColor.GOLD + ChatColor.BOLD + this.teamDisplayName(winningTeam) + ChatColor.GOLD + ChatColor.BOLD + " wins!");
            this.showWinnerTitle(this.teamDisplayName(winningTeam));
         } else if (winner != null) {
            this.broadcast("" + ChatColor.GOLD + ChatColor.BOLD + winner.getName() + " wins!");
            this.showWinnerTitle("" + ChatColor.GOLD + ChatColor.BOLD + winner.getName());
         } else {
            this.broadcast("" + ChatColor.GOLD + ChatColor.BOLD + "Round ended with no winner.");
         }

         this.plugin.logGame("Broadcasting top kills...");
         this.broadcastTopKills();
         int delayTicks = 60;
         BukkitTask setup = Bukkit.getScheduler().runTaskLater(this.plugin, () -> {
            if (this.state == GameState.CELEBRATION) {
               for (Player player : Bukkit.getOnlinePlayers()) {
                  this.prepareCelebrationParticipant(player);
               }

               this.plugin.celebrationNpcs().spawnCelebrationNpcs(winner, this.topKillerResults());
               if (winner != null) {
                  this.startFireworkLoop(winner);
               }
            }
         }, delayTicks);
         this.tasks.add(setup);
         BukkitTask finish = Bukkit.getScheduler()
            .runTaskLater(this.plugin, this::finishCelebration, delayTicks + this.plugin.settings().celebration().seconds() * 20L);
         this.tasks.add(finish);
         this.plugin
            .logGame(
               "Celebration started: winner="
                  + (winner == null ? "none" : winner.getName())
                  + ", seconds="
                  + this.plugin.settings().celebration().seconds()
                  + "."
            );
      } else {
         this.plugin.logGame("EARLY RETURN: state=" + this.state);
      }
   }

   private void prepareCelebrationParticipant(Player player) {
      this.plugin.logGame("prepareCelebrationParticipant() for: " + player.getName());
      if (this.plugin.settings().celebration().lobbyCelebration()) {
         this.plugin.logGame("  - Celebration in lobby enabled, teleporting");
         Location celebration = this.celebrationLocation();
         if (celebration != null) {
            this.plugin.logGame("  - Teleporting to: " + this.formatLocation(celebration));
            player.teleport(celebration);
         } else {
            this.plugin.logGame("  - Celebration location is null, cannot teleport");
         }
      }

      this.plugin.logGame("  - Saving flight state: allow=" + player.getAllowFlight() + ", flying=" + player.isFlying());
      this.savedFlightStates.putIfAbsent(player.getUniqueId(), new FlightState(player.getAllowFlight(), player.isFlying()));
      this.plugin.logGame("  - Current gamemode: " + player.getGameMode());
      if (player.getGameMode() == GameMode.SPECTATOR || this.shouldManageGameMode(player)) {
         this.plugin.logGame("  - Setting gamemode to ADVENTURE");
         player.setGameMode(GameMode.ADVENTURE);
      }

      this.plugin.logGame("  - Enabling flight");
      player.setAllowFlight(true);
      player.setFlying(true);
      this.plugin.logGame("  - Applying celebration effects");
      this.applyCelebrationEffects(player);
      this.plugin.logGame("prepareCelebrationParticipant() complete");
   }

   private Location celebrationLocation() {
      LavaConfig.Celebration celebration = this.plugin.settings().celebration();
      if (celebration.configured()) {
         World world = Bukkit.getWorld(celebration.world());
         if (world == null && celebration.world().equals(this.plugin.settings().lobby().world())) {
            world = this.arenaService.lobbyWorld();
         }

         if (world == null) {
            this.plugin.logGame("celebrationLocation: configured world is not loaded: " + celebration.world());
            return this.arenaService.lobbyLocation();
         } else {
            return new Location(world, celebration.x(), celebration.y(), celebration.z(), celebration.yaw(), celebration.pitch());
         }
      } else {
         return this.arenaService.lobbyLocation();
      }
   }

   private void startFireworkLoop(final Player winner) {
      BukkitTask task = (new BukkitRunnable() {
         final GameManager this$0;

         {
            Objects.requireNonNull(GameManager.this);
            this.this$0 = GameManager.this;
         }

         public void run() {
            if (this.this$0.state == GameState.CELEBRATION && winner.isOnline()) {
               int min = this.this$0.plugin.settings().celebration().minFireworks();
               int max = this.this$0.plugin.settings().celebration().maxFireworks();
               int count = min + this.this$0.random.nextInt(Math.max(1, max - min + 1));

               for (int i = 0; i < count; i++) {
                  double angle = (Math.PI * 2) * i / count;
                  Location location = winner.getLocation().clone().add(Math.cos(angle) * 4.0, 1.0, Math.sin(angle) * 4.0);
                  this.this$0.spawnFirework(location);
               }
            } else {
               this.cancel();
            }
         }
      }).runTaskTimer(this.plugin, 0L, this.plugin.settings().celebration().fireworkIntervalTicks());
      this.tasks.add(task);
   }

   private void spawnFirework(Location location) {
      World world = location.getWorld();
      if (world != null) {
         Color[] palette = new Color[]{Color.RED, Color.ORANGE, Color.YELLOW, Color.LIME, Color.AQUA, Color.FUCHSIA, Color.WHITE};
         Type[] shapes = new Type[]{Type.BALL, Type.BALL_LARGE, Type.STAR, Type.BURST};
         FireworkEffect effect = FireworkEffect.builder()
            .with(shapes[this.random.nextInt(shapes.length)])
            .withColor(new Color[]{palette[this.random.nextInt(palette.length)], palette[this.random.nextInt(palette.length)]})
            .withFade(palette[this.random.nextInt(palette.length)])
            .trail(true)
            .flicker(true)
            .build();
         world.spawn(location, Firework.class, firework -> {
            FireworkMeta meta = firework.getFireworkMeta();
            meta.addEffect(effect);
            meta.setPower(1);
            firework.setFireworkMeta(meta);
         });
      }
   }

   private void recordLeaderboardStats(Player winner, String winningTeam) {
      if (this.plugin.gamemodes().settings(this.activeMode).countWin()) {
         boolean changed = false;
         if (winningTeam != null) {
            for (Entry<UUID, String> entry : this.playerTeams.entrySet()) {
               Player player;
               if (winningTeam.equals(entry.getValue()) && (player = Bukkit.getPlayer(entry.getKey())) != null) {
                  this.plugin.leaderboard().recordPlayerWin(entry.getKey(), player.getName());
                  changed = true;
               }
            }
         } else if (winner != null) {
            this.plugin.leaderboard().recordPlayerWin(winner.getUniqueId(), winner.getName());
            changed = true;
         }

         if (changed) {
            this.plugin.leaderboard().saveStats();
            this.plugin.leaderboard().updateDisplay();
         }
      }
   }

   private void finishCelebration() {
      this.plugin.logGame("=== FINISH CELEBRATION START ===");
      this.plugin.logGame("Current state: " + this.state);
      HashSet<UUID> participantsToClean = new HashSet<>(this.roundParticipants);
      ArenaBounds arenaToClean = this.arenaBounds;
      this.plugin.logGame("Stopping all tasks...");
      this.stopTasks();
      World world = this.arenaService.mainWorld();
      this.plugin.logGame("World: " + (world != null ? world.getName() : "null"));
      this.cleanupCelebrationNpcs();
      if (world != null) {
         this.plugin.logGame("Restoring world state...");
         this.restoreWorldState(world);
      }

      this.plugin.logGame("Releasing force-loaded chunks...");
      this.arenaService.releaseForceLoadedChunks(this.forceLoadedChunks);
      this.plugin.logGame("Saving leaderboard stats...");
      this.plugin.leaderboard().saveStats();
      this.plugin.logGame("Cleaning up round memory...");
      this.cleanupRoundMemory();
      this.state = GameState.WAITING;
      this.plugin.logGame("State set to WAITING, calling finalLobbyCleanup...");
      this.finalLobbyCleanup(participantsToClean, arenaToClean);
      int autoResetLimit = this.plugin.settings().autoResetWorldAfterGames();
      if (autoResetLimit > 0) {
         this.gamesPlayedSinceReset++;
         this.plugin.logGame("Games played since reset: " + this.gamesPlayedSinceReset + "/" + autoResetLimit);
         if (this.gamesPlayedSinceReset >= autoResetLimit) {
            this.plugin.logGame("=== AUTO WORLD RESET TRIGGERED ===");
            this.broadcast("" + ChatColor.RED + ChatColor.BOLD + "\ud83d\udd04 WORLD REGENERATING");
            this.broadcast(ChatColor.YELLOW + "Storing arena locations and clearing overworld chunks...");
            this.plugin.logGame("Storing used arena locations in cache...");
            this.storeArenasInCache();
            this.plugin.logGame("Deleting overworld chunks...");
            this.deleteOverworldChunks();
            this.broadcast(ChatColor.GREEN + "✓ World regenerated! Fresh maps incoming.");
            this.plugin.logGame("World reset complete. Cached " + this.plugin.arenaLocationCache().getTotalCachedArenas() + " arena locations.");
            this.gamesPlayedSinceReset = 0;
         }
      }

      this.plugin.logGame("=== CELEBRATION FINISHED ===");
   }

   private void storeArenasInCache() {
      for (ArenaCenter center : this.arenaStore.usedCenters()) {
         this.plugin.arenaLocationCache().addArena(center, false, false);
      }
   }

   private void deleteOverworldChunks() {
      World world = this.arenaService.mainWorld();
      if (world == null) {
         this.plugin.logGame("Cannot reset world: main world is null");
      } else {
         String worldName = world.getName();
         if (worldName.equals(this.plugin.settings().lobby().world())) {
            this.plugin.logGame("SAFETY: Refusing to delete lobby dimension chunks!");
         } else {
            File worldFolder = world.getWorldFolder();
            File regionFolder = new File(worldFolder, "region");
            if (!regionFolder.exists()) {
               this.plugin.logGame("Region folder does not exist: " + regionFolder.getAbsolutePath());
            } else {
               File[] regionFiles = regionFolder.listFiles((dir, name) -> name.endsWith(".mca"));
               if (regionFiles != null && regionFiles.length != 0) {
                  int deleted = 0;

                  for (File file : regionFiles) {
                     if (file.delete()) {
                        deleted++;
                     }
                  }

                  this.plugin.logGame("Deleted " + deleted + " region files from " + worldName);
               } else {
                  this.plugin.logGame("No region files found to delete");
               }
            }
         }
      }
   }

   private void cleanupCelebrationNpcs() {
      if (this.plugin.settings().celebration().keepCelebrationNPC()) {
         this.plugin.logGame("Keeping celebration NPCs until the next celebration replaces them.");
      } else {
         this.plugin.logGame("Removing celebration NPCs...");
         this.plugin.celebrationNpcs().removeActiveNpcs();
      }
   }

   private void finalLobbyCleanup(Set<UUID> participantIds, ArenaBounds completedArena) {
      this.plugin.logGame("=== FINAL LOBBY CLEANUP START ===");
      World world = this.arenaService.mainWorld();
      this.plugin.logGame("Main world: " + (world != null ? world.getName() : "null"));
      if (!this.roundEndEventFired && this.currentRoundId != null) {
         this.roundEndEventFired = true;
         this.plugin.getServer().getPluginManager().callEvent(new LavaRoundEndedEvent(this.currentRoundId, participantIds));
         this.plugin.logGame("Published LavaRoundEndedEvent: roundId=" + this.currentRoundId + ", participants=" + participantIds.size());
      }

      List<Player> onlinePlayers = Bukkit.getOnlinePlayers().stream().map(player -> (Player)player).collect(Collectors.toList());
      this.plugin.logGame("Online players for cleanup: " + onlinePlayers.size() + " (round participants=" + participantIds.size() + ")");
      int clearedEveryoneInventoryStacks = 0;
      int clearedEveryoneEnderChestStacks = 0;

      for (Player player : onlinePlayers) {
         clearedEveryoneInventoryStacks += this.clearNonDeliveryItems(player.getInventory());
         clearedEveryoneEnderChestStacks += this.clearNonDeliveryItems(player.getEnderChest());
      }

      this.plugin
         .logGame(
            "Cleared every online player's inventory and ender chest after the round: "
               + clearedEveryoneInventoryStacks
               + " inventory stacks, "
               + clearedEveryoneEnderChestStacks
               + " ender chest stacks."
         );

      for (Player player2 : onlinePlayers) {
         this.plugin.logGame("  Cleaning up player: " + player2.getName());
         this.plugin.logGame("    - Removing potion effects (" + player2.getActivePotionEffects().size() + " effects)");

         for (PotionEffect effect : player2.getActivePotionEffects()) {
            player2.removePotionEffect(effect.getType());
         }

         this.plugin.logGame("    - Setting fire ticks to 0");
         player2.setFireTicks(0);
         this.plugin.logGame("    - Setting fall distance to 0");
         player2.setFallDistance(0.0F);
         this.plugin.logGame("    - Setting invulnerable to false");
         player2.setInvulnerable(false);
         this.plugin.logGame("    - Setting allow flight to false");
         player2.setAllowFlight(false);
         this.plugin.logGame("    - Setting flying to false");
         player2.setFlying(false);
         this.plugin.logGame("    - Current gamemode: " + player2.getGameMode());
         if (player2.getGameMode() == GameMode.SPECTATOR || this.shouldManageGameMode(player2)) {
            this.plugin.logGame("    - Changing gamemode to ADVENTURE");
            player2.setGameMode(GameMode.ADVENTURE);
         }

         this.plugin.logGame("    - Sending player to lobby");
         this.sendPlayerToLobby(player2);
      }

      int clearedRoundDropStacks = 0;

      for (Player player3 : Bukkit.getOnlinePlayers()) {
         clearedRoundDropStacks += this.clearRoundDropItems(player3);
      }

      this.plugin.logGame("Cleared " + clearedRoundDropStacks + " round-drop stacks from online inventories and ender chests.");
      int n = this.clearLobbyDroppedItems();
      this.plugin.logGame("Removed " + n + " dropped item entities from the lava lobby.");
      if (world != null && completedArena != null) {
         this.plugin.logGame("Removing non-player entities from the completed arena only...");
         int removed = 0;

         for (Entity entity : world.getEntities()) {
            Location location = entity.getLocation();
            if (!(entity instanceof Player) && completedArena.contains(location.getBlockX(), location.getBlockZ())) {
               this.plugin.logGame("  - Removing entity: " + entity.getType());
               entity.remove();
               removed++;
            }
         }

         this.plugin.logGame("Removed " + removed + " non-player entities");
      }

      this.plugin.logGame("Clearing saved flight states");
      this.savedFlightStates.clear();
      this.plugin.logGame("=== FINAL LOBBY CLEANUP FINISHED ===");
   }

   private int clearRoundDropItems(Player player) {
      return this.clearMarkedItems(player.getInventory()) + this.clearMarkedItems(player.getEnderChest());
   }

   private int clearEveryOnlinePlayerInventory() {
      int cleared = 0;

      for (Player player : Bukkit.getOnlinePlayers()) {
         cleared += this.clearNonDeliveryItems(player.getInventory());
         cleared += this.clearNonDeliveryItems(player.getEnderChest());
      }

      return cleared;
   }

   private int clearMarkedItems(Inventory inventory) {
      ItemStack[] contents = inventory.getContents();
      int cleared = 0;

      for (int index = 0; index < contents.length; index++) {
         ItemStack item = contents[index];
         if (item != null && !item.getType().isAir() && this.isRoundDrop(item)) {
            contents[index] = null;
            cleared++;
         }
      }

      inventory.setContents(contents);
      return cleared;
   }

   private boolean isRoundDrop(ItemStack item) {
      ItemMeta meta = item.getItemMeta();
      return meta != null && meta.getPersistentDataContainer().has(ROUND_DROP_KEY, PersistentDataType.BYTE);
   }

   private int clearLobbyDroppedItems() {
      Location lobby = this.arenaService.lobbyLocation();
      if (lobby != null && lobby.getWorld() != null) {
         int removed = 0;

         for (Entity entity : lobby.getWorld().getEntities()) {
            if (entity instanceof Item) {
               entity.remove();
               removed++;
            }
         }

         return removed;
      } else {
         return 0;
      }
   }

   private int clearNonDeliveryItems(Inventory inventory) {
      ItemStack[] contents = inventory.getContents();
      int cleared = 0;

      for (int index = 0; index < contents.length; index++) {
         ItemStack item = contents[index];
         if (item != null && !item.getType().isAir()) {
            contents[index] = null;
            cleared++;
         }
      }

      inventory.setContents(contents);
      return cleared;
   }

   private boolean isCosmiqDeliveryItem(ItemStack item) {
      ItemMeta meta = item.getItemMeta();
      return meta == null
         ? false
         : meta.getPersistentDataContainer()
            .getKeys()
            .stream()
            .anyMatch(key -> "cosmiqpaper".equalsIgnoreCase(key.getNamespace()) && COSMIQ_DELIVERY_KEYS.contains(key.getKey()));
   }

   private void saveWorldState(World world) {
      WorldBorder border = world.getWorldBorder();
      if (this.savedBorderSize == null) {
         this.savedBorderSize = border.getSize();
         this.savedBorderCenter = border.getCenter();
      }

      if (this.savedDifficulty == null) {
         this.savedDifficulty = world.getDifficulty();
      }

      if (this.savedPvp == null) {
         this.savedPvp = world.getPVP();
      }

      if (this.savedImmediateRespawn == null) {
         this.savedImmediateRespawn = (Boolean)world.getGameRuleValue(GameRule.DO_IMMEDIATE_RESPAWN);
      }
   }

   private void setRoundPvp(World world, boolean enabled, String reason) {
      this.roundPvpEnabled = enabled;
      if (world != null) {
         if (world.getPVP() != enabled) {
            world.setPVP(enabled);
         }

         Difficulty difficulty = this.pvpDifficulty(enabled);
         if (world.getDifficulty() != difficulty) {
            world.setDifficulty(difficulty);
         }
      }

      if (enabled) {
         this.applyJuggernautGlow();
      }

      this.plugin.logGame("Round PVP " + (enabled ? "enabled" : "disabled") + ": reason=" + reason + ", difficulty=" + this.pvpDifficulty(enabled) + ".");
   }

   private Difficulty pvpDifficulty(boolean pvpOn) {
      return pvpOn ? this.plugin.settings().round().surfaceDifficulty() : this.plugin.settings().round().countdownDifficulty();
   }

   private void restoreWorldState(World world) {
      if (this.savedBorderSize != null && this.savedBorderCenter != null) {
         WorldBorder border = world.getWorldBorder();
         border.setCenter(this.savedBorderCenter);
         border.setSize(this.savedBorderSize);
         border.setDamageAmount(0.2);
      }

      if (this.savedDifficulty != null) {
         world.setDifficulty(this.savedDifficulty);
      }

      if (this.savedPvp != null) {
         world.setPVP(this.savedPvp);
      }

      if (this.savedImmediateRespawn != null) {
         world.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, this.savedImmediateRespawn);
      }

      this.savedBorderSize = null;
      this.savedBorderCenter = null;
      this.savedDifficulty = null;
      this.savedPvp = null;
      this.savedImmediateRespawn = null;
   }

   private void prepareBorder(World world, ArenaCenter center, int diameter) {
      WorldBorder border = world.getWorldBorder();
      border.setCenter(center.x() + 0.5, center.z() + 0.5);
      border.setSize(diameter);
      border.setDamageAmount(this.plugin.settings().deathmatch().borderDamage() ? 0.2 : 0.0);
   }

   private void stopTasks() {
      for (BukkitTask task : this.tasks) {
         if (task != null && !task.isCancelled()) {
            task.cancel();
         }
      }

      this.tasks.clear();
      this.startCountdownPending = false;
      this.startCountdownActive = false;
   }

   private void scheduleSpeedVote(int delaySeconds) {
      if (this.plugin.getConfig().getBoolean("speedVote.enabled", true)) {
         BukkitTask task = Bukkit.getScheduler().runTaskLater(this.plugin, this::openSpeedVote, Math.max(1L, delaySeconds * 20L));
         this.tasks.add(task);
      }
   }

   private int speedVotePercent() {
      return this.plugin.getConfig().getInt("speedVote.percent", 80);
   }

   private List<UUID> onlineVoters() {
      return Bukkit.getOnlinePlayers().stream().<UUID>map(Player::getUniqueId).collect(Collectors.toList());
   }

   private void openSpeedVote() {
      if (this.state == GameState.RUNNING && !this.speedVote.isOpen() && this.speedVote.speedups() < this.plugin.getConfig().getInt("speedVote.maxSpeedups", 3)) {
         this.speedVote.open();
         int needed = LavaSpeedVote.votesNeeded(Bukkit.getOnlinePlayers().size(), this.speedVotePercent());
         net.kyori.adventure.text.Component message = net.kyori.adventure.text.Component.text("Speed up the lava? ", net.kyori.adventure.text.format.NamedTextColor.GOLD)
            .append(
               net.kyori.adventure.text.Component.text("[VOTE YES]", net.kyori.adventure.text.format.NamedTextColor.GREEN, net.kyori.adventure.text.format.TextDecoration.BOLD)
                  .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/lava speedup"))
                  .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(net.kyori.adventure.text.Component.text("Click to vote to speed up the lava")))
            )
            .append(
               net.kyori.adventure.text.Component.text(
                  " (" + this.speedVotePercent() + "% of players needed: " + needed + "). Or type /lava speedup", net.kyori.adventure.text.format.NamedTextColor.GRAY
               )
            );

         for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(message);
         }

         // Re-check every second: players leaving can push the yes votes over the line.
         BukkitTask watcher = new BukkitRunnable() {
            public void run() {
               if (!GameManager.this.speedVote.isOpen() || !GameManager.this.isLavaRising()) {
                  this.cancel();
               } else if (GameManager.this.speedVote.passes(GameManager.this.onlineVoters(), GameManager.this.speedVotePercent())) {
                  this.cancel();
                  GameManager.this.applySpeedUp();
               }
            }
         }.runTaskTimer(this.plugin, 20L, 20L);
         this.tasks.add(watcher);
         this.plugin.logGame("Lava speed vote opened: needed=" + needed + " of " + Bukkit.getOnlinePlayers().size() + ".");
      }
   }

   /** /lava speedup: one yes vote from this player. */
   public void voteSpeedUp(Player player) {
      List<UUID> online = this.onlineVoters();
      LavaSpeedVote.Result result = this.isLavaRising() ? this.speedVote.vote(player.getUniqueId(), online, this.speedVotePercent()) : LavaSpeedVote.Result.NOT_OPEN;
      switch (result) {
         case NOT_OPEN -> player.sendMessage(ChatColor.RED + "There is no lava speed vote open right now.");
         case ALREADY_VOTED -> player.sendMessage(ChatColor.GRAY + "You already voted to speed up the lava.");
         case COUNTED -> this.broadcast(
            ChatColor.GOLD
               + player.getName()
               + " voted to speed up the lava "
               + ChatColor.WHITE
               + "("
               + this.speedVote.yesCount(online)
               + "/"
               + LavaSpeedVote.votesNeeded(online.size(), this.speedVotePercent())
               + ")"
         );
         case PASSED -> this.applySpeedUp();
      }
   }

   private void applySpeedUp() {
      if (this.speedVote.isOpen()) {
         double factor = Math.max(0.05, Math.min(1.0, this.plugin.getConfig().getDouble("speedVote.speedMultiplier", 0.5)));
         this.speedVote.passed();
         if (this.inGrace) {
            this.broadcast(ChatColor.RED + "" + ChatColor.BOLD + "The vote passed! " + ChatColor.GOLD + "The grace period ends now.");
            this.plugin.logGame("Lava speed vote passed during grace: grace ended early.");
            this.endGracePeriod();
            this.scheduleSpeedVote(this.plugin.getConfig().getInt("speedVote.cooldownSeconds", 180));
            return;
         }

         this.lavaSpeedMultiplier *= factor;
         this.broadcast(ChatColor.RED + "" + ChatColor.BOLD + "The vote passed! " + ChatColor.GOLD + "The lava now rises " + Math.round(1.0 / this.lavaSpeedMultiplier * 10.0) / 10.0 + "x as fast.");
         this.playSound(Sound.ENTITY_BLAZE_SHOOT, 1.0F, 0.6F);
         this.plugin.logGame("Lava speed vote passed: multiplier=" + this.lavaSpeedMultiplier + ", speedups=" + this.speedVote.speedups() + ".");
         this.scheduleSpeedVote(this.plugin.getConfig().getInt("speedVote.cooldownSeconds", 180));
      }
   }

   private void cleanupRoundMemory() {
      this.inGrace = false;
      this.graceSecondsLeft = 0;
      this.suddenDeathHold = false;
      this.suddenDeathSecondsLeft = 0;
      this.borderPhaseApplied = -1;
      this.stalemateScheduled = false;
      this.lavaSpeedMultiplier = 1.0;
      this.speedVote.reset();
      this.roundParticipants.clear();
      this.activePlayers.clear();
      this.eliminatedPlayers.clear();
      this.killClaims.clear();
      this.integrityQueue.clear();
      this.integrityRepairCursor.clear();
      this.roundPvpEnabled = false;
      this.lastLavaPhase = LavaPhase.START_TO_Y0;
      this.currentY = this.roundStartLavaY() - 1;
      this.arenaCenter = null;
      this.arenaBounds = null;
      this.sandMayhemRound = false;
      this.juggernaut = null;
      this.juggernautKits = null;
      this.playerTeams.clear();
      this.teamChaosRoles.clear();
      this.kills.clear();
      this.wallActive = false;
      this.activeMode = GameModeType.CLASSIC;
      this.buildingBlock = this.plugin.settings().round().defaultBlock();
   }

   private ArenaBounds boundsFor(ArenaCenter center) {
      int diameter = this.plugin.settings().round().arenaDiameter();
      int minX = center.x() - diameter / 2;
      int minZ = center.z() - diameter / 2;
      return new ArenaBounds(minX, minZ, minX + diameter, minZ + diameter);
   }

   private Queue<ChunkKey> arenaChunks() {
      ArrayDeque<ChunkKey> chunks = new ArrayDeque<>();
      if (this.arenaBounds == null) {
         return chunks;
      } else {
         World world = this.arenaService.mainWorld();
         if (world == null) {
            return chunks;
         } else {
            int minChunkX = this.arenaBounds.minX() >> 4;
            int maxChunkX = this.arenaBounds.maxXExclusive() - 1 >> 4;
            int minChunkZ = this.arenaBounds.minZ() >> 4;
            int maxChunkZ = this.arenaBounds.maxZExclusive() - 1 >> 4;

            for (int x = minChunkX; x <= maxChunkX; x++) {
               for (int z = minChunkZ; z <= maxChunkZ; z++) {
                  chunks.add(new ChunkKey(world.getName(), x, z));
               }
            }

            return chunks;
         }
      }
   }

   private boolean isLavaFillTarget(Material material) {
      return material == Material.AIR
         || material == Material.CAVE_AIR
         || material == Material.VOID_AIR
         || material == Material.WATER
         || material == Material.SEAGRASS
         || material == Material.TALL_SEAGRASS
         || material == Material.KELP
         || material == Material.KELP_PLANT
         || material == Material.SNOW
         || material == Material.VINE
         || material == Material.GLOW_LICHEN
         || this.isSoftReplaceable(material)
         || this.isTreeMaterial(material)
         || this.isDoorOrTrapdoor(material);
   }

   private boolean isSoftReplaceable(Material material) {
      return material.isAir() || !material.isSolid() && material != Material.LAVA && material != Material.BEDROCK && material != Material.BARRIER;
   }

   private boolean isTreeMaterial(Material material) {
      String name = material.name();
      return name.endsWith("_LEAVES")
         || name.endsWith("_LOG")
         || name.endsWith("_WOOD")
         || name.endsWith("_STEM")
         || name.endsWith("_HYPHAE")
         || name.equals("MANGROVE_ROOTS");
   }

   private boolean isDoorOrTrapdoor(Material material) {
      String name = material.name();
      return name.endsWith("_DOOR") || name.endsWith("_TRAPDOOR");
   }

   private void setCoveredBlockToLava(Block block) {
      Material material = block.getType();
      if (this.isDoorOrTrapdoor(material)) {
         this.clearDoorHalf(block.getRelative(BlockFace.UP), material);
         this.clearDoorHalf(block.getRelative(BlockFace.DOWN), material);
      }

      block.setType(Material.LAVA, false);
   }

   private void clearDoorHalf(Block block, Material material) {
      if (block.getType() == material) {
         block.setType(Material.AIR, false);
      }
   }

   private void showAllPlayers() {
      ArrayList<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());

      for (Player viewer : players) {
         for (Player target : players) {
            viewer.showPlayer(this.plugin, target);
         }
      }
   }

   private void broadcast(String message) {
      Bukkit.broadcastMessage(message);
   }

   private void playSound(Sound sound, float volume, float pitch) {
      if (this.plugin.settings().round().sounds()) {
         for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(player.getLocation(), sound, volume, pitch);
         }
      }
   }

   private String formatSeconds(double seconds) {
      return Math.abs(seconds - Math.rint(seconds)) < 1.0E-4 ? Integer.toString((int)Math.rint(seconds)) : String.format(Locale.ROOT, "%.2f", seconds);
   }

   private String capitalizeWords(String enumName) {
      StringBuilder sb = new StringBuilder();

      for (String part : enumName.toLowerCase(Locale.ROOT).split("_")) {
         if (!part.isEmpty()) {
            if (sb.length() > 0) {
               sb.append(' ');
            }

            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
         }
      }

      return sb.toString();
   }

   private String formatLocation(Location location) {
      return location.getWorld().getName() + " " + String.format(Locale.ROOT, "%.1f,%.1f,%.1f", location.getX(), location.getY(), location.getZ());
   }

   private record KillClaim(UUID attackerUuid, String attackerName, long hitAtMillis, long expiresAtMillis) {
   }

   public record KillCredit(UUID killerUuid, String killerName, GameManager.KillCreditType type, long claimAgeMillis) {
      public Player onlineKiller() {
         return Bukkit.getPlayer(this.killerUuid);
      }
   }

   public static enum KillCreditType {
      DIRECT,
      CLAIMED;
   }
}
