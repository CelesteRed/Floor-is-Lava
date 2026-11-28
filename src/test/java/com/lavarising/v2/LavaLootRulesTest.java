package com.lavarising.v2;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.bukkit.Material;

/** Hidden item caps and armor matched to the player's current armor level. */
public final class LavaLootRulesTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static Map<Integer, Integer> spread(int current, boolean early) {
      Random random = new Random(11);
      Map<Integer, Integer> counts = new HashMap<>();
      for (int i = 0; i < 100_000; i++) counts.merge(LuckyLootTable.pickArmorLevel(random, current, early, 45, 45, 10), 1, Integer::sum);
      return counts;
   }

   public static void main(String[] args) {
      check(LuckyLootTable.allowedAmount(1, 0, 1) == 1 && LuckyLootTable.allowedAmount(1, 1, 1) == 0, "Totem cap 1");
      check(LuckyLootTable.allowedAmount(8, 7, 1) == 1 && LuckyLootTable.allowedAmount(8, 8, 1) == 0, "Fire charge cap 8");
      check(LuckyLootTable.allowedAmount(3, 0, 3) == 3, "Swap balls from 0");
      check(LuckyLootTable.allowedAmount(3, 1, 3) == 2, "Swap balls refill 1 -> 3");
      check(LuckyLootTable.allowedAmount(3, 3, 3) == 0, "Swap balls full");
      check(LuckyLootTable.allowedAmount(-1, 50, 1) == 1, "Uncapped item limited");
      System.out.println("PASS: caps: totem/mace/elytra/water 1, fire charges 8, swap balls refill to 3 never over");

      check(LuckyLootTable.armorLevel(Material.IRON_CHESTPLATE) == 4 && LuckyLootTable.armorLevel(Material.GOLDEN_BOOTS) == 2
         && LuckyLootTable.armorLevel(Material.DIAMOND_HELMET) == 5 && LuckyLootTable.armorLevel(Material.IRON_SWORD) == 0, "Armor levels");

      Map<Integer, Integer> iron = spread(4, false);
      check(iron.keySet().equals(java.util.Set.of(4, 2)), "Iron player late should get iron or gold only: " + iron);
      Map<Integer, Integer> ironEarly = spread(4, true);
      check(ironEarly.keySet().equals(java.util.Set.of(4, 3)), "Iron player early should get iron or chainmail: " + ironEarly);
      Map<Integer, Integer> gold = spread(2, false);
      int up = gold.getOrDefault(4, 0);
      check(gold.keySet().equals(java.util.Set.of(2, 4)) && up < 15_000 && up > 5_000, "Gold player late: gold, rare iron upgrade: " + gold);
      Map<Integer, Integer> leather = spread(1, true);
      check(leather.keySet().equals(java.util.Set.of(1, 2)) && leather.get(2) < leather.get(1), "Leather player early: leather, rarer gold: " + leather);
      System.out.println("PASS: armor is the player's level or one below; one level up is rare (iron player late: " + iron + ", gold player: " + gold + ")");

      check(spread(0, true).keySet().equals(java.util.Set.of(1)), "No armor early -> leather");
      check(spread(0, false).keySet().equals(java.util.Set.of(2)), "No armor late -> gold (leather/chainmail gone)");
      check(spread(1, false).keySet().equals(java.util.Set.of(2)), "Leather player late -> gold (no leather after early game)");
      check(spread(5, false).keySet().equals(java.util.Set.of(4, 2)), "Diamond player never gets diamond from the armor tier");
      check(spread(6, true).keySet().equals(java.util.Set.of(4, 3)), "Netherite player: iron or chainmail");
      System.out.println("PASS: no leather/chainmail after early game; diamond only comes from ULTRA");
   }
}
