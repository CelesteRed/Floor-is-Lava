package com.lavarising.v2;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Look and slot layout of the gamemode vote menu (plugins/LavaRising/vote-gui.yml). A 6-row chest: row 0 is the
 * header (info item in the middle), row 5 the footer, and gamemodes sit in rows 1-4. Modes without a saved slot are
 * placed automatically with one empty slot between neighbours and an empty row between rows.
 */
public final class VoteGuiLayout {
   public static final int SIZE = 54;
   public static final int INFO_SLOT = 4;
   public static final int FIRST_BODY_SLOT = 9;
   public static final int LAST_BODY_SLOT = 44;
   public static final String DEFAULT_TITLE = "&8&lVote for a Gamemode";
   private static VoteGuiLayout active = new VoteGuiLayout(DEFAULT_TITLE, Material.AIR, Material.BLACK_STAINED_GLASS_PANE, Map.of());
   private final String title;
   private final Material filler;
   private final Material border;
   private final Map<GameModeType, Integer> slots;

   public VoteGuiLayout(String title, Material filler, Material border, Map<GameModeType, Integer> slots) {
      this.title = title == null || title.isBlank() ? DEFAULT_TITLE : title;
      this.filler = filler == null ? Material.AIR : filler;
      this.border = border == null ? Material.BLACK_STAINED_GLASS_PANE : border;
      EnumMap<GameModeType, Integer> copy = new EnumMap<>(GameModeType.class);
      copy.putAll(slots);
      this.slots = copy;
   }

   public static VoteGuiLayout active() {
      return active;
   }

   public static void setActive(VoteGuiLayout layout) {
      active = layout;
   }

   public String rawTitle() {
      return this.title;
   }

   public String title() {
      return ChatColor.translateAlternateColorCodes('&', this.title);
   }

   public Material filler() {
      return this.filler;
   }

   public Material border() {
      return this.border;
   }

   public Map<GameModeType, Integer> savedSlots() {
      return new EnumMap<>(this.slots);
   }

   public VoteGuiLayout withTitle(String newTitle) {
      return new VoteGuiLayout(newTitle, this.filler, this.border, this.slots);
   }

   public static boolean isBodySlot(int slot) {
      return slot >= FIRST_BODY_SLOT && slot <= LAST_BODY_SLOT;
   }

   public static boolean isBorderSlot(int slot) {
      return slot >= 0 && slot < FIRST_BODY_SLOT || slot > LAST_BODY_SLOT && slot < SIZE;
   }

   /** Spaced auto-layout: one row (row 2) for up to 5 modes, otherwise rows 1 and 3, each row centred with gaps. */
   public static List<Integer> autoSlots(int count) {
      List<Integer> result = new ArrayList<>();
      if (count <= 0) {
         return result;
      }

      int[] rows = count <= 5 ? new int[]{2} : new int[]{1, 3};
      int remaining = count;

      for (int r = 0; r < rows.length && remaining > 0; r++) {
         int inRow = r == rows.length - 1 ? Math.min(5, remaining) : Math.min(5, (count + 1) / 2);
         int startCol = 5 - inRow;

         for (int i = 0; i < inRow; i++) {
            result.add(rows[r] * 9 + startCol + i * 2);
         }

         remaining -= inRow;
      }

      // More modes than the spaced layout holds: fill any free body slot.
      for (int slot = FIRST_BODY_SLOT; slot <= LAST_BODY_SLOT && result.size() < count; slot++) {
         if (!result.contains(slot)) {
            result.add(slot);
         }
      }

      return result;
   }

   /** Final slot for each option: saved slots when valid and free, auto slots for the rest. */
   public Map<GameModeType, Integer> resolve(List<GameModeType> options) {
      LinkedHashMap<GameModeType, Integer> result = new LinkedHashMap<>();
      Set<Integer> used = new HashSet<>();
      List<GameModeType> unplaced = new ArrayList<>();

      for (GameModeType mode : options) {
         Integer slot = this.slots.get(mode);
         if (slot != null && isBodySlot(slot) && used.add(slot)) {
            result.put(mode, slot);
         } else {
            unplaced.add(mode);
         }
      }

      if (!unplaced.isEmpty()) {
         List<Integer> candidates = new ArrayList<>(autoSlots(options.size()));

         for (int slot = FIRST_BODY_SLOT; slot <= LAST_BODY_SLOT; slot++) {
            if (!candidates.contains(slot)) {
               candidates.add(slot);
            }
         }

         for (GameModeType mode : unplaced) {
            for (int slot : candidates) {
               if (used.add(slot)) {
                  result.put(mode, slot);
                  break;
               }
            }
         }
      }

      return result;
   }

   public static VoteGuiLayout load(File file) {
      if (!file.exists()) {
         return new VoteGuiLayout(DEFAULT_TITLE, Material.AIR, Material.BLACK_STAINED_GLASS_PANE, Map.of());
      }

      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
      EnumMap<GameModeType, Integer> slots = new EnumMap<>(GameModeType.class);
      ConfigurationSection section = yaml.getConfigurationSection("slots");
      if (section != null) {
         for (String key : section.getKeys(false)) {
            GameModeType mode = GameModeType.byId(key);
            if (mode != null) {
               slots.put(mode, section.getInt(key));
            }
         }
      }

      return new VoteGuiLayout(
         yaml.getString("title", DEFAULT_TITLE), material(yaml.getString("filler"), Material.AIR), material(yaml.getString("border"), Material.BLACK_STAINED_GLASS_PANE), slots
      );
   }

   public void save(File file) throws IOException {
      YamlConfiguration yaml = new YamlConfiguration();
      yaml.options().setHeader(List.of(
         "Gamemode vote menu. Edit in-game with /lava gui (admins), or here and run /lava reload.",
         "title: menu title (& colour codes). filler: empty body slots (AIR = blank). border: header/footer rows.",
         "slots: <gamemode id>: <slot 9-44>. Modes left out are placed automatically with a gap between them."
      ));
      yaml.set("title", this.title);
      yaml.set("filler", this.filler.name());
      yaml.set("border", this.border.name());

      for (Map.Entry<GameModeType, Integer> entry : this.slots.entrySet()) {
         yaml.set("slots." + entry.getKey().id(), entry.getValue());
      }

      yaml.save(file);
   }

   private static Material material(String raw, Material fallback) {
      Material material = raw == null ? null : Material.matchMaterial(raw);
      return material == null || !material.isItem() && material != Material.AIR ? fallback : material;
   }
}
