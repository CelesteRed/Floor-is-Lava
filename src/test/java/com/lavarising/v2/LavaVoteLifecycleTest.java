package com.lavarising.v2;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public final class LavaVoteLifecycleTest {
   private static void field(GameManager game, String name, Object value) throws Exception {
      Field field = GameManager.class.getDeclaredField(name);
      field.setAccessible(true);
      field.set(game, value);
   }

   private static Object field(GameManager game, String name) throws Exception {
      Field field = GameManager.class.getDeclaredField(name);
      field.setAccessible(true);
      return field.get(game);
   }

   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static void finish(GameManager game) throws Exception {
      Method finish = GameManager.class.getDeclaredMethod("finishVote");
      finish.setAccessible(true);
      finish.invoke(game);
   }

   public static void main(String[] args) throws Exception {
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      GamemodeService modes = mock(GamemodeService.class);
      GamemodeSettings modeSettings = mock(GamemodeSettings.class);
      BukkitScheduler scheduler = mock(BukkitScheduler.class);
      BukkitTask task = mock(BukkitTask.class);
      when(plugin.gamemodes()).thenReturn(modes);
      when(modes.isEnabled(any())).thenReturn(true);
      when(modes.settings(any())).thenReturn(modeSettings);
      when(modeSettings.coloredName()).thenReturn("Low Gravity");
      when(scheduler.runTaskLater(eq(plugin), any(Runnable.class), eq(2L))).thenReturn(task);
      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
         bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.emptyList());
         bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
         for (boolean force : new boolean[]{false, true}) {
            GameManager game = mock(GameManager.class, CALLS_REAL_METHODS);
            GamemodeVote vote = mock(GamemodeVote.class);
            when(vote.winner(any(), any())).thenReturn(GameModeType.LOW_GRAVITY);
            field(game, "plugin", plugin);
            field(game, "state", GameState.WAITING);
            field(game, "tasks", new ArrayList<BukkitTask>());
            field(game, "currentVote", vote);
            field(game, "currentVoteForceStart", force);
            clearInvocations(scheduler);
            finish(game);
            verify(vote).closeAll();
            check(field(game, "currentVote") == null, "Completed vote not cleared");
            check(Boolean.FALSE.equals(field(game, "currentVoteForceStart")), "Force flag leaked after completion");
            check(Boolean.TRUE.equals(field(game, "startCountdownPending")), "Chosen mode did not schedule countdown");
            ArgumentCaptor<Runnable> callback = ArgumentCaptor.forClass(Runnable.class);
            verify(scheduler).runTaskLater(eq(plugin), callback.capture(), eq(2L));
            boolean capturedForce = false;
            for (Field capture : callback.getValue().getClass().getDeclaredFields()) {
               if (capture.getType() == boolean.class) {
                  capture.setAccessible(true);
                  capturedForce = capture.getBoolean(callback.getValue());
               }
            }
            check(capturedForce == force, "Force bypass lost between vote and countdown");
         }
         System.out.println("PASS: normal and forced vote winners retain correct minimum-player bypass; completion clears vote state");

         GameManager game = mock(GameManager.class, CALLS_REAL_METHODS);
         GamemodeVote vote = mock(GamemodeVote.class);
         field(game, "currentVote", vote);
         field(game, "currentVoteForceStart", true);
         game.cancelVote();
         verify(vote).closeAll();
         check(field(game, "currentVote") == null && Boolean.FALSE.equals(field(game, "currentVoteForceStart")), "Cancellation failed to clear forced vote");
         System.out.println("PASS: cancelling a forced vote clears its bypass state");
      }
   }
}
