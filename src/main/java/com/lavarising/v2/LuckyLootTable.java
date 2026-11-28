package com.lavarising.v2;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

public final class LuckyLootTable {
   private final List<LuckyLootTable.Tier> tiers = new ArrayList<>();
   private int totalWeight;
   /** Solid, non-falling blocks you can actually build up with. Rolled instead of "*" junk most of the time. */
   private final List<Material> buildable = new ArrayList<>();
   /** The block a player is on a streak with: each drop has sameBlockChance % to repeat it, otherwise the streak ends. */
   private final Map<UUID, LuckyLootTable.Streak> streaks = new HashMap<>();
   private final Map<Material, LuckyLootTable.ItemRule> rules = new EnumMap<>(Material.class);
   private final int buildableChance;
   private final int sameBlockChance;
   private final int earlyUntilLavaY;
   private final int earlyBlockPercent;
   /** Tier keys (rarities.<key>) that cannot drop until the lava reaches lockUntilLavaY. */
   private final Set<String> lockedTiers = new HashSet<>();
   private final int lockUntilLavaY;
   /** Pity: drops since the player last got pityResetTier; past pityAfterDrops, pitySteps (tier key -> %/drop) kick in. */
   private final Map<UUID, Integer> sinceReset = new HashMap<>();
   private final Map<String, Double> pitySteps = new HashMap<>();
   private final String pityResetTier;
   private final int pityAfterDrops;
   private final int totemBlocksAbove;
   private final int appleSeconds;
   private LuckyLootTable.Tier blockTier;

   /** Snowballs per Swap Snowball drop (swapSnowball.amount); read before the rarities are built. */
   private int swapSnowballAmount = 3;
   /** Hidden caps: most of an item a player may hold; a drop that would pass it is re-rolled (or topped up to the cap). */
   private final Map<String, Integer> caps = new HashMap<>();
   /** Tier whose items list holds MATCHED_ARMOR: armor at the player's own level, one below, or (rarely) one above. */
   private LuckyLootTable.Tier armorTier;
   private int armorSameWeight = 45;
   private int armorBelowWeight = 45;
   private int armorUpWeight = 10;
   private int starterArmorUntilLavaY = 60;

   public LuckyLootTable(FileConfiguration config) {
      this.swapSnowballAmount = Math.max(1, Math.min(16, config.getInt("swapSnowball.amount", 3)));
      this.armorSameWeight = Math.max(0, config.getInt("armorMatch.sameWeight", 45));
      this.armorBelowWeight = Math.max(0, config.getInt("armorMatch.belowWeight", 45));
      this.armorUpWeight = Math.max(0, config.getInt("armorMatch.upgradeWeight", 10));
      this.starterArmorUntilLavaY = config.getInt("armorMatch.leatherChainmailUntilLavaY", 60);
      ConfigurationSection capSection = config.getConfigurationSection("itemCaps");
      if (capSection == null) {
         this.caps.putAll(Map.of("TOTEM_OF_UNDYING", 1, "MACE", 1, "ELYTRA", 1, "SWAP_SNOWBALL", 3, "FIRE_CHARGE", 8, "WATER_BUCKET", 1));
      } else {
         for (String key : capSection.getKeys(false)) {
            this.caps.put(key.trim().toUpperCase(Locale.ROOT), Math.max(0, capSection.getInt(key)));
         }
      }
      Set<Material> excluded = this.parseMaterialSet(config.getStringList("excludeBlocks"));
      ConfigurationSection rarities = config.getConfigurationSection("rarities");
      if (rarities != null) {
         for (String key : rarities.getKeys(false)) {
            ConfigurationSection section = rarities.getConfigurationSection(key);
            if (section != null) {
               String label = section.getString("label", this.capitalize(key));
               ChatColor color = this.parseColor(section.getString("color", "WHITE"));
               int weight = Math.max(0, section.getInt("weight", 1));
               List<String> raw = section.getStringList("items");
               List<Supplier<ItemStack>> items2 = this.buildItems(raw, excluded);
               if (weight > 0 && !items2.isEmpty()) {
                  Integer until = section.contains("availableUntilLavaY") ? section.getInt("availableUntilLavaY") : null;
                  LuckyLootTable.Tier tier = new LuckyLootTable.Tier(key, label, color, weight, items2, this.containsAllBlocks(raw), until);
                  this.tiers.add(tier);
                  this.totalWeight += weight;
                  if (tier.allBlocks() && this.blockTier == null) {
                     this.blockTier = tier;
                  }

                  if (this.armorTier == null && raw.stream().anyMatch(t -> t != null && t.trim().equalsIgnoreCase("MATCHED_ARMOR"))) {
                     this.armorTier = tier;
                  }
               }
            }
         }
      }

      List<Supplier<ItemStack>> items;
      if (this.tiers.isEmpty() && !(items = this.buildItems(config.getStringList("luckyItems"), excluded)).isEmpty()) {
         List<String> raw = config.getStringList("luckyItems");
         this.tiers.add(new LuckyLootTable.Tier("common", "Common", ChatColor.WHITE, 1, items, this.containsAllBlocks(raw), null));
         this.totalWeight = 1;
         if (this.tiers.get(0).allBlocks()) {
            this.blockTier = this.tiers.get(0);
         }
      }

      this.buildableChance = clampPercent(config.getInt("buildBlocks.buildableChance", 85));
      this.sameBlockChance = clampPercent(config.getInt("buildBlocks.sameBlockChance", 20));
      this.earlyUntilLavaY = config.getInt("buildBlocks.earlyUntilLavaY", 0);
      this.earlyBlockPercent = clampPercent(config.getInt("buildBlocks.earlyBlockPercent", 5));
      this.lockUntilLavaY = config.getInt("tierLock.untilLavaY", 0);
      List<String> locked = config.contains("tierLock.tiers") ? config.getStringList("tierLock.tiers") : List.of("ultra-rare");
      for (String key : locked) {
         this.lockedTiers.add(key.trim().toLowerCase(Locale.ROOT));
      }

      this.pityResetTier = config.getString("pity.resetTier", "ultra-rare").trim();
      this.pityAfterDrops = Math.max(0, config.getInt("pity.afterDrops", 32));
      ConfigurationSection steps = config.getConfigurationSection("pity.stepPercent");
      if (steps == null) {
         this.pitySteps.put("ultra-rare", 2.0);
         this.pitySteps.put("legendary", 1.0);
         this.pitySteps.put("rare", 1.0);
      } else {
         for (String key : steps.getKeys(false)) {
            this.pitySteps.put(key.trim().toLowerCase(Locale.ROOT), Math.max(0.0, steps.getDouble(key)));
         }
      }

      this.totemBlocksAbove = Math.max(1, config.getInt("totem.blocksAboveLava", 10));
      this.appleSeconds = Math.max(1, config.getInt("enchantedApple.maxEffectSeconds", 60));

      for (Material material : Material.values()) {
         if (isBuildable(material) && !excluded.contains(material) && !this.isUnobtainable(material)) {
            this.buildable.add(material);
         }
      }

      this.loadRules(config.getConfigurationSection("itemRules"));
   }

   public boolean isEmpty() {
      return this.tiers.isEmpty() || this.totalWeight <= 0;
   }

   public ItemStack roll(Random random) {
      LuckyLootTable.Tier tier = this.pickTier(random);
      ItemStack item = tier.items().get(random.nextInt(tier.items().size())).get();
      this.tagRarity(item, tier);
      return item;
   }

   /**
    * One lucky drop for a player: always a single item, plus any bonus item from its rule (bow -> arrow, elytra -> rocket).
    * After a player gets a building block, each later drop has sameBlockChance % to be that block again; the first
    * miss ends the streak and that drop is guaranteed to be a different item. Tier odds come from
    * {@link #effectiveChances}: early-game block and locked-tier rules, plus the player's pity boost.
    */
   public List<ItemStack> rollFor(Random random, UUID playerId, int lavaY) {
      return this.rollFor(random, playerId, lavaY, LuckyLootTable.Holdings.NONE);
   }

   /** What a player currently holds, for the hidden caps and armor matching. */
   public interface Holdings {
      Holdings NONE = new Holdings() {
         public int count(Material material) {
            return 0;
         }

         public int swapSnowballs() {
            return 0;
         }

         public int armorLevel() {
            return 0;
         }
      };

      int count(Material material);

      int swapSnowballs();

      /** Best armor held or worn: 0 none, 1 leather, 2 gold, 3 chainmail, 4 iron, 5 diamond, 6 netherite. */
      int armorLevel();
   }

   public List<ItemStack> rollFor(Random random, UUID playerId, int lavaY, LuckyLootTable.Holdings holdings) {
      boolean earlyBlocks = lavaY < this.earlyUntilLavaY;
      boolean locked = lavaY < this.lockUntilLavaY;
      LuckyLootTable.Tier tier = null;
      ItemStack item = null;
      boolean streaked = false;

      // Re-roll anything the player is capped on (and armor that doesn't fit their level); give up quietly after 12 tries.
      for (int attempt = 0; attempt < 12 && item == null; attempt++) {
         LuckyLootTable.Streak streak = this.streaks.get(playerId);
         Material avoid = streak == null ? null : streak.material();
         streaked = streak != null && random.nextInt(100) < this.sameBlockChance;
         ItemStack candidate;
         if (streaked) {
            candidate = new ItemStack(streak.material());
            tier = streak.tier();
         } else {
            this.streaks.remove(playerId);
            tier = this.pickTier(random, this.chancesFor(playerId, earlyBlocks, locked, lavaY));
            candidate = tier == this.armorTier ? this.matchedArmor(random, holdings.armorLevel(), lavaY) : this.freshItem(random, tier, avoid);
         }

         if (candidate == null) {
            continue;
         }

         boolean swap = isSwapSnowball(candidate);
         String capKey = swap ? "SWAP_SNOWBALL" : candidate.getType().name();
         int held = swap ? holdings.swapSnowballs() : holdings.count(candidate.getType());
         int allowed = allowedAmount(this.caps.getOrDefault(capKey, -1), held, swap ? candidate.getAmount() : 1);
         if (allowed > 0) {
            candidate.setAmount(allowed);
            item = candidate;
         } else if (streaked) {
            this.streaks.remove(playerId);
         }
      }

      if (item == null) {
         return new ArrayList<>();
      }

      this.tagRarity(item, tier);
      if (!streaked && isBuildable(item.getType())) {
         this.streaks.put(playerId, new LuckyLootTable.Streak(item.getType(), tier));
      }

      // Pity only counts drops where the reset tier could actually drop.
      if (tier.key().equalsIgnoreCase(this.pityResetTier)) {
         this.sinceReset.remove(playerId);
      } else if (!locked || !this.lockedTiers.contains(this.pityResetTier.toLowerCase(Locale.ROOT))) {
         this.sinceReset.merge(playerId, 1, Integer::sum);
      }

      List<ItemStack> result = new ArrayList<>();
      result.add(item);
      LuckyLootTable.ItemRule rule = this.rules.get(item.getType());
      if (rule != null) {
         this.applyDurability(item, rule);
         if (rule.bonus() != null && random.nextInt(100) < rule.bonusChance()) {
            result.add(this.buildBonus(rule.bonus(), rule.bonusAmount()));
         }
      }

      return result;
   }

   /** How many of an offered stack may be given under a cap (cap < 0 = no cap): tops up to the cap, never over. */
   static int allowedAmount(int cap, int held, int offered) {
      return cap < 0 ? offered : Math.max(0, Math.min(offered, cap - held));
   }

   private static final String[] ARMOR_PREFIX = {null, "LEATHER", "GOLDEN", "CHAINMAIL", "IRON", "DIAMOND", "NETHERITE"};
   private static final String[] ARMOR_SLOTS = {"_HELMET", "_CHESTPLATE", "_LEGGINGS", "_BOOTS"};

   static int armorLevel(Material material) {
      String name = material.name();
      if (!(name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS"))) {
         return 0;
      }

      for (int level = ARMOR_PREFIX.length - 1; level >= 1; level--) {
         if (name.startsWith(ARMOR_PREFIX[level] + "_")) {
            return level;
         }
      }

      return 0;
   }

   private ItemStack matchedArmor(Random random, int current, int lavaY) {
      boolean early = lavaY < this.starterArmorUntilLavaY;
      int level = pickArmorLevel(random, current, early, this.armorSameWeight, this.armorBelowWeight, this.armorUpWeight);
      return level <= 0 ? null : new ItemStack(Material.valueOf(ARMOR_PREFIX[level] + ARMOR_SLOTS[random.nextInt(ARMOR_SLOTS.length)]));
   }

   /**
    * Armor level for a MATCHED_ARMOR drop. The ladder is leather(1) < gold(2) < chainmail(3) < iron(4); leather and
    * chainmail only in the early game. On the available ladder: same level as the player's best armor (or the closest
    * below it), one step below, or (rarely) one step up. Diamond never comes from here: it is an ULTRA item. 0 = none.
    */
   static int pickArmorLevel(Random random, int current, boolean early, int sameWeight, int belowWeight, int upWeight) {
      List<Integer> ladder = new ArrayList<>();

      for (int level = 1; level <= 4; level++) {
         if (early || level != 1 && level != 3) {
            ladder.add(level);
         }
      }

      int idx = -1;

      for (int i = 0; i < ladder.size(); i++) {
         if (ladder.get(i) <= current) {
            idx = i;
         }
      }

      int[] levels = {idx >= 0 ? ladder.get(idx) : 0, idx >= 1 ? ladder.get(idx - 1) : 0, idx + 1 < ladder.size() ? ladder.get(idx + 1) : 0};
      // At the bottom of the ladder there is no "one below": its share goes to the same level, so upgrades stay rare.
      int[] weights = {levels[0] > 0 ? sameWeight + (levels[1] > 0 ? 0 : belowWeight) : 0, levels[1] > 0 ? belowWeight : 0, levels[2] > 0 ? upWeight : 0};
      int total = weights[0] + weights[1] + weights[2];
      if (total <= 0) {
         return levels[2] > 0 ? levels[2] : levels[0];
      }

      int roll = random.nextInt(total);

      for (int i = 0; i < 3; i++) {
         if (roll < weights[i]) {
            return levels[i];
         }

         roll -= weights[i];
      }

      return levels[0];
   }

   /** Drops past the pity threshold: 0 = no boost; 1 on the first boosted drop, +1 each drop until the reset tier drops. */
   public int pityLevel(UUID playerId) {
      return pityLevel(this.sinceReset.getOrDefault(playerId, 0), this.pityAfterDrops);
   }

   static int pityLevel(int dropsSinceReset, int afterDrops) {
      return afterDrops <= 0 ? 0 : Math.max(0, dropsSinceReset - afterDrops + 1);
   }

   private double[] chancesFor(UUID playerId, boolean earlyBlocks, boolean locked, int lavaY) {
      int size = this.tiers.size();
      int[] weights = new int[size];
      boolean[] isBlock = new boolean[size];
      boolean[] isLocked = new boolean[size];
      double[] steps = new double[size];

      for (int i = 0; i < size; i++) {
         LuckyLootTable.Tier tier = this.tiers.get(i);
         weights[i] = tier.weight();
         isBlock[i] = tier == this.blockTier;
         isLocked[i] = locked && this.lockedTiers.contains(tier.key().toLowerCase(Locale.ROOT)) || !tierOpen(tier.availableUntilLavaY(), lavaY);
         steps[i] = this.pitySteps.getOrDefault(tier.key().toLowerCase(Locale.ROOT), 0.0);
      }

      return effectiveChances(weights, isBlock, isLocked, earlyBlocks, this.earlyBlockPercent, steps, this.pityLevel(playerId));
   }

   /**
    * Pure tier odds (no Bukkit calls, so it can be tested offline); returns probabilities summing to 1.
    * 1. Locked tiers get weight 0. While earlyBlocks, the block tier keeps only earlyBlockPercent % of its chance and the
    *    other tiers share the difference.
    * 2. Pity: each boosted tier gains pityLevel * step percentage points; unboosted tiers shrink to make room.
    *    If the boosted tiers would pass 100 %, they share it in proportion.
    */
   static double[] effectiveChances(
      int[] weights, boolean[] isBlock, boolean[] locked, boolean earlyBlocks, int earlyBlockPercent, double[] stepPercent, int pityLevel
   ) {
      int size = weights.length;
      double[] p = new double[size];
      double total = 0.0;

      for (int i = 0; i < size; i++) {
         p[i] = locked[i] ? 0.0 : weights[i];
         total += p[i];
      }

      if (total <= 0.0) {
         // Everything is locked out; fall back to the unlocked base weights so a drop still happens.
         for (int i = 0; i < size; i++) {
            p[i] = weights[i];
            total += weights[i];
         }
      }

      for (int i = 0; i < size; i++) {
         p[i] /= total;
      }

      if (earlyBlocks) {
         double blockBefore = 0.0;

         for (int i = 0; i < size; i++) {
            if (isBlock[i]) {
               blockBefore += p[i];
            }
         }

         double rest = 1.0 - blockBefore;
         if (blockBefore > 0.0 && rest > 0.0) {
            double blockAfter = blockBefore * earlyBlockPercent / 100.0;

            for (int i = 0; i < size; i++) {
               p[i] = isBlock[i] ? p[i] * earlyBlockPercent / 100.0 : p[i] * (1.0 - blockAfter) / rest;
            }
         }
      }

      if (pityLevel > 0) {
         double boosted = 0.0;
         double others = 0.0;

         for (int i = 0; i < size; i++) {
            if (stepPercent[i] > 0.0 && p[i] > 0.0) {
               p[i] += pityLevel * stepPercent[i] / 100.0;
               boosted += p[i];
            } else {
               others += p[i];
            }
         }

         for (int i = 0; i < size; i++) {
            boolean isBoosted = stepPercent[i] > 0.0 && p[i] > 0.0 && boosted > 0.0;
            if (boosted >= 1.0 || others <= 0.0) {
               p[i] = isBoosted ? p[i] / boosted : 0.0;
            } else if (!isBoosted) {
               p[i] = p[i] * (1.0 - boosted) / others;
            }
         }
      }

      return p;
   }

   private ItemStack freshItem(Random random, LuckyLootTable.Tier tier, Material avoid) {
      ItemStack item = null;

      // A streak that just ended must hand out something different; a few re-rolls make a repeat practically impossible.
      for (int attempt = 0; attempt < 8 && (item == null || item.getType() == avoid); attempt++) {
         if (tier == this.blockTier && !this.buildable.isEmpty() && random.nextInt(100) < this.buildableChance) {
            item = new ItemStack(this.buildable.get(random.nextInt(this.buildable.size())));
         } else {
            item = tier.items().get(random.nextInt(tier.items().size())).get();
         }
      }

      return item;
   }

   private LuckyLootTable.Tier pickTier(Random random, double[] chances) {
      double roll = random.nextDouble();
      double cumulative = 0.0;

      for (int i = 0; i < chances.length; i++) {
         cumulative += chances[i];
         if (chances[i] > 0.0 && roll < cumulative) {
            return this.tiers.get(i);
         }
      }

      for (int i = chances.length - 1; i >= 0; i--) {
         if (chances[i] > 0.0) {
            return this.tiers.get(i);
         }
      }

      return this.tiers.get(this.tiers.size() - 1);
   }

   static boolean isBuildable(Material material) {
      if (material.isBlock() && material.isItem() && !material.isLegacy() && material.isSolid() && !material.hasGravity()) {
         String name = material.name();
         if (name.startsWith("INFESTED_") || name.endsWith("_SHULKER_BOX") || name.equals("SHULKER_BOX")) {
            return false;
         } else {
            return material.isOccluding() || name.endsWith("GLASS");
         }
      } else {
         return false;
      }
   }

   private void loadRules(ConfigurationSection section) {
      if (section == null) {
         this.rules.put(Material.BOW, new LuckyLootTable.ItemRule(1, -1, Material.ARROW, 80, 1));
         this.rules.put(Material.ELYTRA, new LuckyLootTable.ItemRule(-1, 10, Material.FIREWORK_ROCKET, 100, 1));
      } else {
         for (String key : section.getKeys(false)) {
            Material material = Material.matchMaterial(key);
            ConfigurationSection rule = section.getConfigurationSection(key);
            if (material != null && rule != null) {
               Material bonus = rule.contains("bonusItem") ? Material.matchMaterial(rule.getString("bonusItem", "")) : null;
               this.rules
                  .put(
                     material,
                     new LuckyLootTable.ItemRule(
                        rule.getInt("durability", -1),
                        rule.getInt("durabilityPercent", -1),
                        bonus != null && bonus.isItem() ? bonus : null,
                        clampPercent(rule.getInt("bonusChance", 100)),
                        Math.max(1, rule.getInt("bonusAmount", 1))
                     )
                  );
            }
         }
      }
   }

   private void applyDurability(ItemStack item, LuckyLootTable.ItemRule rule) {
      int max = item.getType().getMaxDurability();
      if (max > 0 && (rule.durability() > 0 || rule.durabilityPercent() > 0) && item.getItemMeta() instanceof Damageable damageable) {
         int remaining = rule.durability() > 0 ? rule.durability() : (int)Math.round(max * rule.durabilityPercent() / 100.0);
         remaining = Math.max(1, Math.min(max, remaining));
         damageable.setDamage(max - remaining);
         item.setItemMeta(damageable);
      }
   }

   private ItemStack buildBonus(Material material, int amount) {
      ItemStack bonus = new ItemStack(material, amount);
      if (material == Material.FIREWORK_ROCKET && bonus.getItemMeta() instanceof FireworkMeta firework) {
         firework.setPower(1);
         bonus.setItemMeta(firework);
      }

      return bonus;
   }

   private LuckyLootTable.Tier pickTier(Random random) {
      int roll = random.nextInt(this.totalWeight);
      int cumulative = 0;

      for (LuckyLootTable.Tier tier : this.tiers) {
         if (roll < (cumulative += tier.weight())) {
            return tier;
         }
      }

      return this.tiers.get(this.tiers.size() - 1);
   }

   private void tagRarity(ItemStack item, LuckyLootTable.Tier tier) {
      ItemMeta meta = item.getItemMeta();
      if (meta != null) {
         meta.setDisplayName(tier.color() + (isSwapSnowball(item) ? "Swap Snowball" : item.getType() == Material.SPLASH_POTION ? this.potionName(item) : this.readableName(item.getType())));
         ArrayList<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
         lore.add("" + tier.color() + ChatColor.BOLD + tier.label().toUpperCase(Locale.ROOT));
         lore.addAll(isSwapSnowball(item) ? List.of(ChatColor.GRAY + "Hit a player to swap places with them.") : this.usageHint(item.getType()));
         meta.setLore(lore);
         item.setItemMeta(meta);
      }
   }

   /** A stack of Swap Snowballs: snowballs tagged so LuckyFeatures swaps thrower and target on a player hit. */
   static ItemStack swapSnowballs(int amount) {
      ItemStack stack = new ItemStack(Material.SNOWBALL, Math.max(1, Math.min(16, amount)));
      ItemMeta meta = stack.getItemMeta();
      if (meta != null) {
         meta.getPersistentDataContainer().set(LuckyFeatures.SWAP_SNOWBALL, PersistentDataType.BYTE, (byte)1);
         meta.setEnchantmentGlintOverride(true);
         stack.setItemMeta(meta);
      }

      return stack;
   }

   static boolean isSwapSnowball(ItemStack item) {
      if (item != null && item.getType() == Material.SNOWBALL && item.hasItemMeta()) {
         ItemMeta meta = item.getItemMeta();
         return meta != null && meta.getPersistentDataContainer().has(LuckyFeatures.SWAP_SNOWBALL, PersistentDataType.BYTE);
      } else {
         return false;
      }
   }

   private List<String> usageHint(Material material) {
      if (material == Material.FIRE_CHARGE) {
         return List.of(ChatColor.GRAY + "Right-click to launch it.");
      } else if (material == Material.ENDER_PEARL) {
         return List.of(ChatColor.GRAY + "Throw it and ride it.");
      } else if (material == Material.TOTEM_OF_UNDYING) {
         return List.of(ChatColor.GRAY + "Saves you and lifts you " + this.totemBlocksAbove + " blocks above the lava", ChatColor.GRAY + "(no fire resistance).");
      } else if (material == Material.ENCHANTED_GOLDEN_APPLE) {
         return List.of(ChatColor.GRAY + "Immunity effects last " + this.appleSeconds + " seconds.");
      } else {
         return material.name().endsWith("_SPAWN_EGG")
            ? List.of(ChatColor.GRAY + "Right-click a block to spawn it.", ChatColor.GRAY + "Right-click the air to launch it.")
            : List.of();
      }
   }

   private boolean containsAllBlocks(List<String> raw) {
      for (String entry : raw) {
         if (entry != null && (entry.trim().equals("*") || entry.trim().equalsIgnoreCase("ALL_BLOCKS"))) {
            return true;
         }
      }

      return false;
   }

   private static int clampPercent(int value) {
      return Math.max(0, Math.min(100, value));
   }

   private List<Supplier<ItemStack>> buildItems(List<String> raw, Set<Material> excluded) {
      ArrayList<Supplier<ItemStack>> result = new ArrayList<>();

      for (String entry : raw) {
         if (entry != null && !entry.trim().isEmpty()) {
            String token = entry.trim();
            if (token.equals("*") || token.equalsIgnoreCase("ALL_BLOCKS")) {
               for (Material material : Material.values()) {
                  if (material.isBlock() && material.isItem() && !material.isLegacy() && !excluded.contains(material) && !this.isUnobtainable(material)) {
                     ItemStack stack = new ItemStack(material);
                     result.add(() -> stack.clone());
                  }
               }
            } else if (token.equalsIgnoreCase("MATCHED_ARMOR")) {
               result.add(() -> new ItemStack(Material.LEATHER_CHESTPLATE));
            } else if (token.equalsIgnoreCase("SWAP_SNOWBALL")) {
               result.add(() -> swapSnowballs(this.swapSnowballAmount));
            } else if (token.toLowerCase(Locale.ROOT).startsWith("splash:")) {
               String[] parts = token.substring("splash:".length()).split(":");
               PotionType type = this.parsePotionType(parts[0]);
               if (type != null) {
                  result.add(() -> this.buildSplashPotion(type));
               } else {
                  // No vanilla potion (e.g. LEVITATION): a splash potion carrying that effect; optional ":seconds".
                  PotionEffectType effect = PotionEffectType.getByKey(org.bukkit.NamespacedKey.minecraft(parts[0].trim().toLowerCase(Locale.ROOT)));
                  int seconds = parts.length > 1 ? parseIntOr(parts[1], 8) : 8;
                  if (effect != null) {
                     result.add(() -> this.buildEffectSplash(effect, seconds));
                  }
               }
            } else {
               Material materialx = Material.matchMaterial(token);
               if (materialx != null && materialx.isItem() && !materialx.isLegacy()) {
                  ItemStack stack = new ItemStack(materialx);
                  result.add(() -> stack.clone());
               }
            }
         }
      }

      return result;
   }

   private boolean isUnobtainable(Material material) {
      switch (material) {
         case BEDROCK:
         case BARRIER:
         case COMMAND_BLOCK:
         case CHAIN_COMMAND_BLOCK:
         case REPEATING_COMMAND_BLOCK:
         case STRUCTURE_BLOCK:
         case STRUCTURE_VOID:
         case JIGSAW:
         case LIGHT:
         case SPAWNER:
         case END_PORTAL_FRAME:
         case END_GATEWAY:
         case NETHER_PORTAL:
         case END_PORTAL:
         case ENDER_CHEST:
         case BLACK_SHULKER_BOX:
         case BLUE_SHULKER_BOX:
         case BROWN_SHULKER_BOX:
         case CYAN_SHULKER_BOX:
         case GRAY_SHULKER_BOX:
         case GREEN_SHULKER_BOX:
         case LIGHT_BLUE_SHULKER_BOX:
         case LIGHT_GRAY_SHULKER_BOX:
         case LIME_SHULKER_BOX:
         case MAGENTA_SHULKER_BOX:
         case ORANGE_SHULKER_BOX:
         case PINK_SHULKER_BOX:
         case PURPLE_SHULKER_BOX:
         case RED_SHULKER_BOX:
         case WHITE_SHULKER_BOX:
         case YELLOW_SHULKER_BOX:
         case ENDER_DRAGON_SPAWN_EGG:
         case WITHER_SPAWN_EGG:
         case WARDEN_SPAWN_EGG:
            return true;
         default:
            return false;
      }
   }

   private ItemStack buildSplashPotion(PotionType type) {
      ItemStack potion = new ItemStack(Material.SPLASH_POTION);
      if (potion.getItemMeta() instanceof PotionMeta potionMeta) {
         potionMeta.setBasePotionType(type);
         potion.setItemMeta(potionMeta);
      }

      return potion;
   }

   private ItemStack buildEffectSplash(PotionEffectType effect, int seconds) {
      ItemStack potion = new ItemStack(Material.SPLASH_POTION);
      if (potion.getItemMeta() instanceof PotionMeta potionMeta) {
         potionMeta.addCustomEffect(new PotionEffect(effect, Math.max(1, seconds) * 20, 0), true);
         potionMeta.setColor(effect.getColor());
         potion.setItemMeta(potionMeta);
      }

      return potion;
   }

   private static int parseIntOr(String raw, int fallback) {
      try {
         return Integer.parseInt(raw.trim());
      } catch (NumberFormatException var3) {
         return fallback;
      }
   }

   /** "Splash Potion of Levitation" etc. from the potion's base type or first custom effect. */
   private String potionName(ItemStack item) {
      if (item.getItemMeta() instanceof PotionMeta meta) {
         String effect = null;
         if (!meta.getCustomEffects().isEmpty()) {
            effect = meta.getCustomEffects().get(0).getType().getKey().getKey();
         } else if (meta.getBasePotionType() != null) {
            effect = meta.getBasePotionType().name();
         }

         if (effect != null) {
            return this.capitalize(item.getType().name()) + " of " + this.capitalize(effect);
         }
      }

      return this.capitalize(item.getType().name());
   }

   private PotionType parsePotionType(String name) {
      try {
         return PotionType.valueOf(name.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException var3) {
         return null;
      }
   }

   private Set<Material> parseMaterialSet(List<String> names) {
      HashSet<Material> result = new HashSet<>();

      for (String name : names) {
         Material material;
         if (name != null && (material = Material.matchMaterial(name.trim())) != null) {
            result.add(material);
         }
      }

      return result;
   }

   private ChatColor parseColor(String raw) {
      try {
         return ChatColor.valueOf(raw.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException var3) {
         return ChatColor.WHITE;
      }
   }

   private String readableName(Material material) {
      return material == Material.FIRE_CHARGE ? "Fireball" : this.capitalize(material.name());
   }

   private String capitalize(String enumName) {
      StringBuilder sb = new StringBuilder();

      for (String part : enumName.toLowerCase(Locale.ROOT).split("_")) {
         if (!part.isEmpty()) {
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
         }
      }

      return sb.toString().trim();
   }

   private record Streak(Material material, LuckyLootTable.Tier tier) {
   }

   private record ItemRule(int durability, int durabilityPercent, Material bonus, int bonusChance, int bonusAmount) {
   }

   /** A tier with rarities.<key>.availableUntilLavaY stops dropping once the lava reaches that Y (e.g. leather/chainmail armor). */
   static boolean tierOpen(Integer availableUntilLavaY, int lavaY) {
      return availableUntilLavaY == null || lavaY < availableUntilLavaY;
   }

   private record Tier(String key, String label, ChatColor color, int weight, List<Supplier<ItemStack>> items, boolean allBlocks, Integer availableUntilLavaY) {
   }
}
