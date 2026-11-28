package com.lavarising.v2;

import org.bukkit.util.Vector;

/** Hypixel-style fireball launch: up and away from the blast, strongest up close, nothing outside the radius. */
public final class LavaFireballLaunchTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   public static void main(String[] args) {
      // Fireball jump: thrown at your feet, explosion just under the body centre.
      Vector jump = LuckyFeatures.launchVelocity(new Vector(0, 64, 0), new Vector(0, 64.9, 0), 4.0, 1.3, 1.2);
      check(jump != null && Math.abs(jump.getX()) < 1e-9 && Math.abs(jump.getZ()) < 1e-9, "Feet blast should launch straight up");
      check(jump.getY() > 1.0, "Fireball jump too weak: " + jump.getY());
      System.out.println("PASS: a fireball at your feet launches you straight up (vy=" + String.format("%.2f", jump.getY()) + ")");

      Vector side = LuckyFeatures.launchVelocity(new Vector(0, 64, 0), new Vector(2, 64.9, 0), 4.0, 1.3, 1.2);
      check(side.getX() > 0.5 && Math.abs(side.getZ()) < 1e-9 && side.getY() > 0.5, "Side blast should push away and up: " + side);
      Vector behind = LuckyFeatures.launchVelocity(new Vector(0, 64, 0), new Vector(0, 64.9, -2), 4.0, 1.3, 1.2);
      check(behind.getZ() < -0.5, "Blast should push away from it: " + behind);
      System.out.println("PASS: a blast beside you throws you away from it and upward");

      Vector near = LuckyFeatures.launchVelocity(new Vector(0, 64, 0), new Vector(1, 64.9, 0), 4.0, 1.3, 1.2);
      Vector far = LuckyFeatures.launchVelocity(new Vector(0, 64, 0), new Vector(3.5, 64.9, 0), 4.0, 1.3, 1.2);
      check(near.length() > far.length() && far.getY() >= 1.2 * 0.5 - 1e-9, "Falloff wrong");
      check(LuckyFeatures.launchVelocity(new Vector(0, 64, 0), new Vector(4.5, 64.9, 0), 4.0, 1.3, 1.2) == null, "Launched outside the radius");
      System.out.println("PASS: closer = stronger (down to 50% at the edge); nothing beyond 4 blocks");
   }
}
