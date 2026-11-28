package com.lavarising.v2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

public final class LavaCommand implements CommandExecutor, TabCompleter {
   private static final List<String> SUBCOMMANDS = List.of(
      "start",
      "stop",
      "reset",
      "event",
      "gui",
      "speedup",
      "status",
      "bypass",
      "revive",
      "setlobby",
      "setcelebration",
      "hideNPC",
      "setleaderboard",
      "leaderboard",
      "set",
      "get",
      "reload",
      "help"
   );
   private static final List<String> SETTINGS = List.of(
      "logging.console",
      "lobby.world",
      "lobby.namespace",
      "round.world",
      "start.minPlayers",
      "start.eventMode",
      "speedVote.enabled",
      "speedVote.afterSeconds",
      "speedVote.percent",
      "speedVote.speedMultiplier",
      "speedVote.cooldownSeconds",
      "speedVote.maxSpeedups",
      "start.countdownSeconds",
      "start.gamemodeVote",
      "start.voteSeconds",
      "round.arenaDiameter",
      "round.pvpEnableY",
      "round.killClaimTime",
      "round.countdownDifficulty",
      "round.surfaceDifficulty",
      "round.phase.1",
      "round.phase.2",
      "round.phase.3",
      "round.phase.4",
      "round.phase.5",
      "round.phaseTitles",
      "round.milestones.y0",
      "round.milestones.y60",
      "round.milestones.y100",
      "round.milestones.deathmatch",
      "round.blockGiveRate",
      "round.maxGivenBlocks",
      "round.sandMayhemChance",
      "round.villageStartChance",
      "deathmatch.borderRadius",
      "deathmatch.borderShrinkSeconds",
      "celebration.seconds",
      "celebration.fireworkIntervalTicks",
      "celebration.minFireworks",
      "celebration.maxFireworks",
      "celebration.lobbyCelebration",
      "celebration.keepCelebrationNPC",
      "celebration.configured",
      "celebration.world",
      "celebration.x",
      "celebration.y",
      "celebration.z",
      "celebration.yaw",
      "celebration.pitch",
      "performance.forceLoadArenaChunks",
      "performance.forceLoadedChunkRadius",
      "performance.lavaChunksPerTick",
      "performance.fastLavaSpeedThreshold",
      "performance.fastLavaChunksPerTick",
      "arenaSelection.biomeWhitelistEnabled",
      "arenaSelection.biomeWhitelist"
   );
   private static final List<String> DISPLAY_SET_TARGETS = List.of("leaderboard", "leaderboardnpc");
   private final LavaRisingPlugin plugin;

   public LavaCommand(LavaRisingPlugin plugin) {
      this.plugin = plugin;
   }

   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      boolean adminRoot = command.getName().equalsIgnoreCase("admin") || command.getName().equalsIgnoreCase("lavaadmin");
      if (adminRoot && !this.requireAdmin(sender)) {
         return true;
      }
      if (command.getName().equalsIgnoreCase("start")) {
         String[] startArgs = new String[args.length + 1];
         startArgs[0] = "start";
         System.arraycopy(args, 0, startArgs, 1, args.length);
         this.handleStart(sender, startArgs);
         return true;
      } else if (adminRoot && args.length > 0 && args[0].equalsIgnoreCase("start")) {
         this.handleAdminStart(sender, args);
         return true;
      } else if (args.length != 0 && !args[0].equalsIgnoreCase("help")) {
         String startArgs = args[0].toLowerCase(Locale.ROOT);
         switch (startArgs) {
            case "admin":
               if (args.length >= 2 && args[1].equalsIgnoreCase("start")) {
                  this.handleAdminStart(sender, Arrays.copyOfRange(args, 1, args.length));
               } else {
                  sender.sendMessage(ChatColor.RED + "Usage: /lava admin start [gamemode]");
               }
               break;
            case "start":
               this.handleStart(sender, args);
               break;
            case "event":
               this.handleEvent(sender, args);
               break;
            case "gui":
               this.handleGui(sender, args);
               break;
            case "speedup":
               if (sender instanceof Player voter) {
                  this.plugin.game().voteSpeedUp(voter);
               } else {
                  sender.sendMessage(ChatColor.RED + "Only players can vote.");
               }
               break;
            case "stop":
               this.handleStop(sender);
               break;
            case "reset":
               this.handleReset(sender);
               break;
            case "status":
               this.handleStatus(sender);
               break;
            case "bypass":
               this.handleBypass(sender, args);
               break;
            case "revive":
               this.handleRevive(sender, args);
               break;
            case "setlobby":
               this.handleSetLobby(sender, args);
               break;
            case "setcelebration":
               this.handleSetCelebration(sender);
               break;
            case "hidenpc":
               this.handleHideNpc(sender);
               break;
            case "setleaderboard":
               this.handleSetLeaderboard(sender, args);
               break;
            case "leaderboard":
               this.handleLeaderboardTest(sender, args);
               break;
            case "set":
               this.handleSet(sender, args);
               break;
            case "get":
               this.handleGet(sender, args);
               break;
            case "reload":
               this.handleReload(sender);
               break;
            default:
               sender.sendMessage(ChatColor.RED + "Unknown subcommand. Use /lava help.");
         }

         return true;
      } else {
         this.sendHelp(sender);
         return true;
      }
   }

   private void handleAdminStart(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (args.length > 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /admin start [gamemode]");
            return;
         }
         GameModeType mode = null;
         if (args.length == 2) {
            mode = GameModeType.byId(args[1]);
            if (mode == null) {
               sender.sendMessage(ChatColor.RED + "Unknown gamemode '" + args[1] + "'. Available: " + String.join(", ", this.enabledModeIds()) + ".");
               return;
            }
            if (!this.plugin.gamemodes().isEnabled(mode)) {
               sender.sendMessage(ChatColor.RED + "The " + mode.id() + " gamemode is disabled.");
               return;
            }
         }
         if (this.plugin.game().isVoting()) {
            sender.sendMessage(ChatColor.RED + "A gamemode vote is already in progress.");
         } else if (!this.plugin.game().isWaiting()) {
            sender.sendMessage(ChatColor.RED + "A round is already active.");
         } else {
            int lobbyCount = this.plugin.game().lobbyPlayers().size();
            if (lobbyCount == 0) {
               sender.sendMessage(ChatColor.RED + "There must be at least one player in the lobby.");
            } else {
               sender.sendMessage(
                  ChatColor.YELLOW
                     + "Forcing the round to start with "
                     + ChatColor.WHITE
                     + lobbyCount
                     + ChatColor.YELLOW
                     + " player"
                     + (lobbyCount == 1 ? "" : "s")
                     + "."
               );
               if (lobbyCount == 1) {
                  sender.sendMessage(ChatColor.GRAY + "Solo round: it ends when the lava reaches the top or the player dies.");
               }
               if (mode != null) {
                  this.plugin.game().forceStartRoundWithFeedback(mode);
               } else {
                  this.plugin.game().beginGamemodeVote(true);
               }
            }
         }
      }
   }

   private void handleStart(CommandSender sender, String[] args) {
      if (args.length >= 2 && args[1].equalsIgnoreCase("force")) {
         this.handleAdminStart(sender, Arrays.copyOfRange(args, 1, args.length));
      } else if (this.canStart(sender)) {
         if (this.plugin.game().isVoting()) {
            sender.sendMessage(ChatColor.RED + "A gamemode vote is already in progress.");
         } else if (!this.plugin.game().isWaiting()) {
            sender.sendMessage(ChatColor.RED + "A round is already active.");
         } else {
            int lobbyCount = this.plugin.game().lobbyPlayers().size();
            int min;
            if (lobbyCount < (min = this.plugin.settings().start().minPlayers())) {
               sender.sendMessage(ChatColor.RED + "Need " + min + " players in lobby. Current: " + lobbyCount + ".");
               if (this.plugin.game().isAdmin(sender)) {
                  sender.sendMessage(ChatColor.GRAY + "Admins can force it with /lava start force [gamemode].");
               }
            } else if (args.length >= 2) {
               if (this.requireAdmin(sender)) {
                  GameModeType mode = GameModeType.byId(args[1]);
                  if (mode == null) {
                     sender.sendMessage(
                        ChatColor.RED + "Unknown gamemode '" + args[1] + "'. Available: " + String.join(", ", this.enabledModeIds()) + "."
                     );
                  } else if (!this.plugin.gamemodes().isEnabled(mode)) {
                     sender.sendMessage(ChatColor.RED + "The " + mode.id() + " gamemode is disabled.");
                  } else {
                     sender.sendMessage(
                        ChatColor.YELLOW + "Forcing gamemode " + this.plugin.gamemodes().settings(mode).coloredName() + ChatColor.YELLOW + "..."
                     );
                     this.plugin.game().startRoundWithFeedback(mode);
                  }
               }
            } else {
               this.plugin.game().beginGamemodeVote();
            }
         }
      }
   }

   private void handleStop(CommandSender sender) {
      if (this.requireAdmin(sender)) {
         if (this.plugin.game().isWaiting() && !this.plugin.game().isVoting() && !this.plugin.game().isStartCountdownActive()) {
            sender.sendMessage(ChatColor.GRAY + "No round is active.");
         } else {
            this.plugin.game().stopRound(true);
            sender.sendMessage(ChatColor.YELLOW + "Round stopped and players returned to lobby.");
         }
      }
   }

   private void handleReset(CommandSender sender) {
      if (this.requireAdmin(sender)) {
         this.plugin.game().stopRound(true);
         sender.sendMessage(ChatColor.YELLOW + "Round reset complete.");
      }
   }

   private void handleStatus(CommandSender sender) {
      LavaConfig.Lobby lobby = this.plugin.settings().lobby();
      sender.sendMessage(ChatColor.YELLOW + "LavaRising " + this.plugin.getDescription().getVersion());
      sender.sendMessage(ChatColor.GRAY + "State: " + ChatColor.WHITE + this.plugin.game().state());
      sender.sendMessage(
         ChatColor.GRAY
            + "Lobby dimension: "
            + ChatColor.WHITE
            + lobby.dimensionKey()
            + ChatColor.GRAY
            + " spawn "
            + ChatColor.WHITE
            + (
               lobby.configured()
                  ? this.formatCoordinate(lobby.x()) + ", " + this.formatCoordinate(lobby.y()) + ", " + this.formatCoordinate(lobby.z())
                  : "platform centre"
            )
            + ChatColor.GRAY
            + " players "
            + ChatColor.WHITE
            + this.plugin.game().lobbyPlayers().size()
            + "/"
            + this.plugin.settings().start().minPlayers()
      );
      sender.sendMessage(ChatColor.GRAY + "Event mode: " + this.eventModeLabel());
      sender.sendMessage(ChatColor.GRAY + "Game world: " + ChatColor.WHITE + this.plugin.settings().round().world());
      sender.sendMessage(
         ChatColor.GRAY
            + "Lava Y: "
            + ChatColor.WHITE
            + this.plugin.game().currentY()
            + ChatColor.GRAY
            + " | PVP: "
            + (this.plugin.game().isPvpEnabled() ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF")
      );
      sender.sendMessage(ChatColor.GRAY + "Speed: " + ChatColor.WHITE + this.speedLabel());
   }

   private void handleGui(CommandSender sender, String[] args) {
      if (!this.requireAdmin(sender)) {
         return;
      }

      String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "edit";
      java.io.File file = new java.io.File(this.plugin.getDataFolder(), "vote-gui.yml");
      switch (action) {
         case "edit":
            if (sender instanceof Player player) {
               VoteGuiEditor.Sessions.draftOrNew(player, this.plugin).open(player);
            } else {
               sender.sendMessage(ChatColor.RED + "Only players can open the vote menu editor.");
            }
            break;
         case "preview":
            if (sender instanceof Player player) {
               new GamemodeVote(this.plugin.gamemodes(), this.plugin.gamemodes().enabledModes(), VoteGuiLayout.active(), true).open(player);
            } else {
               sender.sendMessage(ChatColor.RED + "Only players can preview the vote menu.");
            }
            break;
         case "title":
            if (args.length < 3) {
               sender.sendMessage(ChatColor.RED + "Usage: /lava gui title <text>  (& colour codes allowed)");
               return;
            }

            String title = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            VoteGuiLayout titled = VoteGuiLayout.active().withTitle(title);
            try {
               titled.save(file);
               VoteGuiLayout.setActive(titled);
               sender.sendMessage(ChatColor.GREEN + "Vote menu title set to " + ChatColor.RESET + titled.title());
            } catch (java.io.IOException var8) {
               sender.sendMessage(ChatColor.RED + "Could not save vote-gui.yml: " + var8.getMessage());
            }
            break;
         case "reset":
            VoteGuiLayout defaults = new VoteGuiLayout(VoteGuiLayout.DEFAULT_TITLE, org.bukkit.Material.AIR, org.bukkit.Material.BLACK_STAINED_GLASS_PANE, java.util.Map.of());
            try {
               defaults.save(file);
               VoteGuiLayout.setActive(defaults);
               sender.sendMessage(ChatColor.YELLOW + "Vote menu reset to the default spaced layout.");
            } catch (java.io.IOException var7) {
               sender.sendMessage(ChatColor.RED + "Could not save vote-gui.yml: " + var7.getMessage());
            }
            break;
         default:
            sender.sendMessage(ChatColor.RED + "Usage: /lava gui [edit|preview|title <text>|reset]");
      }
   }

   private String eventModeLabel() {
      if (!this.plugin.game().isEventMode()) {
         return ChatColor.RED + "OFF";
      } else {
         return ChatColor.GREEN
            + "ON"
            + ChatColor.GRAY
            + (this.plugin.game().hasOnlineAdmin() ? " (admin online: only admins can start)" : " (no admin online: normal auto-start)");
      }
   }

   private void handleEvent(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (args.length == 1) {
            sender.sendMessage(ChatColor.YELLOW + "Event mode: " + this.eventModeLabel());
            sender.sendMessage(ChatColor.GRAY + "Usage: /lava event <on|off>");
            return;
         }

         String value = args[1].toLowerCase(Locale.ROOT);
         boolean enable;
         if (value.equals("on") || value.equals("true") || value.equals("enable")) {
            enable = true;
         } else if (value.equals("off") || value.equals("false") || value.equals("disable")) {
            enable = false;
         } else {
            sender.sendMessage(ChatColor.RED + "Usage: /lava event <on|off>");
            return;
         }

         this.plugin.getConfig().set("start.eventMode", enable);
         this.plugin.saveConfig();
         this.plugin.reloadSettings();
         if (enable) {
            sender.sendMessage(ChatColor.YELLOW + "Event mode " + ChatColor.GREEN + "ON" + ChatColor.YELLOW + ": while an admin is online, rounds only start when an admin starts them.");
            if (this.plugin.game().isVoting() || this.plugin.game().isStartCountdownActive()) {
               sender.sendMessage(ChatColor.GRAY + "A start is already in progress; use /lava stop to cancel it.");
            }
         } else {
            sender.sendMessage(ChatColor.YELLOW + "Event mode " + ChatColor.RED + "OFF" + ChatColor.YELLOW + ": rounds auto-start once enough players are in the lobby.");
         }
      }
   }

   private void handleBypass(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (args.length == 1) {
            this.plugin.game().setLavaSpeedBypass(0.25);
            sender.sendMessage(ChatColor.YELLOW + "Lava speed bypass set to " + ChatColor.WHITE + "0.25 seconds per layer" + ChatColor.YELLOW + ".");
         } else if (!args[1].equalsIgnoreCase("clear") && !args[1].equalsIgnoreCase("off")) {
            try {
               double seconds = Double.parseDouble(args[1]);
               if (!Double.isFinite(seconds) || seconds <= 0.0) {
                  throw new NumberFormatException("seconds must be positive");
               }

               this.plugin.game().setLavaSpeedBypass(seconds);
               sender.sendMessage(
                  ChatColor.YELLOW
                     + "Lava speed bypass set to "
                     + ChatColor.WHITE
                     + this.formatSeconds(seconds)
                     + " seconds per layer"
                     + ChatColor.YELLOW
                     + "."
               );
            } catch (NumberFormatException var5) {
               sender.sendMessage(ChatColor.RED + "Usage: /lava bypass [seconds|clear]");
            }
         } else {
            this.plugin.game().setLavaSpeedBypass(null);
            sender.sendMessage(ChatColor.YELLOW + "Lava speed bypass cleared.");
         }
      }
   }

   private void handleRevive(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /lava revive <player|@a|@r|@s|@p> [anchor]");
         } else {
            List<Player> targets = this.resolvePlayers(sender, args[1]);
            if (targets.isEmpty()) {
               sender.sendMessage(ChatColor.RED + "No online players matched: " + args[1]);
            } else {
               Player anchor = null;
               if (args.length >= 3) {
                  String anchorToken = args[2];
                  List<Player> anchorMatches = this.resolvePlayers(sender, anchorToken);
                  if (anchorMatches.isEmpty()) {
                     sender.sendMessage(ChatColor.RED + "No online players matched anchor: " + anchorToken);
                     return;
                  }

                  List<Player> aliveNow = this.plugin.game().alivePlayers();

                  for (Player candidate : anchorMatches) {
                     if (aliveNow.contains(candidate)) {
                        anchor = candidate;
                        break;
                     }
                  }

                  if (anchor == null && !anchorToken.startsWith("@")) {
                     anchor = anchorMatches.get(0);
                  }
               }

               if (targets.size() == 1) {
                  this.reportRevive(sender, this.plugin.game().revive(targets.get(0), anchor), targets.get(0));
               } else {
                  int revived = 0;

                  for (Player target : targets) {
                     if (this.plugin.game().revive(target, anchor).status() == ReviveStatus.REVIVED) {
                        revived++;
                     }
                  }

                  sender.sendMessage(ChatColor.YELLOW + "Revived " + revived + " of " + targets.size() + " matched players.");
               }
            }
         }
      }
   }

   private List<Player> resolvePlayers(CommandSender sender, String token) {
      ArrayList<Player> result = new ArrayList<>();

      try {
         for (Entity entity : Bukkit.selectEntities(sender, token)) {
            if (entity instanceof Player player) {
               result.add(player);
            }
         }
      } catch (IllegalArgumentException var7) {
         Player player = Bukkit.getPlayerExact(token);
         if (player != null) {
            result.add(player);
         }
      }

      return result;
   }

   private void reportRevive(CommandSender sender, ReviveResult result, Player target) {
      switch (result.status()) {
         case REVIVED:
            sender.sendMessage(ChatColor.YELLOW + "Revived " + target.getName() + " onto " + result.anchor().getName() + ".");
            break;
         case NOT_RUNNING:
            sender.sendMessage(ChatColor.RED + "A live round must be running.");
            break;
         case PLAYER_NOT_ONLINE:
            sender.sendMessage(ChatColor.RED + "Player is not online.");
            break;
         case PLAYER_NOT_RESPAWNED:
            sender.sendMessage(ChatColor.RED + "That player is still on the death screen. Wait for respawn.");
            break;
         case ALREADY_ALIVE:
            sender.sendMessage(ChatColor.RED + "That player is already alive.");
            break;
         case ANCHOR_NOT_ALIVE:
            sender.sendMessage(ChatColor.RED + "The target player is not alive in the round.");
            break;
         case NO_ALIVE_ANCHOR:
            sender.sendMessage(ChatColor.RED + "There is no alive player to revive onto.");
      }
   }

   private void handleSetLobby(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Stand in the lobby dimension and run /lava setlobby.");
         } else if (!player.getWorld().getName().equals(this.plugin.settings().lobby().world())) {
            sender.sendMessage(
               ChatColor.RED
                  + "Stand inside the lobby dimension ("
                  + this.plugin.settings().lobby().dimensionKey()
                  + ") first. "
                  + ChatColor.GRAY
                  + "You spawn there on join when no round is running."
            );
         } else {
            Location location = player.getLocation();
            this.plugin.getConfig().set("lobby.x", location.getX());
            this.plugin.getConfig().set("lobby.y", location.getY());
            this.plugin.getConfig().set("lobby.z", location.getZ());
            this.plugin.getConfig().set("lobby.yaw", location.getYaw());
            this.plugin.getConfig().set("lobby.pitch", location.getPitch());
            this.plugin.getConfig().set("lobby.configured", true);
            this.plugin.saveConfig();
            this.plugin.reloadSettings();
            LavaConfig.Lobby lobby = this.plugin.settings().lobby();
            sender.sendMessage(
               ChatColor.YELLOW
                  + "Lobby spawn set to "
                  + ChatColor.WHITE
                  + lobby.dimensionKey()
                  + " "
                  + this.formatCoordinate(lobby.x())
                  + ", "
                  + this.formatCoordinate(lobby.y())
                  + ", "
                  + this.formatCoordinate(lobby.z())
                  + ChatColor.YELLOW
                  + ". Players spawn here on join (no round) and after rounds."
            );
         }
      }
   }

   private void handleSetCelebration(CommandSender sender) {
      if (this.requireAdmin(sender)) {
         if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Stand at the celebration spot and run /lava setcelebration.");
         } else {
            Location location = player.getLocation();
            World world = location.getWorld();
            String worldName = world == null ? this.plugin.settings().lobby().world() : world.getName();
            this.plugin.getConfig().set("celebration.lobbyCelebration", true);
            this.plugin.getConfig().set("celebration.configured", true);
            this.plugin.getConfig().set("celebration.world", worldName);
            this.plugin.getConfig().set("celebration.x", location.getX());
            this.plugin.getConfig().set("celebration.y", location.getY());
            this.plugin.getConfig().set("celebration.z", location.getZ());
            this.plugin.getConfig().set("celebration.yaw", location.getYaw());
            this.plugin.getConfig().set("celebration.pitch", location.getPitch());
            this.plugin.saveConfig();
            this.plugin.reloadSettings();
            LavaConfig.Celebration celebration = this.plugin.settings().celebration();
            sender.sendMessage(
               ChatColor.YELLOW
                  + "Celebration spawn set to "
                  + ChatColor.WHITE
                  + celebration.world()
                  + " "
                  + this.formatCoordinate(celebration.x())
                  + ", "
                  + this.formatCoordinate(celebration.y())
                  + ", "
                  + this.formatCoordinate(celebration.z())
                  + ChatColor.YELLOW
                  + ". Players will face yaw "
                  + ChatColor.WHITE
                  + this.formatCoordinate(celebration.yaw())
                  + ChatColor.YELLOW
                  + ", pitch "
                  + ChatColor.WHITE
                  + this.formatCoordinate(celebration.pitch())
                  + ChatColor.YELLOW
                  + " during the celebration."
            );
         }
      }
   }

   private void handleHideNpc(CommandSender sender) {
      if (this.requireAdmin(sender)) {
         this.plugin.celebrationNpcs().hideCelebrationNpcs();
         sender.sendMessage(ChatColor.YELLOW + "Celebration NPCs hidden.");
         this.plugin.logGame("Admin " + sender.getName() + " hid celebration NPCs.");
      }
   }

   private void handleSetLeaderboard(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Usage: Stand where you want the leaderboard and run /lava setleaderboard <type>");
            sender.sendMessage(ChatColor.RED + "Types: wins, kills, rounds");
         } else if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /lava setleaderboard <wins|kills|rounds>");
         } else {
            LeaderboardType type = LeaderboardType.byId(args[1]);
            if (type == null) {
               sender.sendMessage(ChatColor.RED + "Unknown leaderboard type: " + args[1]);
               sender.sendMessage(ChatColor.RED + "Types: wins, kills, rounds");
            } else {
               Location location = player.getLocation();
               this.plugin.leaderboard().setLeaderboardLocation(location, type);
               sender.sendMessage(
                  ChatColor.YELLOW
                     + "Leaderboard added/set to "
                     + ChatColor.WHITE
                     + type.displayName()
                     + ChatColor.YELLOW
                     + " at "
                     + this.formatCoordinate(location.getX())
                     + ", "
                     + this.formatCoordinate(location.getY())
                     + ", "
                     + this.formatCoordinate(location.getZ())
                     + ChatColor.YELLOW
                     + "."
               );
            }
         }
      }
   }

   private void handleLeaderboardTest(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (args.length >= 2 && args[1].equalsIgnoreCase("list")) {
            this.plugin.leaderboard().listLeaderboards(sender);
         } else if (args.length >= 2 && args[1].equalsIgnoreCase("clear")) {
            this.plugin.leaderboard().clearLeaderboard();
            sender.sendMessage(ChatColor.YELLOW + "All leaderboards cleared.");
            this.plugin.logGame("Admin " + sender.getName() + " cleared all leaderboards");
         } else if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
            this.plugin.leaderboard().resetStats();
            sender.sendMessage(ChatColor.YELLOW + "All leaderboard stats reset. Leaderboard and NPC placements were preserved.");
            this.plugin.logGame("Admin " + sender.getName() + " reset all leaderboard stats");
         } else if (args.length >= 3 && args[1].equalsIgnoreCase("add")) {
            if (!(sender instanceof Player player)) {
               sender.sendMessage(ChatColor.RED + "Must be a player to add leaderboard at your location");
            } else {
               LeaderboardType type = LeaderboardType.byId(args[2]);
               if (type == null) {
                  sender.sendMessage(ChatColor.RED + "Unknown leaderboard type: " + args[2]);
                  sender.sendMessage(ChatColor.RED + "Types: wins, kills, rounds");
               } else {
                  Location location = player.getLocation();
                  this.plugin.leaderboard().addLeaderboard(location, type);
                  sender.sendMessage(
                     ChatColor.YELLOW
                        + "Added leaderboard ("
                        + type.displayName()
                        + ChatColor.YELLOW
                        + ") at "
                        + ChatColor.WHITE
                        + this.formatCoordinate(location.getX())
                        + ", "
                        + this.formatCoordinate(location.getY())
                        + ", "
                        + this.formatCoordinate(location.getZ())
                  );
               }
            }
         } else if (args.length < 5) {
            sender.sendMessage(ChatColor.RED + "Usage:");
            sender.sendMessage(ChatColor.RED + "  /lava leaderboard list");
            sender.sendMessage(ChatColor.RED + "  /lava leaderboard add <wins|kills|rounds>");
            sender.sendMessage(ChatColor.RED + "  /lava leaderboard clear");
            sender.sendMessage(ChatColor.RED + "  /lava leaderboard reset");
            sender.sendMessage(ChatColor.RED + "  /lava leaderboard set <player> <stat> <amount>");
            sender.sendMessage(ChatColor.YELLOW + "Example: /lava leaderboard add wins");
            sender.sendMessage(ChatColor.YELLOW + "Example: /lava leaderboard set PlayerName wins 5");
         } else if (!args[1].equalsIgnoreCase("set")) {
            sender.sendMessage(ChatColor.RED + "Unknown subcommand: " + args[1]);
         } else {
            String playerName = args[2];
            String statType = args[3].toLowerCase(Locale.ROOT);

            int amount;
            try {
               amount = Integer.parseInt(args[4]);
            } catch (NumberFormatException var9) {
               sender.sendMessage(ChatColor.RED + "Amount must be a number, got: " + args[4]);
               return;
            }

            Player target = Bukkit.getPlayerExact(playerName);
            if (target == null) {
               sender.sendMessage(ChatColor.RED + "Player not found: " + playerName);
            } else {
               switch (statType) {
                  case "wins":
                     this.plugin.leaderboard().setPlayerWins(target.getUniqueId(), target.getName(), amount);
                     sender.sendMessage(ChatColor.YELLOW + "Set " + target.getName() + "'s wins to " + amount);
                     break;
                  case "kills":
                     this.plugin.leaderboard().setPlayerKills(target.getUniqueId(), target.getName(), amount);
                     sender.sendMessage(ChatColor.YELLOW + "Set " + target.getName() + "'s kills to " + amount);
                     break;
                  case "rounds":
                     this.plugin.leaderboard().setPlayerRounds(target.getUniqueId(), target.getName(), amount);
                     sender.sendMessage(ChatColor.YELLOW + "Set " + target.getName() + "'s rounds to " + amount);
                     break;
                  default:
                     sender.sendMessage(ChatColor.RED + "Unknown stat type: " + statType + ". Use: wins, kills, rounds");
               }

               this.plugin.leaderboard().updateDisplay();
               this.plugin.logGame("Admin " + sender.getName() + " set " + target.getName() + "'s " + statType + " to " + amount);
            }
         }
      }
   }

   private void handleSet(CommandSender sender, String[] args) {
      if (this.requireAdmin(sender)) {
         if (args.length < 2 || !this.handleDisplaySet(sender, args)) {
            if (args.length < 3) {
               sender.sendMessage(ChatColor.RED + "Usage: /lava set <config.path> <value>");
               sender.sendMessage(ChatColor.RED + "Display usage:");
               sender.sendMessage(ChatColor.RED + "  /lava set leaderboard <wins|kills|rounds> [x y z]");
               sender.sendMessage(ChatColor.RED + "  /lava set leaderboardnpc <winner|1kill|2kill|3kill> <dancing|still|crouching> [x y z]");
            } else {
               String path = args[1];
               String rawValue = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
               this.plugin.getConfig().set(path, this.parseConfigValue(rawValue));
               this.plugin.saveConfig();
               this.plugin.reloadSettings();
               sender.sendMessage(ChatColor.YELLOW + path + " set to " + ChatColor.WHITE + rawValue + ChatColor.YELLOW + ".");
            }
         }
      }
   }

   private boolean handleDisplaySet(CommandSender sender, String[] args) {
      String target = args[1].toLowerCase(Locale.ROOT);
      if (target.equals("leaderboard")) {
         if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "Usage: /lava set leaderboard <wins|kills|rounds> [x y z]");
            sender.sendMessage(ChatColor.GRAY + "Coordinates support ~, ~1, and absolute numbers. Omit coordinates to use your current location.");
            return true;
         } else {
            LeaderboardType type = LeaderboardType.byId(args[2]);
            if (type == null) {
               sender.sendMessage(ChatColor.RED + "Unknown leaderboard type: " + args[2]);
               sender.sendMessage(ChatColor.RED + "Types: wins, kills, rounds");
               return true;
            } else {
               Location location = this.resolveCommandLocation(sender, args, 3);
               if (location == null) {
                  return true;
               } else {
                  this.plugin.leaderboard().setLeaderboardLocation(location, type);
                  sender.sendMessage(
                     ChatColor.YELLOW
                        + "Leaderboard added/set to "
                        + ChatColor.WHITE
                        + type.displayName()
                        + ChatColor.YELLOW
                        + " at "
                        + this.formatLocation(location)
                        + ChatColor.YELLOW
                        + "."
                  );
                  return true;
               }
            }
         }
      } else if (!target.equals("leaderboardnpc")) {
         return false;
      } else if (args.length < 4) {
         sender.sendMessage(ChatColor.RED + "Usage: /lava set leaderboardnpc <winner|1kill|2kill|3kill> <dancing|still|crouching> [x y z]");
         return true;
      } else {
         CelebrationNpcSlot slot = CelebrationNpcSlot.byCommandId(args[2]);
         if (slot == null) {
            sender.sendMessage(ChatColor.RED + "Unknown leaderboard NPC slot: " + args[2]);
            sender.sendMessage(ChatColor.RED + "Slots: winner, 1kill, 2kill, 3kill");
            return true;
         } else {
            CelebrationNpcMode mode = CelebrationNpcMode.byId(args[3]);
            if (mode == null) {
               sender.sendMessage(ChatColor.RED + "Unknown leaderboard NPC mode: " + args[3]);
               sender.sendMessage(ChatColor.RED + "Modes: dancing, still, crouching");
               return true;
            } else {
               Location location = this.resolveCommandLocation(sender, args, 4);
               if (location == null) {
                  return true;
               } else {
                  this.plugin.celebrationNpcs().setPlacement(slot, location, mode);
                  sender.sendMessage(
                     ChatColor.YELLOW
                        + slot.displayName()
                        + " NPC location set to "
                        + ChatColor.WHITE
                        + this.formatLocation(location)
                        + ChatColor.YELLOW
                        + " ("
                        + mode.id()
                        + ")."
                  );
                  return true;
               }
            }
         }
      }
   }

   private Location resolveCommandLocation(CommandSender sender, String[] args, int startIndex) {
      Location base;
      if (sender instanceof Player player) {
         base = player.getLocation();
      } else {
         base = null;
      }

      if (args.length <= startIndex) {
         if (base == null) {
            sender.sendMessage(ChatColor.RED + "Console must provide coordinates and world.");
            return null;
         } else {
            return base;
         }
      } else if (args.length - startIndex < 3) {
         sender.sendMessage(ChatColor.RED + "Location must be x y z, for example: ~ ~ ~");
         return null;
      } else {
         World world = base != null ? base.getWorld() : null;
         if (args.length > startIndex + 3) {
            world = Bukkit.getWorld(args[startIndex + 3]);
         }

         if (world == null) {
            sender.sendMessage(ChatColor.RED + "Unknown or missing world. Add a world name after x y z.");
            return null;
         } else {
            try {
               double x = this.parseCoordinate(args[startIndex], base == null ? 0.0 : base.getX());
               double y = this.parseCoordinate(args[startIndex + 1], base == null ? 0.0 : base.getY());
               double z = this.parseCoordinate(args[startIndex + 2], base == null ? 0.0 : base.getZ());
               float yaw = base == null ? 0.0F : base.getYaw();
               float pitch = base == null ? 0.0F : base.getPitch();
               return new Location(world, x, y, z, yaw, pitch);
            } catch (NumberFormatException var15) {
               sender.sendMessage(ChatColor.RED + "Invalid location. Use numbers or relative values like ~, ~1, ~-2.");
               return null;
            }
         }
      }
   }

   private double parseCoordinate(String token, double base) {
      if (token.equals("~")) {
         return base;
      } else {
         return token.startsWith("~") ? base + Double.parseDouble(token.substring(1)) : Double.parseDouble(token);
      }
   }

   private String formatLocation(Location location) {
      World world = location.getWorld();
      String worldName = world == null ? "unknown" : world.getName();
      return worldName
         + " "
         + this.formatCoordinate(location.getX())
         + ", "
         + this.formatCoordinate(location.getY())
         + ", "
         + this.formatCoordinate(location.getZ());
   }

   private void handleGet(CommandSender sender, String[] args) {
      if (args.length != 2) {
         sender.sendMessage(ChatColor.RED + "Usage: /lava get <config.path>");
      } else {
         Object value = this.plugin.getConfig().get(args[1]);
         sender.sendMessage(ChatColor.YELLOW + args[1] + ": " + ChatColor.WHITE + (value == null ? "<not set>" : value.toString()));
      }
   }

   private void handleReload(CommandSender sender) {
      if (this.requireAdmin(sender)) {
         this.plugin.reloadSettings();
         sender.sendMessage(ChatColor.YELLOW + "LavaRising config reloaded.");
      }
   }

   private boolean canStart(CommandSender sender) {
      if (this.plugin.game().isAdmin(sender)) {
         return true;
      } else if (this.plugin.game().isEventModeLocked()) {
         sender.sendMessage(ChatColor.RED + "Event mode is on: only an admin can start the round.");
         return false;
      } else if (!sender.hasPermission("lavarising.start")) {
         sender.sendMessage(ChatColor.RED + "You do not have permission to start rounds.");
         return false;
      } else if (this.plugin.settings().start().publicStartWhenNoAdminOnline() && !this.hasOnlineAdmin()) {
         return true;
      } else {
         sender.sendMessage(ChatColor.RED + "An admin is online, so an admin must start the round.");
         return false;
      }
   }

   private boolean hasOnlineAdmin() {
      return Bukkit.getOnlinePlayers().stream().anyMatch(this.plugin.game()::isAdmin);
   }

   private boolean requireAdmin(CommandSender sender) {
      if (this.plugin.game().isAdmin(sender)) {
         return true;
      } else {
         sender.sendMessage(ChatColor.RED + "You do not have permission to use this command.");
         return false;
      }
   }

   private Object parseConfigValue(String rawValue) {
      String normalized = rawValue.trim();
      if (normalized.equalsIgnoreCase("true") || normalized.equalsIgnoreCase("false")) {
         return Boolean.parseBoolean(normalized);
      } else if (normalized.contains(",")) {
         return Stream.of(normalized.split(",")).map(String::trim).filter(value -> !value.isEmpty()).toList();
      } else {
         try {
            return Integer.parseInt(normalized);
         } catch (NumberFormatException var6) {
            try {
               return Double.parseDouble(normalized);
            } catch (NumberFormatException var5) {
               return rawValue;
            }
         }
      }
   }

   private String speedLabel() {
      Double bypass = this.plugin.game().lavaSpeedBypassSeconds();
      if (bypass != null) {
         return this.formatSeconds(bypass) + "s bypass";
      } else {
         LavaPhase phase = this.plugin.game().phaseForNextLayer();
         return phase.displayName() + " " + this.formatSeconds(this.plugin.settings().lavaSpeed(phase)) + "s";
      }
   }

   private void sendHelp(CommandSender sender) {
      sender.sendMessage(ChatColor.YELLOW + "LavaRising commands:");
      sender.sendMessage(ChatColor.GRAY + "/lava start [gamemode]" + ChatColor.DARK_GRAY + " - start a gamemode vote (gamemode argument is admin-only)");
      sender.sendMessage(ChatColor.GRAY + "/start [gamemode]" + ChatColor.DARK_GRAY + " - shortcut for /lava start");
      sender.sendMessage(ChatColor.GRAY + "/admin or /lavaadmin <command>" + ChatColor.DARK_GRAY + " - operator-only root for all /lava commands");
      sender.sendMessage(ChatColor.GRAY + "/admin start [gamemode]" + ChatColor.DARK_GRAY + " - bypass minimum players; vote if configured, or use an enabled mode directly");
      sender.sendMessage(ChatColor.GRAY + "/lava admin start [gamemode] or /lava start force [gamemode]" + ChatColor.DARK_GRAY + " - aliases for /admin start");
      sender.sendMessage(ChatColor.GRAY + "/lava stop" + ChatColor.DARK_GRAY + " - stop the round and return players to the lobby");
      sender.sendMessage(ChatColor.GRAY + "/lava event [on|off]" + ChatColor.DARK_GRAY + " - event mode: while an admin is online, only admins can start rounds");
      sender.sendMessage(ChatColor.GRAY + "/lava speedup" + ChatColor.DARK_GRAY + " - vote to speed up the lava (vote opens 3 minutes into a round)");
      sender.sendMessage(ChatColor.GRAY + "/lava gui [edit|preview|title <text>|reset]" + ChatColor.DARK_GRAY + " - edit the gamemode vote menu");
      sender.sendMessage(ChatColor.GRAY + "/lava reset" + ChatColor.DARK_GRAY + " - stop and reset the round");
      sender.sendMessage(ChatColor.GRAY + "/lava reload" + ChatColor.DARK_GRAY + " - reload configuration");
      sender.sendMessage(ChatColor.GRAY + "/lava status" + ChatColor.DARK_GRAY + " - show state");
      sender.sendMessage(ChatColor.GRAY + "/lava bypass [seconds|clear]" + ChatColor.DARK_GRAY + " - override lava speed");
      sender.sendMessage(ChatColor.GRAY + "/lava setlobby" + ChatColor.DARK_GRAY + " - set the lobby spawn (stand in the lobby dimension)");
      sender.sendMessage(ChatColor.GRAY + "/lava setcelebration" + ChatColor.DARK_GRAY + " - set the post-round celebration spawn and facing direction");
      sender.sendMessage(ChatColor.GRAY + "/lava hideNPC" + ChatColor.DARK_GRAY + " - hide current celebration NPCs");
      sender.sendMessage(
         ChatColor.GRAY + "/lava setleaderboard <wins|kills|rounds>" + ChatColor.DARK_GRAY + " - add/set a leaderboard hologram (stand where you want it)"
      );
      sender.sendMessage(ChatColor.GRAY + "/lava set leaderboard <wins|kills|rounds> [x y z]" + ChatColor.DARK_GRAY + " - add/set a leaderboard hologram");
      sender.sendMessage(
         ChatColor.GRAY
            + "/lava set leaderboardnpc <winner|1kill|2kill|3kill> <dancing|still|crouching> [x y z]"
            + ChatColor.DARK_GRAY
            + " - set celebration NPC slots"
      );
      sender.sendMessage(
         ChatColor.GRAY + "/lava leaderboard reset" + ChatColor.DARK_GRAY + " - reset all player stats without moving leaderboard/NPC placements"
      );
      sender.sendMessage(ChatColor.GRAY + "/lava revive <player|@a|@r|@s|@p> [anchor]" + ChatColor.DARK_GRAY + " - revive a player (supports target selectors)");
      sender.sendMessage(ChatColor.GRAY + "/lava set <path> <value>" + ChatColor.DARK_GRAY + " - update config");
      sender.sendMessage(ChatColor.GRAY + "/lava get <path>" + ChatColor.DARK_GRAY + " - show a config value");
      sender.sendMessage(ChatColor.GRAY + "/lava help" + ChatColor.DARK_GRAY + " - show this help");
   }

   private String formatSeconds(double seconds) {
      return Math.abs(seconds - Math.rint(seconds)) < 1.0E-4 ? Integer.toString((int)Math.rint(seconds)) : String.format(Locale.ROOT, "%.2f", seconds);
   }

   private String formatCoordinate(double value) {
      return Math.abs(value - Math.rint(value)) < 1.0E-4 ? Integer.toString((int)Math.rint(value)) : String.format(Locale.ROOT, "%.1f", value);
   }

   private List<String> enabledModeIds() {
      return this.plugin.gamemodes().enabledModes().stream().map(GameModeType::id).toList();
   }

   public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
      boolean adminRoot = command.getName().equalsIgnoreCase("admin") || command.getName().equalsIgnoreCase("lavaadmin");
      if (adminRoot && !this.plugin.game().isAdmin(sender)) {
         return Collections.emptyList();
      }
      if (command.getName().equalsIgnoreCase("start")) {
         if (args.length == 2 && args[0].equalsIgnoreCase("force") && this.plugin.game().isAdmin(sender)) {
            return this.filter(this.enabledModeIds(), args[1]);
         }
         return args.length == 1 ? this.filter(this.enabledModeIds(), args[0]) : Collections.emptyList();
      } else if (args.length == 1) {
         return this.filter(SUBCOMMANDS, args[0]);
      } else if (args.length == 0) {
         return Collections.emptyList();
      } else {
         String sub = args[0].toLowerCase(Locale.ROOT);
         if (sub.equals("admin") && args.length == 2) {
            return this.plugin.game().isAdmin(sender) ? this.filter(List.of("start"), args[1]) : Collections.emptyList();
         } else if (((sub.equals("admin") && args[1].equalsIgnoreCase("start"))
            || (sub.equals("start") && args[1].equalsIgnoreCase("force"))) && args.length == 3) {
            return this.plugin.game().isAdmin(sender) ? this.filter(this.enabledModeIds(), args[2]) : Collections.emptyList();
         } else if ((sub.equals("set") || sub.equals("get")) && args.length == 2) {
            if (sub.equals("set")) {
               ArrayList<String> values = new ArrayList<>(DISPLAY_SET_TARGETS);
               values.addAll(SETTINGS);
               return this.filter(values, args[1]);
            } else {
               return this.filter(SETTINGS, args[1]);
            }
         } else if (sub.equals("set") && args.length == 3 && args[1].equalsIgnoreCase("leaderboard")) {
            return this.filter(List.of("wins", "kills", "rounds"), args[2]);
         } else if (sub.equals("set") && args.length == 3 && args[1].equalsIgnoreCase("leaderboardnpc")) {
            return this.filter(List.of("winner", "1kill", "2kill", "3kill"), args[2]);
         } else if (sub.equals("set") && args.length == 4 && args[1].equalsIgnoreCase("leaderboardnpc")) {
            return this.filter(List.of("dancing", "still", "crouching"), args[3]);
         } else if (!sub.equals("set")
            || args.length < 4
            || !args[1].equalsIgnoreCase("leaderboard") && (!args[1].equalsIgnoreCase("leaderboardnpc") || args.length < 5)) {
            if (sub.equals("bypass") && args.length == 2) {
               return this.filter(List.of("0.25", "0.5", "1", "2", "clear"), args[1]);
            } else if (sub.equals("event") && args.length == 2) {
               return this.plugin.game().isAdmin(sender) ? this.filter(List.of("on", "off"), args[1]) : Collections.emptyList();
            } else if (sub.equals("gui") && args.length == 2) {
               return this.plugin.game().isAdmin(sender) ? this.filter(List.of("edit", "preview", "title", "reset"), args[1]) : Collections.emptyList();
            } else if (!sub.equals("revive") || args.length != 2 && args.length != 3) {
               if (sub.equals("start") && args.length == 2) {
                  return this.filter(this.enabledModeIds(), args[1]);
               } else if (sub.equals("setleaderboard") && args.length == 2) {
                  return this.filter(List.of("wins", "kills", "rounds"), args[1]);
               } else {
                  if (sub.equals("leaderboard")) {
                     if (args.length == 2) {
                        return this.filter(List.of("list", "add", "clear", "reset", "set"), args[1]);
                     }

                     if (args.length == 3 && args[1].equalsIgnoreCase("add")) {
                        return this.filter(List.of("wins", "kills", "rounds"), args[2]);
                     }

                     if (args.length == 3 && args[1].equalsIgnoreCase("set")) {
                        ArrayList<String> players = new ArrayList<>();
                        Bukkit.getOnlinePlayers().forEach(p -> players.add(p.getName()));
                        return this.filter(players, args[2]);
                     }

                     if (args.length == 4 && args[1].equalsIgnoreCase("set")) {
                        return this.filter(List.of("wins", "kills", "rounds"), args[3]);
                     }
                  }

                  return Collections.emptyList();
               }
            } else {
               ArrayList<String> options = new ArrayList<>(List.of("@a", "@p", "@r", "@s"));
               Bukkit.getOnlinePlayers().forEach(p -> options.add(p.getName()));
               return this.filter(options, args[args.length - 1]);
            }
         } else {
            return this.filter(List.of("~"), args[args.length - 1]);
         }
      }
   }

   private List<String> filter(List<String> values, String token) {
      String lower = token.toLowerCase(Locale.ROOT);
      return values.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
   }
}
