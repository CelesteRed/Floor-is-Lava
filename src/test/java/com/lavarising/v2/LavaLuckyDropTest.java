package com.lavarising.v2;

/** Lucky tier odds with the live weights (common 75 = blocks, rare 22, legendary 3, ultra 1). */
public final class LavaLuckyDropTest {
   private static final int[] WEIGHTS = {75, 22, 3, 1};
   private static final boolean[] BLOCK = {true, false, false, false};
   private static final boolean[] ULTRA_LOCKED = {false, false, false, true};
   private static final boolean[] NONE_LOCKED = {false, false, false, false};
   private static final double[] STEPS = {0, 1, 1, 2};
   private static final int COMMON = 0;
   private static final int RARE = 1;
   private static final int LEGENDARY = 2;
   private static final int ULTRA = 3;

   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static double sum(double[] p) {
      double s = 0;
      for (double v : p) s += v;
      return s;
   }

   private static String pct(double v) {
      return String.format("%.1f%%", v * 100);
   }

   public static void main(String[] args) {
      double[] early = LuckyLootTable.effectiveChances(WEIGHTS, BLOCK, ULTRA_LOCKED, true, 5, STEPS, 0);
      check(early[ULTRA] == 0.0, "ULTRA can drop before lava Y=0: " + early[ULTRA]);
      check(Math.abs(sum(early) - 1) < 1e-9, "Early odds do not sum to 1");
      check(Math.abs(early[COMMON] - 0.75 * 0.05) < 1e-9, "Blocks before Y=0 should be 5% of their normal 75%: " + early[COMMON]);
      System.out.println("PASS: before lava Y=0: ULTRA " + pct(early[ULTRA]) + ", blocks " + pct(early[COMMON]) + ", rare " + pct(early[RARE]) + ", legendary " + pct(early[LEGENDARY]));

      double[] late = LuckyLootTable.effectiveChances(WEIGHTS, BLOCK, NONE_LOCKED, false, 5, STEPS, 0);
      check(Math.abs(late[ULTRA] - 1 / 101.0) < 1e-9 && Math.abs(late[COMMON] - 75 / 101.0) < 1e-9, "Base odds changed after Y=0");
      System.out.println("PASS: after lava Y=0 (no pity): ULTRA " + pct(late[ULTRA]) + ", blocks " + pct(late[COMMON]));

      check(LuckyLootTable.pityLevel(31, 32) == 0, "Pity active after 31 drops");
      check(LuckyLootTable.pityLevel(32, 32) == 1, "Pity not active after 32 drops");
      check(LuckyLootTable.pityLevel(40, 32) == 9, "Pity level does not climb per drop");
      check(LuckyLootTable.pityLevel(0, 32) == 0, "Pity active after reset");
      System.out.println("PASS: pity starts after 32 drops without ULTRA, climbs by 1 per drop, 0 after a reset");

      double previousUltra = late[ULTRA];
      double previousRare = late[RARE];
      double previousCommon = late[COMMON];
      StringBuilder ramp = new StringBuilder();
      for (int level = 1; level <= 40; level++) {
         double[] p = LuckyLootTable.effectiveChances(WEIGHTS, BLOCK, NONE_LOCKED, false, 5, STEPS, level);
         check(Math.abs(sum(p) - 1) < 1e-9, "Pity odds do not sum to 1 at level " + level);
         check(p[ULTRA] > previousUltra, "ULTRA chance did not increase at pity level " + level);
         // Rare climbs while common still has share to give up; after that ULTRA keeps climbing at rare's expense.
         check(previousCommon <= 0 || p[RARE] > previousRare, "Rare chance did not increase at pity level " + level);
         previousCommon = p[COMMON];
         previousUltra = p[ULTRA];
         previousRare = p[RARE];
         if (level == 1 || level == 5 || level == 10 || level == 20 || level == 40) ramp.append(" | drop ").append(32 + level).append(": ULTRA ").append(pct(p[ULTRA])).append(" rare ").append(pct(p[RARE]));
      }
      System.out.println("PASS: ULTRA chance climbs every pity drop:" + ramp);

      double[] lockedPity = LuckyLootTable.effectiveChances(WEIGHTS, BLOCK, ULTRA_LOCKED, true, 5, STEPS, 10);
      check(lockedPity[ULTRA] == 0.0, "Pity unlocked ULTRA before Y=0");
      System.out.println("PASS: pity never unlocks ULTRA before lava Y=0");

      // Expected drops until an ULTRA once pity starts, from the per-drop chances.
      double stillWaiting = 1.0;
      double expected = 0.0;
      for (int level = 1; level <= 200; level++) {
         double p = LuckyLootTable.effectiveChances(WEIGHTS, BLOCK, NONE_LOCKED, false, 5, STEPS, level)[ULTRA];
         expected += level * stillWaiting * p;
         stillWaiting *= 1 - p;
      }
      check(expected < 12, "Pity too slow: " + expected);
      System.out.println("PASS: once pity starts, an ULTRA comes after about " + String.format("%.1f", expected) + " more drops on average");
   }
}
