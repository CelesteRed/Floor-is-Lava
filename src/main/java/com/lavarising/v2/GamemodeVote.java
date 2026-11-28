package com.lavarising.v2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** The gamemode vote menu: a large chest laid out by {@link VoteGuiLayout}. A preview copy ignores clicks. */
public final class GamemodeVote implements InventoryHolder {
   private static final int BAR_LENGTH = 10;
   private final GamemodeService gamemodes;
   private final List<GameModeType> options;
   private final Map<Integer, GameModeType> slotToMode = new HashMap<>();
   private final Map<UUID, GameModeType> votes = new HashMap<>();
   private final VoteGuiLayout layout;
   private final Inventory inventory;
   private final boolean preview;
   private boolean closing;

   public GamemodeVote(GamemodeService gamemodes, List<GameModeType> options) {
      this(gamemodes, options, VoteGuiLayout.active(), false);
   }

   public GamemodeVote(GamemodeService gamemodes, List<GameModeType> options, VoteGuiLayout layout, boolean preview) {
      this.gamemodes = gamemodes;
      this.options = new ArrayList<>(options);
      this.layout = layout;
      this.preview = preview;
      this.inventory = Bukkit.createInventory(this, VoteGuiLayout.SIZE, layout.title() + (preview ? ChatColor.DARK_GRAY + " (preview)" : ""));
      this.renderFrame();
      this.render();
   }

   public Inventory getInventory() {
      return this.inventory;
   }

   public boolean isPreview() {
      return this.preview;
   }

   public void open(Player player) {
      player.openInventory(this.inventory);
   }

   public void closeAll() {
      this.closing = true;

      for (HumanEntity viewer : new ArrayList<>(this.inventory.getViewers())) {
         viewer.closeInventory();
      }
   }

   public boolean hasVoted(Player player) {
      return this.votes.containsKey(player.getUniqueId());
   }

   public boolean isClosing() {
      return this.closing;
   }

   /** Records a vote for the mode in that slot; false for previews and non-mode slots. */
   boolean recordVote(UUID playerId, int slot) {
      GameModeType type = this.slotToMode.get(slot);
      if (type != null && !this.preview) {
         this.votes.put(playerId, type);
         return true;
      } else {
         return false;
      }
   }

   public void handleClick(Player player, int slot) {
      if (this.recordVote(player.getUniqueId(), slot)) {
         GameModeType type = this.slotToMode.get(slot);
         player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0F, 1.2F);
         player.sendActionBar(ChatColor.GREEN + "You voted for " + this.gamemodes.settings(type).coloredName());
         this.render();

         for (HumanEntity viewer : new ArrayList<>(this.inventory.getViewers())) {
            if (viewer instanceof Player p) {
               p.updateInventory();
            }
         }
      }
   }

   public GameModeType winner(Random random, GameModeType fallback) {
      LinkedHashMap<GameModeType, Integer> counts = new LinkedHashMap<>();

      for (GameModeType gameModeType : this.options) {
         counts.put(gameModeType, 0);
      }

      for (GameModeType gameModeType : this.votes.values()) {
         counts.merge(gameModeType, 1, Integer::sum);
      }

      int max = 0;

      for (int count : counts.values()) {
         max = Math.max(max, count);
      }

      if (max == 0) {
         return fallback != null && this.options.contains(fallback) ? fallback : this.options.get(random.nextInt(this.options.size()));
      } else {
         ArrayList<GameModeType> arrayList = new ArrayList<>();

         for (Entry<GameModeType, Integer> entry : counts.entrySet()) {
            if (entry.getValue() == max) {
               arrayList.add(entry.getKey());
            }
         }

         return arrayList.get(random.nextInt(arrayList.size()));
      }
   }

   private void renderFrame() {
      for (int slot = 0; slot < VoteGuiLayout.SIZE; slot++) {
         Material pane = VoteGuiLayout.isBorderSlot(slot) ? this.layout.border() : this.layout.filler();
         if (pane != Material.AIR) {
            this.inventory.setItem(slot, pane(pane));
         }
      }
   }

   private void render() {
      for (int slot : this.slotToMode.keySet()) {
         Material pane = this.layout.filler();
         this.inventory.setItem(slot, pane == Material.AIR ? null : pane(pane));
      }

      this.slotToMode.clear();
      int leader = 0;

      for (GameModeType type : this.options) {
         leader = Math.max(leader, this.countVotes(type));
      }

      for (Entry<GameModeType, Integer> entry : this.layout.resolve(this.options).entrySet()) {
         this.slotToMode.put(entry.getValue(), entry.getKey());
         this.inventory.setItem(entry.getValue(), this.buildItem(entry.getKey(), leader));
      }

      this.inventory.setItem(VoteGuiLayout.INFO_SLOT, this.buildInfo());
   }

   static ItemStack pane(Material material) {
      ItemStack item = new ItemStack(material);
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         meta.setDisplayName(" ");
         meta.setHideTooltip(true);
         item.setItemMeta(meta);
      }

      return item;
   }

   private ItemStack buildInfo() {
      ItemStack item = new ItemStack(Material.NETHER_STAR);
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         meta.setDisplayName("" + ChatColor.GOLD + ChatColor.BOLD + "Vote for a Gamemode");
         List<String> lore = new ArrayList<>();
         lore.add(ChatColor.GRAY + "Click a gamemode below to vote.");
         lore.add(ChatColor.GRAY + "Most votes wins; ties are random.");
         lore.add("");
         lore.add(ChatColor.YELLOW + "Votes cast: " + ChatColor.WHITE + this.votes.size());
         meta.setLore(lore);
         item.setItemMeta(meta);
      }

      return item;
   }

   private ItemStack buildItem(GameModeType type, int leader) {
      GamemodeSettings settings = this.gamemodes.settings(type);
      int votesFor = this.countVotes(type);
      ItemStack item = new ItemStack(settings.icon());
      item.setAmount(Math.max(1, Math.min(64, votesFor)));
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         meta.setDisplayName(settings.coloredName());
         ArrayList<String> lore = new ArrayList<>();
         lore.add("");

         for (String line : settings.description()) {
            lore.add(ChatColor.GRAY + line);
         }

         lore.add("");
         lore.add(ChatColor.YELLOW + "Votes: " + ChatColor.WHITE + votesFor + " " + this.bar(votesFor));
         if (votesFor > 0 && votesFor == leader) {
            lore.add("" + ChatColor.GOLD + ChatColor.BOLD + "Leading!");
         }

         lore.add("");
         lore.add("" + ChatColor.GREEN + ChatColor.BOLD + "Click to vote!");
         meta.setLore(lore);
         meta.setEnchantmentGlintOverride(votesFor > 0 && votesFor == leader);
         item.setItemMeta(meta);
      }

      return item;
   }

   private String bar(int votesFor) {
      int total = this.votes.size();
      int filled = total == 0 ? 0 : Math.round((float)votesFor * BAR_LENGTH / total);
      return ChatColor.GREEN + "|".repeat(filled) + ChatColor.DARK_GRAY + "|".repeat(BAR_LENGTH - filled);
   }

   private int countVotes(GameModeType type) {
      int count = 0;

      for (GameModeType vote : this.votes.values()) {
         if (vote == type) {
            count++;
         }
      }

      return count;
   }
}
