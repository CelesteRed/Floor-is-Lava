package com.lavarising.v2;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitScheduler;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Event mode: while an admin is online, the lobby never auto-starts and only admins pass the start check. */
public final class LavaEventModeTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static void set(Object target, Class<?> type, String name, Object value) throws Exception {
      Field field = type.getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
   }

   private static Player player(boolean admin) {
      Player player = mock(Player.class);
      when(player.isOp()).thenReturn(admin);
      return player;
   }

   public static void main(String[] args) throws Exception {
      YamlConfiguration yaml = new YamlConfiguration();
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class, CALLS_REAL_METHODS);
      doReturn(yaml).when(plugin).getConfig();
      GameManager game = mock(GameManager.class, CALLS_REAL_METHODS);
      set(game, GameManager.class, "plugin", plugin);
      doReturn(true).when(game).isWaiting();
      doReturn(false).when(game).isVoting();
      doReturn(false).when(game).isStartCountdownActive();
      doNothing().when(game).beginGamemodeVote();
      LavaConfig settings = mock(LavaConfig.class);
      LavaConfig.Start start = mock(LavaConfig.Start.class);
      when(settings.start()).thenReturn(start);
      when(start.minPlayers()).thenReturn(2);
      when(start.showPlayerCountActionBar()).thenReturn(true);
      when(start.publicStartWhenNoAdminOnline()).thenReturn(true);
      set(plugin, LavaRisingPlugin.class, "gameManager", game);
      set(plugin, LavaRisingPlugin.class, "settings", settings);
      doReturn(game).when(plugin).game();
      doReturn(settings).when(plugin).settings();

      Server server = mock(Server.class);
      BukkitScheduler scheduler = mock(BukkitScheduler.class);
      when(server.getScheduler()).thenReturn(scheduler);
      doReturn(server).when(plugin).getServer();
      Method loop = LavaRisingPlugin.class.getDeclaredMethod("startPlayerCountActionBar");
      loop.setAccessible(true);
      loop.invoke(plugin);
      ArgumentCaptor<Runnable> tick = ArgumentCaptor.forClass(Runnable.class);
      verify(scheduler).runTaskTimer(eq(plugin), tick.capture(), eq(0L), eq(20L));

      Player admin = player(true);
      Player a = player(false);
      Player b = player(false);
      Method canStart = LavaCommand.class.getDeclaredMethod("canStart", CommandSender.class);
      canStart.setAccessible(true);
      LavaCommand command = new LavaCommand(plugin);
      CommandSender ordinary = mock(CommandSender.class);
      when(ordinary.hasPermission("lavarising.start")).thenReturn(true);

      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
         // Event mode OFF, admin online: lobby still auto-starts at 2 (previous behaviour).
         bukkit.when(Bukkit::getOnlinePlayers).thenReturn((Collection)List.of(admin, a, b));
         doReturn(List.of(admin, a, b)).when(game).lobbyPlayers();
         yaml.set("start.eventMode", false);
         check(!game.isEventModeLocked(), "Locked with event mode off");
         tick.getValue().run();
         verify(game, times(1)).beginGamemodeVote();
         System.out.println("PASS: event mode off keeps auto-start");

         // Event mode ON, admin online: no auto-start, non-admins refused, admins allowed.
         yaml.set("start.eventMode", true);
         check(game.isEventModeLocked(), "Not locked with event mode on and an admin online");
         clearInvocations(game);
         tick.getValue().run();
         verify(game, never()).beginGamemodeVote();
         verify(a).sendActionBar(contains("waiting for an admin"));
         check(!(Boolean)canStart.invoke(command, ordinary), "Non-admin could start during event mode");
         verify(ordinary).sendMessage(contains("Event mode is on"));
         check((Boolean)canStart.invoke(command, admin), "Admin could not start during event mode");
         System.out.println("PASS: event mode with an admin online blocks auto-start and non-admin starts");

         // Event mode ON, no admin online: behaves normally.
         bukkit.when(Bukkit::getOnlinePlayers).thenReturn((Collection)List.of(a, b));
         doReturn(List.of(a, b)).when(game).lobbyPlayers();
         check(!game.isEventModeLocked(), "Locked with no admin online");
         clearInvocations(game);
         tick.getValue().run();
         verify(game, times(1)).beginGamemodeVote();
         check((Boolean)canStart.invoke(command, ordinary), "Non-admin refused with no admin online");
         System.out.println("PASS: event mode with no admin online keeps normal auto-start");
      }
   }
}
