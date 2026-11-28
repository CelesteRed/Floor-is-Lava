package com.lavarising.v2;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * After every round (LavaRoundEndedEvent: normal finish or admin /lava stop of a live round), deletes every Simple Voice
 * Chat group on this server that has no admin in it (op or lavarising.admin). Members are taken out first so groups
 * marked persistent are removed too. Only loaded when the voicechat plugin is present; toggle with
 * voiceGroups.clearAfterRound in config.yml.
 */
public final class VoiceGroupCleaner implements VoicechatPlugin, Listener {
   private final LavaRisingPlugin plugin;
   private volatile VoicechatServerApi api;

   private VoiceGroupCleaner(LavaRisingPlugin plugin) {
      this.plugin = plugin;
   }

   /** Registers with Simple Voice Chat if it is installed; returns null (and logs) otherwise. */
   static VoiceGroupCleaner register(LavaRisingPlugin plugin) {
      if (Bukkit.getPluginManager().getPlugin("voicechat") == null) {
         plugin.logGame("Voice chat not installed; voice group cleanup disabled.");
         return null;
      }

      try {
         BukkitVoicechatService service = Bukkit.getServicesManager().load(BukkitVoicechatService.class);
         if (service == null) {
            plugin.getLogger().warning("[LavaRising] Voice chat service not found; voice group cleanup disabled.");
            return null;
         }

         VoiceGroupCleaner cleaner = new VoiceGroupCleaner(plugin);
         service.registerPlugin(cleaner);
         Bukkit.getPluginManager().registerEvents(cleaner, plugin);
         plugin.logGame("Voice group cleanup registered with Simple Voice Chat.");
         return cleaner;
      } catch (LinkageError var3) {
         plugin.getLogger().warning("[LavaRising] Voice chat API unavailable (" + var3 + "); voice group cleanup disabled.");
         return null;
      }
   }

   public String getPluginId() {
      return "lavarising";
   }

   public void initialize(VoicechatApi voicechat) {
      if (voicechat instanceof VoicechatServerApi serverApi) {
         this.api = serverApi;
      }
   }

   public void registerEvents(EventRegistration registration) {
      registration.registerEvent(VoicechatServerStartedEvent.class, event -> this.api = event.getVoicechat());
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onRoundEnded(LavaRoundEndedEvent event) {
      if (this.plugin.getConfig().getBoolean("voiceGroups.clearAfterRound", true)) {
         // Run a tick later so players are back in the lobby and every round-end listener has finished.
         Bukkit.getScheduler().runTask(this.plugin, this::clearGroups);
      }
   }

   /** Deletes every group without an online admin in it; returns how many were removed. */
   int clearGroups() {
      VoicechatServerApi voicechat = this.api;
      if (voicechat == null) {
         this.plugin.logGame("Voice group cleanup skipped: voice chat server not started.");
         return 0;
      }

      Map<UUID, List<Player>> members = new HashMap<>();

      for (Player player : Bukkit.getOnlinePlayers()) {
         VoicechatConnection connection = voicechat.getConnectionOf(player.getUniqueId());
         Group group = connection == null ? null : connection.getGroup();
         if (group != null) {
            members.computeIfAbsent(group.getId(), id -> new ArrayList<>()).add(player);
         }
      }

      int removed = 0;
      int kept = 0;

      for (Group group : new ArrayList<>(voicechat.getGroups())) {
         List<Player> inGroup = members.getOrDefault(group.getId(), List.of());
         if (inGroup.stream().anyMatch(this.plugin.game()::isAdmin)) {
            kept++;
         } else {
            for (Player player : inGroup) {
               VoicechatConnection connection = voicechat.getConnectionOf(player.getUniqueId());
               if (connection != null) {
                  connection.setGroup(null);
               }

               player.sendMessage(ChatColor.GRAY + "The round ended, so voice chat group " + ChatColor.WHITE + group.getName() + ChatColor.GRAY + " was closed.");
            }

            if (voicechat.removeGroup(group.getId()) || voicechat.getGroup(group.getId()) == null) {
               removed++;
            }
         }
      }

      if (removed > 0 || kept > 0) {
         this.plugin.logGame("Voice group cleanup after round: removed=" + removed + ", kept (admin inside)=" + kept + ".");
      }

      return removed;
   }
}
