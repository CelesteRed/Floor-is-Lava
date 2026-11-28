package com.lavarising.v2;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.mockito.MockedStatic;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** After a round: groups with an admin inside stay, every other group (including empty persistent ones) is deleted. */
public final class LavaVoiceGroupTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static Group group(String name) {
      Group group = mock(Group.class);
      when(group.getId()).thenReturn(UUID.randomUUID());
      when(group.getName()).thenReturn(name);
      return group;
   }

   private static Player player(VoicechatServerApi api, Group group, boolean admin) {
      Player player = mock(Player.class);
      UUID id = UUID.randomUUID();
      when(player.getUniqueId()).thenReturn(id);
      when(player.isOp()).thenReturn(admin);
      VoicechatConnection connection = mock(VoicechatConnection.class);
      when(connection.getGroup()).thenReturn(group);
      when(api.getConnectionOf(id)).thenReturn(connection);
      return player;
   }

   public static void main(String[] args) throws Exception {
      LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
      GameManager game = mock(GameManager.class);
      when(plugin.game()).thenReturn(game);
      when(game.isAdmin(any())).thenCallRealMethod();
      VoicechatServerApi api = mock(VoicechatServerApi.class);

      Group staff = group("Staff");
      Group friends = group("Friends");
      Group empty = group("Empty persistent");
      when(empty.isPersistent()).thenReturn(true);
      when(api.getGroups()).thenReturn(List.of(staff, friends, empty));
      when(api.removeGroup(any())).thenReturn(true);

      Player admin = player(api, staff, true);
      Player staffGuest = player(api, staff, false);
      Player a = player(api, friends, false);
      Player b = player(api, friends, false);
      Player loner = player(api, null, false);

      Constructor<VoiceGroupCleaner> ctor = VoiceGroupCleaner.class.getDeclaredConstructor(LavaRisingPlugin.class);
      ctor.setAccessible(true);
      VoiceGroupCleaner cleaner = ctor.newInstance(plugin);
      Field apiField = VoiceGroupCleaner.class.getDeclaredField("api");
      apiField.setAccessible(true);
      apiField.set(cleaner, api);

      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
         bukkit.when(Bukkit::getOnlinePlayers).thenReturn((Collection)List.of(admin, staffGuest, a, b, loner));
         int removed = cleaner.clearGroups();
         check(removed == 2, "Expected 2 groups removed, got " + removed);
      }

      verify(api, never()).removeGroup(staff.getId());
      verify(api).removeGroup(friends.getId());
      verify(api).removeGroup(empty.getId());
      verify(api.getConnectionOf(a.getUniqueId())).setGroup(null);
      verify(api.getConnectionOf(b.getUniqueId())).setGroup(null);
      verify(api.getConnectionOf(staffGuest.getUniqueId()), never()).setGroup(any());
      verify(a).sendMessage(contains("Friends"));
      System.out.println("PASS: group with an admin is kept; player-only and empty persistent groups are deleted, members told");

      apiField.set(cleaner, null);
      check(cleaner.clearGroups() == 0, "Cleanup ran without a voice chat server");
      System.out.println("PASS: nothing happens before the voice chat server has started");
   }
}
