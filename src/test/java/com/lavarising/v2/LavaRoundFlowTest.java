package com.lavarising.v2;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.mockito.MockedStatic;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Round flow: grace and sudden-death holds stop the lava, constant 1s/block otherwise, border phases, build cap. */
public final class LavaRoundFlowTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static void field(GameManager game, String name, Object value) throws Exception {
      Field f = GameManager.class.getDeclaredField(name);
      f.setAccessible(true);
      f.set(game, value);
   }

   public static void main(String[] args) throws Exception {
      check(GameManager.formatClock(300).equals("5:00") && GameManager.formatClock(61).equals("1:01") && GameManager.formatClock(9).equals("0:09"), "Clock format");
      System.out.println("PASS: countdown clock reads 5:00, 1:01, 0:09");

      List<int[]> phases = List.of(new int[]{64, 85, 30}, new int[]{100, 65, 30}, new int[]{150, 45, 30});
      check(GameManager.borderPhaseFor(0, phases) == -1 && GameManager.borderPhaseFor(63, phases) == -1, "Border shrank before Y=64");
      check(GameManager.borderPhaseFor(64, phases) == 0 && GameManager.borderPhaseFor(99, phases) == 0, "Phase 1 at 64");
      check(GameManager.borderPhaseFor(100, phases) == 1 && GameManager.borderPhaseFor(150, phases) == 2 && GameManager.borderPhaseFor(199, phases) == 2, "Later phases");
      System.out.println("PASS: border holds at 100 blocks, then 85 at lava Y=64, 65 at Y=100, 45 at Y=150");

      check(RoundLimits.aboveCap(201, 200) && !RoundLimits.aboveCap(200, 200), "Build cap");
      check(LuckyFeatures.platformY(195, 10, -64, 200) == 200, "Totem platform above the build cap");
      System.out.println("PASS: nothing can be built above Y=200; a totem never puts you above it either");

      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      LavaConfig config = mock(LavaConfig.class);
      LavaConfig.Round round = mock(LavaConfig.Round.class);
      when(plugin.settings()).thenReturn(config);
      when(config.round()).thenReturn(round);
      when(round.maxLavaY()).thenReturn(204);
      when(round.deathmatchStartY()).thenReturn(200);
      when(config.lavaSpeed(any())).thenReturn(1.0);
      BukkitScheduler scheduler = mock(BukkitScheduler.class);
      when(scheduler.runTaskLater(any(), any(Runnable.class), anyLong())).thenReturn(mock(BukkitTask.class));
      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
         bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
         GameManager game = mock(GameManager.class, CALLS_REAL_METHODS);
         field(game, "plugin", plugin);
         field(game, "state", GameState.RUNNING);
         field(game, "tasks", new ArrayList<BukkitTask>());
         field(game, "currentY", -1);
         field(game, "lavaSpeedMultiplier", 1.0);
         java.lang.reflect.Method rise = GameManager.class.getDeclaredMethod("scheduleNextLavaRise");
         rise.setAccessible(true);

         field(game, "inGrace", true);
         rise.invoke(game);
         verify(scheduler, never()).runTaskLater(any(), any(Runnable.class), anyLong());
         System.out.println("PASS: during the grace period the lava does not rise");

         field(game, "inGrace", false);
         field(game, "suddenDeathHold", true);
         field(game, "state", GameState.DEATHMATCH);
         field(game, "currentY", 200);
         rise.invoke(game);
         verify(scheduler, never()).runTaskLater(any(), any(Runnable.class), anyLong());
         System.out.println("PASS: during sudden death the lava holds at Y=200");

         field(game, "suddenDeathHold", false);
         rise.invoke(game);
         verify(scheduler).runTaskLater(any(), any(Runnable.class), eq(20L));
         field(game, "currentY", 204);
         clearInvocations(scheduler);
         rise.invoke(game);
         verify(scheduler, never()).runTaskLater(any(), any(Runnable.class), anyLong());
         System.out.println("PASS: otherwise it rises 1 block per second (20 ticks) and stops at Y=204");
      }
   }
}
