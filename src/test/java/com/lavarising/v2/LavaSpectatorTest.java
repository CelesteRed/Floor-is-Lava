package com.lavarising.v2;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Dead players and late joiners spectate the arena during a round; otherwise (or as a fallback) they go to the lobby. */
public final class LavaSpectatorTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static void field(GameManager game, String name, Object value) throws Exception {
      Field f = GameManager.class.getDeclaredField(name);
      f.setAccessible(true);
      f.set(game, value);
   }

   private static GameManager game(GameState state, Set<UUID> eliminated, boolean canSpectate) throws Exception {
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      GameManager game = mock(GameManager.class, CALLS_REAL_METHODS);
      field(game, "plugin", plugin);
      field(game, "state", state);
      field(game, "eliminatedPlayers", eliminated);
      doReturn(canSpectate).when(game).spectateArena(any(), anyString());
      doNothing().when(game).sendPlayerToLobby(any());
      doNothing().when(game).openVoteFor(any());
      return game;
   }

   public static void main(String[] args) throws Exception {
      Player player = mock(Player.class);
      UUID id = UUID.randomUUID();
      when(player.getUniqueId()).thenReturn(id);
      org.bukkit.inventory.PlayerInventory inventory = mock(org.bukkit.inventory.PlayerInventory.class);
      org.bukkit.inventory.Inventory ender = mock(org.bukkit.inventory.Inventory.class);
      when(inventory.getContents()).thenReturn(new org.bukkit.inventory.ItemStack[0]);
      when(ender.getContents()).thenReturn(new org.bukkit.inventory.ItemStack[0]);
      when(player.getInventory()).thenReturn(inventory);
      when(player.getEnderChest()).thenReturn(ender);

      Set<UUID> eliminated = new HashSet<>(Set.of(id));
      GameManager running = game(GameState.RUNNING, eliminated, true);
      running.handleRespawn(player);
      verify(running).spectateArena(eq(player), contains("eliminated"));
      verify(running, never()).sendPlayerToLobby(player);
      check(eliminated.contains(id), "Spectator should stay out of the round (eliminated)");
      System.out.println("PASS: a player who dies respawns spectating the arena and stays out of the round");

      GameManager noArena = game(GameState.RUNNING, new HashSet<>(Set.of(id)), false);
      noArena.handleRespawn(player);
      verify(noArena).sendPlayerToLobby(player);
      System.out.println("PASS: if spectating isn't possible (switched off or no arena) they go to the lobby as before");

      GameManager lateJoin = game(GameState.RUNNING, new HashSet<>(), true);
      lateJoin.handleJoin(player);
      verify(lateJoin).spectateArena(eq(player), contains("spectating"));
      verify(lateJoin, never()).sendPlayerToLobby(player);
      System.out.println("PASS: someone joining mid-round spectates instead of waiting in the lobby");

      GameManager waiting = game(GameState.WAITING, new HashSet<>(), true);
      waiting.handleJoin(player);
      verify(waiting, never()).spectateArena(any(), anyString());
      verify(waiting).sendPlayerToLobby(player);
      GameManager searching = game(GameState.SEARCHING, new HashSet<>(), true);
      searching.handleJoin(player);
      verify(searching, never()).spectateArena(any(), anyString());
      verify(searching).sendPlayerToLobby(player);
      System.out.println("PASS: joining between rounds (waiting, arena search) still goes to the lobby");
   }
}
