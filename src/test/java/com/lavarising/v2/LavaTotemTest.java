package com.lavarising.v2;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Totem lift: random column inside the border, 10 above the lava, platform capped at the height limit. */
public final class LavaTotemTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   public static void main(String[] args) {
      Random random = new Random(7);
      double cx = 1234.5;
      double cz = -876.5;
      double size = 100.0;
      Set<Long> seen = new HashSet<>();
      for (int i = 0; i < 20_000; i++) {
         int[] c = LuckyFeatures.randomColumn(cx, cz, size, random);
         check(c[0] + 0.5 > cx - size / 2 && c[0] + 0.5 < cx + size / 2, "x outside border: " + c[0]);
         check(c[1] + 0.5 > cz - size / 2 && c[1] + 0.5 < cz + size / 2, "z outside border: " + c[1]);
         seen.add(((long)c[0] << 32) ^ (c[1] & 0xffffffffL));
      }
      check(seen.size() > 5000, "Spots not random enough: " + seen.size() + " distinct");
      System.out.println("PASS: 20,000 lifts all landed inside a 100-block border (" + seen.size() + " different spots)");

      for (int i = 0; i < 1000; i++) {
         int[] c = LuckyFeatures.randomColumn(10.5, 20.5, 2.0, random);
         check(c[0] == 10 && c[1] == 20, "Tiny deathmatch border should give the centre: " + c[0] + "," + c[1]);
      }
      System.out.println("PASS: a 2-block deathmatch border puts you in the centre column");

      check(LuckyFeatures.platformY(60, 10, -64, 319) == 69, "Platform should be 1 below feet at lava+10");
      check(LuckyFeatures.platformY(-64, 10, -64, 319) == -55, "Early-round platform");
      check(LuckyFeatures.platformY(315, 10, -64, 319) == 319, "Near the top: platform at the height limit");
      check(LuckyFeatures.platformY(319, 10, -64, 319) == 319, "Lava at the top: platform at the height limit");
      System.out.println("PASS: you stand 10 above the lava; at the top the block goes at the height limit (Y=319)");
   }
}
