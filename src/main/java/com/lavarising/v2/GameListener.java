package com.lavarising.v2;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.InventoryType.SlotType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

public final class GameListener implements Listener {
   private static final int NAUSEA_TICKS = 200;
   private static final int BLINDNESS_TICKS = 100;
   private static final NamespacedKey ROUND_DROP_KEY = new NamespacedKey("lavarising", "round-drop");
   private final LavaRisingPlugin plugin;
   private final Map<UUID, Integer> highBuildAttempts = new HashMap<>();

   public GameListener(LavaRisingPlugin plugin) {
      this.plugin = plugin;
   }

   @EventHandler
   public void onJoin(PlayerJoinEvent event) {
      Player player = event.getPlayer();
      this.plugin.getServer().getScheduler().runTaskLater(this.plugin, () -> {
         if (player.isOnline()) {
            this.plugin.game().handleJoin(player);
         }
      }, 1L);
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent event) {
      Player player = event.getPlayer();
      if (this.plugin.game().isActivePlayer(player)) {
         this.plugin.game().handleDeath(player);
      }
   }

   @EventHandler
   public void onDeath(PlayerDeathEvent event) {
      Player deadPlayer = event.getEntity();
      Player killer = deadPlayer.getKiller();
      boolean inRoundDeath = this.plugin.game().isActivePlayer(deadPlayer);
      GameManager.KillCredit killCredit = this.plugin.game().resolveDeathCredit(deadPlayer, killer);
      if (this.plugin.game().isRoundActive()) {
         this.markRoundDrops(event);
      }

      this.plugin
         .logGame(
            "PlayerDeathEvent: player="
               + deadPlayer.getName()
               + ", killer="
               + (killer != null ? killer.getName() : "none")
               + ", creditedKiller="
               + (killCredit != null ? killCredit.killerName() : "none")
               + ", creditType="
               + (killCredit != null ? killCredit.type() : "none")
         );
      if (killCredit != null) {
         String deathMessage = this.plugin.game().deathMessage(deadPlayer, killCredit);
         if (deathMessage != null) {
            event.setDeathMessage(deathMessage);
         }

         this.plugin.logGame("  - Handling kill for: " + killCredit.killerName());
         this.plugin.game().handleKill(killCredit);
      }

      if (inRoundDeath) {
         event.setKeepInventory(false);
         event.setKeepLevel(true);
         this.plugin.leaderboard().recordPlayerDeath(deadPlayer.getUniqueId(), deadPlayer.getName());
         this.plugin.leaderboard().saveStats();
         this.plugin.leaderboard().updateDisplay();
         this.plugin.logGame("  - Death stat saved for: " + deadPlayer.getName());
      }

      this.plugin.logGame("  - Handling death for: " + deadPlayer.getName());
      this.plugin.game().handleDeath(deadPlayer);
      this.plugin.logGame("PlayerDeathEvent complete");
   }

   @EventHandler(
      ignoreCancelled = true
   )
   public void onPlayerDropItem(PlayerDropItemEvent event) {
      if (this.plugin.game().isRoundActive()) {
         this.markRoundDrop(event.getItemDrop().getItemStack());
      }
   }

   private void markRoundDrops(PlayerDeathEvent event) {
      for (ItemStack drop : event.getDrops()) {
         this.markRoundDrop(drop);
      }
   }

   private void markRoundDrop(ItemStack drop) {
      if (drop != null && !drop.getType().isAir()) {
         ItemMeta meta = drop.getItemMeta();
         if (meta != null) {
            meta.getPersistentDataContainer().set(ROUND_DROP_KEY, PersistentDataType.BYTE, (byte)1);
            drop.setItemMeta(meta);
         }
      }
   }

   @EventHandler
   public void onInventoryClick(InventoryClickEvent event) {
      Inventory top = event.getView().getTopInventory();
      if (top.getHolder() instanceof GamemodeVote vote) {
         event.setCancelled(true);
         HumanEntity humanEntity;
         if (event.getClickedInventory() == top && (humanEntity = event.getWhoClicked()) instanceof Player) {
            Player player = (Player)humanEntity;
            vote.handleClick(player, event.getSlot());
         }
      }
   }

   @EventHandler
   public void onJuggernautHelmet(InventoryClickEvent event) {
      if (event.getWhoClicked() instanceof Player player && this.plugin.game().isJuggernaut(player)) {
         if (event.getSlotType() == SlotType.ARMOR && event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.WITHER_SKELETON_SKULL) {
            event.setCancelled(true);
         }
      }
   }

   @EventHandler
   public void onInventoryClose(InventoryCloseEvent event) {
      if (event.getInventory().getHolder() instanceof GamemodeVote vote) {
         if (event.getPlayer() instanceof Player player) {
            if (!vote.isClosing() && vote == this.plugin.game().currentVote() && !vote.hasVoted(player)) {
               player.sendMessage(ChatColor.RED + "You must vote for a gamemode before closing!");
               Bukkit.getScheduler()
                  .runTask(
                     this.plugin,
                     () -> {
                        if (!vote.isClosing()
                           && vote == this.plugin.game().currentVote()
                           && !vote.hasVoted(player)
                           && player.isOnline()
                           && player.getGameMode() != GameMode.SPECTATOR) {
                           vote.open(player);
                        }
                     }
                  );
            }
         }
      }
   }

   @EventHandler
   public void onRespawn(PlayerRespawnEvent event) {
      Player player = event.getPlayer();
      Location lobby;
      if (this.plugin.game().isEliminated(player) && this.plugin.game().isRoundActive() && (lobby = this.plugin.game().lobbyLocation()) != null) {
         event.setRespawnLocation(lobby);
      }

      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> this.plugin.game().handleRespawn(player));
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = false
   )
   public void onDamageByEntity(EntityDamageByEntityEvent event) {
      Player attacker = this.attackingPlayer(event.getDamager());
      if (attacker != null) {
         GameManager game = this.plugin.game();
         Entity target = event.getEntity();
         if (game.isCombatLive()) {
            if (target instanceof Player targetPlayer) {
               if (!game.isPvpEnabled() || !game.canFight(attacker) || !game.canFight(targetPlayer)) {
                  event.setCancelled(true);
               } else if (game.isFriendlyFire(attacker, targetPlayer)) {
                  event.setCancelled(true);
               } else {
                  game.ensureRoundPvpState();
                  game.recordKillClaim(attacker, targetPlayer);
                  event.setCancelled(false);
               }
            } else {
               if (target instanceof LivingEntity && attacker.getGameMode() != GameMode.SPECTATOR) {
                  event.setCancelled(false);
               }
            }
         } else {
            if (target instanceof Player || attacker.getGameMode() != GameMode.CREATIVE) {
               event.setCancelled(true);
            }
         }
      }
   }

   @EventHandler
   public void onShootBow(EntityShootBowEvent event) {
      ItemStack bow = event.getBow();
      if (bow != null && bow.hasItemMeta()) {
         ItemMeta meta = bow.getItemMeta();
         if (meta != null && meta.hasDisplayName() && ChatColor.stripColor(meta.getDisplayName()).equalsIgnoreCase("TNT Bow")) {
            event.getProjectile().setMetadata("lr_tntbow", new FixedMetadataValue(this.plugin, true));
         }
      }
   }

   @EventHandler
   public void onProjectileHit(ProjectileHitEvent event) {
      if (event.getEntity().hasMetadata("lr_tntbow")) {
         Location location = event.getEntity().getLocation();
         World world = location.getWorld();
         event.getEntity().remove();
         if (world != null) {
            for (int i = 0; i < 3; i++) {
               world.spawn(location.clone().add((i - 1) * 0.6, 0.5, 0.0), TNTPrimed.class);
            }
         }
      }
   }

   @EventHandler
   public void onCraft(CraftItemEvent event) {
      if (this.plugin.game().isWaiting() || this.plugin.game().state() == GameState.CELEBRATION) {
         event.setCancelled(true);
      }
   }

   @EventHandler
   public void onPrepareCraft(PrepareItemCraftEvent event) {
      if (this.plugin.game().isWaiting() || this.plugin.game().state() == GameState.CELEBRATION) {
         event.getInventory().setResult(null);
      }
   }

   @EventHandler(
      ignoreCancelled = true
   )
   public void onBlockPlace(BlockPlaceEvent event) {
      this.enforceBuildLimit(event);
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onBlockBreak(BlockBreakEvent event) {
      this.repairAfterBlockEvent(event.getBlock(), "block break by " + event.getPlayer().getName());
   }

   @EventHandler(
      ignoreCancelled = true
   )
   public void onSilkTouchHands(BlockBreakEvent event) {
      GameManager game = this.plugin.game();
      if (game.isLavaRising() && this.plugin.gamemodes().settings(game.activeMode()).silkTouchHands()) {
         Player player = event.getPlayer();
         Block block = event.getBlock();
         if (game.isActivePlayer(player) && !game.isCoveredByActiveLava(block)) {
            Material type = block.getType();
            if (type.isBlock() && type.isItem()) {
               event.setDropItems(false);

               for (ItemStack extra : player.getInventory().addItem(new ItemStack[]{new ItemStack(type)}).values()) {
                  player.getWorld().dropItemNaturally(block.getLocation(), extra);
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onBlockPlaceRepair(BlockPlaceEvent event) {
      this.repairAfterBlockEvent(event.getBlockPlaced(), "block place by " + event.getPlayer().getName());
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onBlockExplode(BlockExplodeEvent event) {
      this.repairExplosion(event.blockList());
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onEntityExplode(EntityExplodeEvent event) {
      this.repairExplosion(event.blockList());
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onChunkLoad(ChunkLoadEvent event) {
      Chunk chunk = event.getChunk();
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
         int repaired = this.plugin.game().repairCoveredLavaInChunk(chunk);
         if (repaired > 0) {
            this.plugin.logGame("Lava integrity repaired loaded chunk: " + chunk.getX() + "," + chunk.getZ() + ", blocks=" + repaired + ".");
         }
      });
   }

   private void enforceBuildLimit(BlockPlaceEvent event) {
      LavaConfig.BuildLimits limits = this.plugin.settings().buildLimits();
      GameManager game = this.plugin.game();
      if (limits.enabled() && game.isLavaRising() && game.currentY() < limits.unlockWhenLavaY()) {
         Player player = event.getPlayer();
         int blockY = event.getBlockPlaced().getY();
         if (blockY > limits.warningY()) {
            UUID uuid = player.getUniqueId();
            int attempts = this.highBuildAttempts.getOrDefault(uuid, 0) + 1;
            this.highBuildAttempts.put(uuid, attempts);
            player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 200, 0, false, true, true), true);
            if (attempts >= 2) {
               player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 100, 0, false, true, true), true);
            }
         }

         if (blockY > limits.lockY()) {
            event.setCancelled(true);
            player.sendActionBar(ChatColor.RED + "Build limit is Y=" + limits.lockY() + " until lava reaches Y=" + limits.unlockWhenLavaY() + ".");
         }
      } else {
         this.highBuildAttempts.clear();
      }
   }

   private void repairAfterBlockEvent(Block block, String reason) {
      if (this.plugin.game().isCoveredByActiveLava(block)) {
         this.plugin
            .getServer()
            .getScheduler()
            .runTask(
               this.plugin,
               () -> {
                  if (this.plugin.game().forceLavaAtCoveredBlock(block)) {
                     this.plugin
                        .logGame(
                           "Lava integrity repaired after "
                              + reason
                              + ": "
                              + block.getWorld().getName()
                              + " "
                              + block.getX()
                              + ","
                              + block.getY()
                              + ","
                              + block.getZ()
                              + "."
                        );
                  }
               }
            );
      }
   }

   private void repairExplosion(List<Block> blocks) {
      HashSet<Chunk> chunks = new HashSet<>();

      for (Block block : blocks) {
         if (this.plugin.game().isCoveredByActiveLava(block)) {
            chunks.add(block.getChunk());
         }
      }

      if (!chunks.isEmpty()) {
         this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            int repaired = 0;

            for (Chunk chunk : chunks) {
               repaired += this.plugin.game().repairCoveredLavaInChunk(chunk);
            }

            if (repaired > 0) {
               this.plugin.logGame("Lava integrity repaired explosion: chunks=" + chunks.size() + ", blocks=" + repaired + ".");
            }
         });
      }
   }

   private Player attackingPlayer(Entity damager) {
      if (damager instanceof Player player) {
         return player;
      } else {
         Projectile projectile;
         ProjectileSource shooter;
         if (damager instanceof Projectile && (shooter = (projectile = (Projectile)damager).getShooter()) instanceof Player) {
            Player player = (Player)shooter;
            return player;
         } else {
            return null;
         }
      }
   }
}
