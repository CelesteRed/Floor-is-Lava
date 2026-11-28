package com.lavarising.v2;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Admin editor for the vote menu (/lava gui). Works on a draft; nothing changes until Save.
 * Left-click a mode to pick it up, then click another body slot to move or swap it. Right-click toggles the mode on/off.
 * Shift-click sets the mode icon to the item in your main hand. Footer buttons: filler, border, auto layout, preview,
 * save, discard.
 */
public final class VoteGuiEditor implements InventoryHolder {
   static final int FILLER_BUTTON = 45;
   static final int BORDER_BUTTON = 46;
   static final int AUTO_BUTTON = 48;
   static final int SAVE_BUTTON = 49;
   static final int PREVIEW_BUTTON = 50;
   static final int DISCARD_BUTTON = 53;
   static final List<Material> FILLERS = List.of(
      Material.AIR, Material.GRAY_STAINED_GLASS_PANE, Material.LIGHT_GRAY_STAINED_GLASS_PANE, Material.BLACK_STAINED_GLASS_PANE,
      Material.WHITE_STAINED_GLASS_PANE, Material.ORANGE_STAINED_GLASS_PANE, Material.RED_STAINED_GLASS_PANE, Material.PURPLE_STAINED_GLASS_PANE,
      Material.BLUE_STAINED_GLASS_PANE, Material.CYAN_STAINED_GLASS_PANE, Material.LIME_STAINED_GLASS_PANE, Material.YELLOW_STAINED_GLASS_PANE
   );
   private final LavaRisingPlugin plugin;
   private final Inventory inventory;
   private final String title;
   private Material filler;
   private Material border;
   private final Map<GameModeType, Integer> slots = new EnumMap<>(GameModeType.class);
   private final Map<GameModeType, Boolean> enabled = new EnumMap<>(GameModeType.class);
   private final Map<GameModeType, Material> icons = new EnumMap<>(GameModeType.class);
   private Integer selected;
   private boolean saved;

   public VoteGuiEditor(LavaRisingPlugin plugin) {
      this.plugin = plugin;
      VoteGuiLayout layout = VoteGuiLayout.active();
      this.title = layout.rawTitle();
      this.filler = layout.filler();
      this.border = layout.border();

      for (GameModeType mode : GameModeType.values()) {
         GamemodeSettings settings = plugin.gamemodes().settings(mode);
         this.enabled.put(mode, settings.enabled());
         this.icons.put(mode, settings.icon());
      }

      this.slots.putAll(layout.resolve(List.of(GameModeType.values())));
      this.inventory = Bukkit.createInventory(this, VoteGuiLayout.SIZE, ChatColor.DARK_RED + "Edit Vote Menu");
      this.render();
   }

   public Inventory getInventory() {
      return this.inventory;
   }

   public void open(Player player) {
      player.openInventory(this.inventory);
   }

   private GameModeType modeAt(int slot) {
      for (Map.Entry<GameModeType, Integer> entry : this.slots.entrySet()) {
         if (entry.getValue() == slot) {
            return entry.getKey();
         }
      }

      return null;
   }

   void render() {
      for (int slot = 0; slot < VoteGuiLayout.SIZE; slot++) {
         Material pane = VoteGuiLayout.isBorderSlot(slot) ? this.border : this.filler;
         this.inventory.setItem(slot, pane == Material.AIR ? null : GamemodeVote.pane(pane));
      }

      this.inventory.setItem(VoteGuiLayout.INFO_SLOT, this.button(Material.NETHER_STAR, "" + ChatColor.GOLD + ChatColor.BOLD + "Vote Menu Editor",
         ChatColor.GRAY + "Left-click a mode: pick it up",
         ChatColor.GRAY + "Click a slot: move / swap it there",
         ChatColor.GRAY + "Right-click a mode: enable / disable",
         ChatColor.GRAY + "Shift-click a mode: icon = item in hand",
         ChatColor.GRAY + "Title: /lava gui title <text>"));

      for (Map.Entry<GameModeType, Integer> entry : this.slots.entrySet()) {
         GameModeType mode = entry.getKey();
         GamemodeSettings settings = this.plugin.gamemodes().settings(mode);
         boolean on = this.enabled.get(mode);
         ItemStack item = new ItemStack(this.icons.get(mode));
         ItemMeta meta = item.getItemMeta();
         if (meta != null) {
            meta.setDisplayName(on ? settings.coloredName() : ChatColor.DARK_GRAY + "" + ChatColor.STRIKETHROUGH + settings.displayName());
            meta.setLore(List.of(
               on ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled (hidden from the vote)",
               ChatColor.GRAY + "Slot " + entry.getValue() + "  Icon " + this.icons.get(mode).name(),
               this.selected != null && this.selected.equals(entry.getValue()) ? "" + ChatColor.YELLOW + ChatColor.BOLD + "PICKED UP - click a slot" : ""
            ));
            meta.setEnchantmentGlintOverride(this.selected != null && this.selected.equals(entry.getValue()));
            item.setItemMeta(meta);
         }

         this.inventory.setItem(entry.getValue(), item);
      }

      this.inventory.setItem(FILLER_BUTTON, this.button(this.filler == Material.AIR ? Material.GLASS_PANE : this.filler, ChatColor.AQUA + "Body filler",
         ChatColor.GRAY + "Now: " + ChatColor.WHITE + this.filler.name(), ChatColor.GRAY + "Click to cycle"));
      this.inventory.setItem(BORDER_BUTTON, this.button(this.border == Material.AIR ? Material.GLASS_PANE : this.border, ChatColor.AQUA + "Header/footer rows",
         ChatColor.GRAY + "Now: " + ChatColor.WHITE + this.border.name(), ChatColor.GRAY + "Click to cycle"));
      this.inventory.setItem(AUTO_BUTTON, this.button(Material.COMPASS, ChatColor.YELLOW + "Auto layout", ChatColor.GRAY + "Space enabled modes evenly"));
      this.inventory.setItem(SAVE_BUTTON, this.button(Material.LIME_CONCRETE, "" + ChatColor.GREEN + ChatColor.BOLD + "Save", ChatColor.GRAY + "Apply to the vote menu"));
      this.inventory.setItem(PREVIEW_BUTTON, this.button(Material.SPYGLASS, ChatColor.AQUA + "Preview", ChatColor.GRAY + "See the menu as players will", ChatColor.GRAY + "(unsaved changes included)"));
      this.inventory.setItem(DISCARD_BUTTON, this.button(Material.BARRIER, ChatColor.RED + "Discard", ChatColor.GRAY + "Close without saving"));
   }

   private ItemStack button(Material material, String name, String... lore) {
      ItemStack item = new ItemStack(material);
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         meta.setDisplayName(name);
         meta.setLore(List.of(lore));
         item.setItemMeta(meta);
      }

      return item;
   }

   void click(Player player, int slot, ClickType click) {
      if (this.handle(player, slot, click)) {
         player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6F, 1.4F);
         this.render();
      }
   }

   /** Applies one editor click to the draft; true when the editor should redraw. */
   boolean handle(Player player, int slot, ClickType click) {
      switch (slot) {
         case FILLER_BUTTON -> this.filler = next(this.filler);
         case BORDER_BUTTON -> this.border = next(this.border);
         case AUTO_BUTTON -> this.autoLayout();
         case SAVE_BUTTON -> {
            this.save(player);
            return false;
         }
         case PREVIEW_BUTTON -> {
            List<GameModeType> shown = this.enabledModes();
            new GamemodeVote(this.plugin.gamemodes(), shown, this.draftLayout(), true).open(player);
            player.sendMessage(ChatColor.GRAY + "Preview open. Run /lava gui to come back to the editor (your draft is kept until you save or discard).");
            VoteGuiEditor.Sessions.keep(player, this);
            return false;
         }
         case DISCARD_BUTTON -> {
            VoteGuiEditor.Sessions.drop(player);
            player.closeInventory();
            player.sendMessage(ChatColor.YELLOW + "Vote menu changes discarded.");
            return false;
         }
         default -> {
            if (!VoteGuiLayout.isBodySlot(slot)) {
               return false;
            }

            GameModeType mode = this.modeAt(slot);
            if (mode != null && click.isShiftClick()) {
               ItemStack hand = player.getInventory().getItemInMainHand();
               if (hand.getType().isAir()) {
                  player.sendMessage(ChatColor.RED + "Hold the item you want as the icon in your main hand.");
               } else {
                  this.icons.put(mode, hand.getType());
               }
            } else if (mode != null && click.isRightClick()) {
               if (this.enabled.get(mode) && this.enabledModes().size() <= 1) {
                  player.sendMessage(ChatColor.RED + "At least one gamemode must stay enabled.");
               } else {
                  this.enabled.put(mode, !this.enabled.get(mode));
               }
            } else if (this.selected == null) {
               if (mode != null) {
                  this.selected = slot;
               }
            } else if (this.selected == slot) {
               this.selected = null;
            } else {
               GameModeType moving = this.modeAt(this.selected);
               if (moving != null) {
                  if (mode != null) {
                     this.slots.put(mode, this.selected);
                  }

                  this.slots.put(moving, slot);
               }

               this.selected = null;
            }
         }
      }

      return true;
   }

   static Material next(Material current) {
      int index = FILLERS.indexOf(current);
      return FILLERS.get((index + 1) % FILLERS.size());
   }

   private List<GameModeType> enabledModes() {
      List<GameModeType> result = new ArrayList<>();

      for (GameModeType mode : GameModeType.values()) {
         if (this.enabled.get(mode)) {
            result.add(mode);
         }
      }

      return result;
   }

   private void autoLayout() {
      this.selected = null;
      List<GameModeType> order = new ArrayList<>(this.enabledModes());

      for (GameModeType mode : GameModeType.values()) {
         if (!order.contains(mode)) {
            order.add(mode);
         }
      }

      this.slots.clear();
      List<Integer> auto = VoteGuiLayout.autoSlots(this.enabledModes().size());

      for (int i = 0; i < order.size(); i++) {
         if (i < auto.size()) {
            this.slots.put(order.get(i), auto.get(i));
         }
      }

      // Disabled modes go into free body slots so they stay editable.
      for (GameModeType mode : order) {
         if (!this.slots.containsKey(mode)) {
            for (int slot = VoteGuiLayout.LAST_BODY_SLOT; slot >= VoteGuiLayout.FIRST_BODY_SLOT; slot--) {
               if (this.modeAt(slot) == null) {
                  this.slots.put(mode, slot);
                  break;
               }
            }
         }
      }
   }

   VoteGuiLayout draftLayout() {
      return new VoteGuiLayout(this.title, this.filler, this.border, this.slots);
   }

   private void save(Player player) {
      VoteGuiLayout layout = new VoteGuiLayout(VoteGuiLayout.active().rawTitle(), this.filler, this.border, this.slots);

      try {
         layout.save(new File(this.plugin.getDataFolder(), "vote-gui.yml"));

         for (GameModeType mode : GameModeType.values()) {
            GamemodeSettings settings = this.plugin.gamemodes().settings(mode);
            if (settings.enabled() != this.enabled.get(mode) || settings.icon() != this.icons.get(mode)) {
               File file = new File(this.plugin.getDataFolder(), "gamemodes/" + mode.id() + ".yml");
               YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
               yaml.set("enabled", this.enabled.get(mode));
               yaml.set("icon", this.icons.get(mode).name());
               yaml.save(file);
            }
         }
      } catch (IOException var7) {
         player.sendMessage(ChatColor.RED + "Could not save the vote menu: " + var7.getMessage());
         return;
      }

      VoteGuiLayout.setActive(layout);
      this.plugin.gamemodes().load();
      this.saved = true;
      VoteGuiEditor.Sessions.drop(player);
      player.closeInventory();
      player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6F, 1.6F);
      player.sendMessage(ChatColor.GREEN + "Vote menu saved." + (this.plugin.game().isVoting() ? ChatColor.GRAY + " The vote already open keeps the old look." : ""));
      this.plugin.logGame("Vote menu saved by " + player.getName() + ".");
   }

   boolean isSaved() {
      return this.saved;
   }

   /** Keeps an admin's draft while they look at the preview. */
   static final class Sessions {
      private static final Map<java.util.UUID, VoteGuiEditor> DRAFTS = new java.util.HashMap<>();

      static void keep(Player player, VoteGuiEditor editor) {
         DRAFTS.put(player.getUniqueId(), editor);
      }

      static void drop(Player player) {
         DRAFTS.remove(player.getUniqueId());
      }

      static VoteGuiEditor draftOrNew(Player player, LavaRisingPlugin plugin) {
         VoteGuiEditor draft = DRAFTS.remove(player.getUniqueId());
         return draft != null && !draft.isSaved() ? draft : new VoteGuiEditor(plugin);
      }
   }

   /** Click routing for the editor, and drag protection for the editor and the vote menu. */
   public static final class GuiListener implements Listener {
      private final LavaRisingPlugin plugin;

      public GuiListener(LavaRisingPlugin plugin) {
         this.plugin = plugin;
      }

      @EventHandler
      public void onClick(InventoryClickEvent event) {
         Inventory top = event.getView().getTopInventory();
         if (top.getHolder() instanceof VoteGuiEditor editor) {
            event.setCancelled(true);
            if (event.getClickedInventory() == top && event.getWhoClicked() instanceof Player player) {
               if (!this.plugin.game().isAdmin(player)) {
                  player.closeInventory();
               } else {
                  editor.click(player, event.getSlot(), event.getClick());
               }
            }
         }
      }

      @EventHandler
      public void onDrag(InventoryDragEvent event) {
         InventoryHolder holder = event.getView().getTopInventory().getHolder();
         if (holder instanceof VoteGuiEditor || holder instanceof GamemodeVote) {
            event.setCancelled(true);
         }
      }
   }
}
