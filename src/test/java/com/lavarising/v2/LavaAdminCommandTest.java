package com.lavarising.v2;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public final class LavaAdminCommandTest {
   private static Command command(String name) {
      return new Command(name) {
         public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
         }
      };
   }

   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   public static void main(String[] args) {
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      GameManager game = mock(GameManager.class);
      GamemodeService modes = mock(GamemodeService.class);
      CommandSender operator = mock(CommandSender.class);
      CommandSender ordinary = mock(CommandSender.class);
      when(plugin.game()).thenReturn(game);
      when(plugin.gamemodes()).thenReturn(modes);
      when(game.isAdmin(any())).thenCallRealMethod();
      when(operator.isOp()).thenReturn(true);
      when(game.isWaiting()).thenReturn(true);
      when(game.lobbyPlayers()).thenReturn(Collections.singletonList(null));
      when(modes.enabledModes()).thenReturn(Arrays.asList(GameModeType.values()));
      when(modes.isEnabled(any())).thenReturn(true);
      LavaCommand handler = new LavaCommand(plugin);
      Command admin = command("admin");
      Command lava = command("lava");

      handler.onCommand(operator, admin, "admin", new String[]{"help"});
      ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
      verify(operator, atLeastOnce()).sendMessage(messages.capture());
      check(messages.getAllValues().stream().anyMatch(s -> s.contains("/lava stop")), "Admin help lacks stop");
      check(messages.getAllValues().stream().anyMatch(s -> s.contains("/lava reload")), "Admin help lacks reload");
      List<String> roots = handler.onTabComplete(operator, admin, "admin", new String[]{""});
      check(roots.containsAll(List.of("start", "stop", "reset", "status", "reload", "set", "revive", "help")), "Admin completion incomplete");
      List<String> modeIds = handler.onTabComplete(operator, admin, "admin", new String[]{"start", ""});
      check(modeIds.size() == GameModeType.values().length && modeIds.contains("low-gravity"), "Admin modes missing");
      check(handler.onTabComplete(operator, lava, "lava", new String[]{"admin", "start", ""}).equals(modeIds), "Nested admin mode completion differs");
      check(handler.onTabComplete(operator, lava, "lava", new String[]{"start", "force", ""}).equals(modeIds), "Force mode completion differs");
      System.out.println("PASS: operator help, full commands, and all nine mode completions");

      clearInvocations(game);
      handler.onCommand(operator, admin, "admin", new String[]{"start"});
      verify(game).beginGamemodeVote(true);
      verify(game, never()).forceStartRoundWithFeedback(any());
      clearInvocations(game);
      handler.onCommand(operator, lava, "lava", new String[]{"admin", "start"});
      verify(game).beginGamemodeVote(true);
      clearInvocations(game);
      handler.onCommand(operator, admin, "admin", new String[]{"start", "low-gravity"});
      verify(game).forceStartRoundWithFeedback(GameModeType.LOW_GRAVITY);
      clearInvocations(game);
      handler.onCommand(operator, lava, "lava", new String[]{"start", "force", "low-gravity"});
      verify(game).forceStartRoundWithFeedback(GameModeType.LOW_GRAVITY);
      System.out.println("PASS: admin starts use configured voting; explicit modes retain force-start");

      clearInvocations(game);
      when(modes.isEnabled(GameModeType.LOW_GRAVITY)).thenReturn(false);
      handler.onCommand(operator, admin, "admin", new String[]{"start", "low-gravity"});
      handler.onCommand(operator, admin, "admin", new String[]{"start", "unknown"});
      handler.onCommand(operator, admin, "admin", new String[]{"start", "classic", "extra"});
      verify(game, never()).beginGamemodeVote(anyBoolean());
      verify(game, never()).forceStartRoundWithFeedback(any());
      when(modes.isEnabled(GameModeType.LOW_GRAVITY)).thenReturn(true);
      when(game.lobbyPlayers()).thenReturn(Collections.emptyList());
      handler.onCommand(operator, admin, "admin", new String[]{"start"});
      verify(game, never()).beginGamemodeVote(anyBoolean());
      System.out.println("PASS: disabled/unknown modes, extra arguments, and empty lobby are rejected");

      clearInvocations(game);
      when(game.isVoting()).thenReturn(true);
      handler.onCommand(operator, admin, "admin", new String[]{"stop"});
      verify(game).stopRound(true);
      System.out.println("PASS: stop cancels a vote even while round state is WAITING");

      clearInvocations(game);
      handler.onCommand(ordinary, admin, "admin", new String[]{"start"});
      handler.onCommand(ordinary, admin, "admin", new String[]{"stop"});
      verify(game, never()).beginGamemodeVote(anyBoolean());
      verify(game, never()).forceStartRoundWithFeedback(any());
      verify(game, never()).stopRound(anyBoolean());
      check(handler.onTabComplete(ordinary, admin, "admin", new String[]{""}).isEmpty(), "Non-admin command completion leaked");
      when(ordinary.hasPermission("lavarising.admin")).thenReturn(true);
      check(game.isAdmin(ordinary), "Explicit admin permission no longer accepted");
      System.out.println("PASS: non-admin denial and explicit-permission access preserved");
   }
}
