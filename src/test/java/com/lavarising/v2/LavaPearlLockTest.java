package com.lavarising.v2;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDismountEvent;
import static org.mockito.Mockito.*;

/** Pearl riders can't dismount mid-flight; once the pearl is gone (or for anyone else) dismounting works. */
public final class LavaPearlLockTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   @SuppressWarnings("unchecked")
   public static void main(String[] args) throws Exception {
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      GamemodeService modes = mock(GamemodeService.class);
      GamemodeSettings settings = mock(GamemodeSettings.class);
      when(plugin.gamemodes()).thenReturn(modes);
      when(modes.settings(GameModeType.LUCKY_LAVA_RUSH)).thenReturn(settings);
      when(settings.config()).thenReturn(new YamlConfiguration());
      LuckyFeatures features = new LuckyFeatures(plugin);
      Field field = LuckyFeatures.class.getDeclaredField("pearlRiders");
      field.setAccessible(true);
      Map<UUID, UUID> riders = (Map<UUID, UUID>)field.get(features);

      Player rider = mock(Player.class);
      UUID riderId = UUID.randomUUID();
      when(rider.getUniqueId()).thenReturn(riderId);
      when(rider.isValid()).thenReturn(true);
      EnderPearl pearl = mock(EnderPearl.class);
      UUID pearlId = UUID.randomUUID();
      when(pearl.getUniqueId()).thenReturn(pearlId);
      when(pearl.isValid()).thenReturn(true);
      riders.put(riderId, pearlId);

      EntityDismountEvent sneak = new EntityDismountEvent(rider, pearl);
      features.onDismount(sneak);
      check(sneak.isCancelled(), "Rider got off a flying pearl");
      check(riders.containsKey(riderId), "Rider lock dropped while still flying");
      System.out.println("PASS: sneaking off a flying pearl is blocked");

      when(pearl.isValid()).thenReturn(false);
      EntityDismountEvent landed = new EntityDismountEvent(rider, pearl);
      features.onDismount(landed);
      check(!landed.isCancelled() && !riders.containsKey(riderId), "Rider stuck after the pearl was gone");
      System.out.println("PASS: once the pearl is gone the rider gets off and the lock clears");

      Player other = mock(Player.class);
      when(other.getUniqueId()).thenReturn(UUID.randomUUID());
      EntityDismountEvent boat = new EntityDismountEvent(other, pearl);
      features.onDismount(boat);
      check(!boat.isCancelled(), "Blocked an unrelated dismount");
      System.out.println("PASS: other players and vehicles are unaffected");
   }
}
