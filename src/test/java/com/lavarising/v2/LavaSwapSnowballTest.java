package com.lavarising.v2;

import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Swap Snowball: thrower and target trade places (keeping their own facing); only for live round players with PVP on. */
public final class LavaSwapSnowballTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static Player player(String name, Location at) {
      Player p = mock(Player.class);
      when(p.getUniqueId()).thenReturn(UUID.randomUUID());
      when(p.getName()).thenReturn(name);
      when(p.getLocation()).thenAnswer(i -> at.clone());
      when(p.getGameMode()).thenReturn(GameMode.SURVIVAL);
      return p;
   }

   public static void main(String[] args) {
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      GameManager game = mock(GameManager.class);
      GamemodeService modes = mock(GamemodeService.class);
      GamemodeSettings settings = mock(GamemodeSettings.class);
      YamlConfiguration config = new YamlConfiguration();
      when(plugin.game()).thenReturn(game);
      when(plugin.gamemodes()).thenReturn(modes);
      when(modes.settings(GameModeType.LUCKY_LAVA_RUSH)).thenReturn(settings);
      when(settings.config()).thenReturn(config);
      when(game.activeMode()).thenReturn(GameModeType.LUCKY_LAVA_RUSH);
      when(game.isLavaRising()).thenReturn(true);
      when(game.isActivePlayer(any())).thenReturn(true);
      when(game.isPvpEnabled()).thenReturn(true);
      LuckyFeatures features = new LuckyFeatures(plugin);

      Player alice = player("Alice", new Location(null, 10, 70, 10, 90F, 5F));
      Player bob = player("Bob", new Location(null, -30, 120, 44, -45F, -10F));
      check(features.trySwap(alice, bob), "Swap refused");
      ArgumentCaptor<Location> a = ArgumentCaptor.forClass(Location.class);
      ArgumentCaptor<Location> b = ArgumentCaptor.forClass(Location.class);
      verify(alice).teleport(a.capture());
      verify(bob).teleport(b.capture());
      check(a.getValue().getX() == -30 && a.getValue().getY() == 120 && a.getValue().getZ() == 44, "Alice not moved to Bob's spot");
      check(b.getValue().getX() == 10 && b.getValue().getY() == 70 && b.getValue().getZ() == 10, "Bob not moved to Alice's spot");
      check(a.getValue().getYaw() == 90F && b.getValue().getYaw() == -45F, "Players should keep facing their own way");
      verify(bob).sendMessage(contains("Alice swapped places with you"));
      System.out.println("PASS: hitting Bob swaps Alice and Bob (each keeps their own facing) and both are told");

      Player carol = player("Carol", new Location(null, 0, 64, 0));
      Player dave = player("Dave", new Location(null, 5, 64, 5));
      when(game.isPvpEnabled()).thenReturn(false);
      check(!features.trySwap(carol, dave), "Swapped before PVP");
      verify(dave, never()).teleport(any(Location.class));
      verify(carol).sendActionBar(contains("PVP"));
      when(game.isPvpEnabled()).thenReturn(true);
      System.out.println("PASS: no swapping before PVP turns on (the thrower is told why)");

      when(dave.getGameMode()).thenReturn(GameMode.SPECTATOR);
      check(!features.trySwap(carol, dave), "Swapped with a spectator");
      when(dave.getGameMode()).thenReturn(GameMode.SURVIVAL);
      check(!features.trySwap(carol, carol), "Swapped with yourself");
      when(game.isActivePlayer(dave)).thenReturn(false);
      check(!features.trySwap(carol, dave), "Swapped with someone not in the round");
      verify(dave, never()).teleport(any(Location.class));
      System.out.println("PASS: no swapping with spectators, yourself, or players out of the round");
   }
}
