package com.lavarising.v2;

import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;

/**
 * Hard build cap during rounds (round.buildCapY, default 200): no blocks or buckets above it in the game world. The
 * lava tops out above it (round.maxLavaY 204), so nobody can out-build the final rise.
 */
public final class RoundLimits implements Listener {
   private final LavaRisingPlugin plugin;

   public RoundLimits(LavaRisingPlugin plugin) {
      this.plugin = plugin;
   }

   static boolean aboveCap(int y, int cap) {
      return y > cap;
   }

   private boolean blocked(Player player, Block block) {
      World world = this.plugin.arena().mainWorld();
      int cap = this.plugin.getConfig().getInt("round.buildCapY", 200);
      if (this.plugin.game().isRoundActive() && world != null && block.getWorld().equals(world) && aboveCap(block.getY(), cap)) {
         player.sendActionBar(ChatColor.RED + "You can't build above Y=" + cap + ".");
         return true;
      } else {
         return false;
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onPlace(BlockPlaceEvent event) {
      if (this.blocked(event.getPlayer(), event.getBlockPlaced())) {
         event.setCancelled(true);
      }
   }

   @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
   public void onBucket(PlayerBucketEmptyEvent event) {
      if (this.blocked(event.getPlayer(), event.getBlockClicked().getRelative(event.getBlockFace()))) {
         event.setCancelled(true);
      }
   }
}
