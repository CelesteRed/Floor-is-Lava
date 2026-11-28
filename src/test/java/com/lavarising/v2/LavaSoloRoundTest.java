package com.lavarising.v2;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.mockito.MockedStatic;
import static org.mockito.Mockito.*;

/** checkWinCondition: solo rounds end only at maxLavaY or when the player is gone; normal rounds are unchanged. */
public final class LavaSoloRoundTest {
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

   private static GameState run(LavaRisingPlugin plugin, boolean solo, GameModeType mode, int alive, int lavaY) throws Exception {
      GameManager game = mock(GameManager.class, CALLS_REAL_METHODS);
      field(game, "plugin", plugin);
      field(game, "state", GameState.RUNNING);
      field(game, "tasks", new ArrayList<BukkitTask>());
      field(game, "activeMode", mode);
      field(game, "soloRound", solo);
      field(game, "currentY", lavaY);
      List<Player> players = new ArrayList<>();
      for (int i = 0; i < alive; i++) players.add(mock(Player.class));
      doReturn(players).when(game).alivePlayers();
      Method check = GameManager.class.getDeclaredMethod("checkWinCondition");
      check.setAccessible(true);
      try {
         check.invoke(game);
      } catch (InvocationTargetException ignored) {
         // startCelebration flips the state first, then touches world/arena state this harness does not build.
      }
      return (GameState)field(game, "state");
   }

   public static void main(String[] args) throws Exception {
      YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
         new InputStreamReader(LavaSoloRoundTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
      check(yaml.getInt("configVersion") == 18, "Bundled configVersion is " + yaml.getInt("configVersion") + ", expected 18");
      check(yaml.getInt("start.minPlayers") == 2, "Bundled config minPlayers is " + yaml.getInt("start.minPlayers") + ", expected 2");
      check(yaml.isBoolean("start.eventMode") && !yaml.getBoolean("start.eventMode"), "Bundled config eventMode should default to false");
      System.out.println("PASS: bundled config requires 2 players, event mode off by default");
      int max = yaml.getInt("round.maxLavaY");
      // LavaConfig.load needs a live Paper registry, so mock the two accessors checkWinCondition reads.
      LavaConfig config = mock(LavaConfig.class);
      LavaConfig.Round round = mock(LavaConfig.Round.class);
      when(config.round()).thenReturn(round);
      when(round.maxLavaY()).thenReturn(max);

      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      when(plugin.settings()).thenReturn(config);
      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
         bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.emptyList());

         check(run(plugin, true, GameModeType.CLASSIC, 1, 60) == GameState.RUNNING, "Solo round ended while the player was alive below max");
         check(run(plugin, true, GameModeType.CLASSIC, 1, max - 1) == GameState.RUNNING, "Solo round ended one layer before max");
         check(run(plugin, true, GameModeType.TEAM_CHAOS, 1, 100) == GameState.RUNNING, "Solo team-mode round ended early");
         System.out.println("PASS: solo round keeps running while the player lives and lava is below Y=" + max);

         check(run(plugin, true, GameModeType.CLASSIC, 1, max) == GameState.CELEBRATION, "Solo round did not end at max lava");
         System.out.println("PASS: solo round ends when lava reaches Y=" + max);

         check(run(plugin, true, GameModeType.CLASSIC, 0, 80) == GameState.CELEBRATION, "Solo round did not end when the player died");
         System.out.println("PASS: solo round ends when the player dies");

         check(run(plugin, false, GameModeType.CLASSIC, 1, 60) == GameState.CELEBRATION, "Normal round lost last-player-standing win");
         check(run(plugin, false, GameModeType.CLASSIC, 2, 60) == GameState.RUNNING, "Normal round ended with 2 alive");
         System.out.println("PASS: multi-player rounds still end at the last player standing");
      }
   }
}
