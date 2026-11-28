package com.lavarising.v2;

import de.oliver.fancynpcs.api.FancyNpcsPlugin;
import de.oliver.fancynpcs.api.Npc;
import de.oliver.fancynpcs.api.NpcAttribute;
import de.oliver.fancynpcs.api.NpcData;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

public final class CelebrationNpcManager {
   private static final UUID LAVARISING_CREATOR = UUID.nameUUIDFromBytes("LavaRising".getBytes(StandardCharsets.UTF_8));
   private final LavaRisingPlugin plugin;
   private final File configFile;
   private final Map<CelebrationNpcSlot, CelebrationNpcManager.NpcPlacement> placements = new EnumMap<>(CelebrationNpcSlot.class);
   private final Map<CelebrationNpcSlot, CelebrationNpcManager.ActiveCelebrationNpc> activeNpcs = new EnumMap<>(CelebrationNpcSlot.class);
   private BukkitTask danceTask;
   private boolean danceToggle;

   public CelebrationNpcManager(LavaRisingPlugin plugin) {
      this.plugin = plugin;
      this.configFile = new File(plugin.getDataFolder(), "celebration-npcs.yml");
      if (!plugin.getDataFolder().exists()) {
         plugin.getDataFolder().mkdirs();
      }

      this.loadConfig();
   }

   public void loadConfig() {
      this.placements.clear();
      if (this.configFile.exists()) {
         YamlConfiguration config = YamlConfiguration.loadConfiguration(this.configFile);

         for (CelebrationNpcSlot slot : CelebrationNpcSlot.values()) {
            String path = "slots." + slot.configId();
            String worldName = config.getString(path + ".world");
            World world = worldName == null ? null : Bukkit.getWorld(worldName);
            if (world != null) {
               Location location = new Location(
                  world,
                  config.getDouble(path + ".x"),
                  config.getDouble(path + ".y"),
                  config.getDouble(path + ".z"),
                  (float)config.getDouble(path + ".yaw"),
                  (float)config.getDouble(path + ".pitch")
               );
               this.placements.put(slot, new CelebrationNpcManager.NpcPlacement(location, this.npcMode(config, path)));
            }
         }
      }
   }

   private CelebrationNpcMode npcMode(FileConfiguration config, String path) {
      String modeId = config.getString(path + ".mode");
      CelebrationNpcMode mode = modeId == null ? null : CelebrationNpcMode.byId(modeId);
      if (mode != null) {
         return mode;
      } else {
         return config.getBoolean(path + ".dancing", true) ? CelebrationNpcMode.DANCING : CelebrationNpcMode.STILL;
      }
   }

   public void saveConfig() {
      YamlConfiguration config = new YamlConfiguration();

      for (Entry<CelebrationNpcSlot, CelebrationNpcManager.NpcPlacement> entry : this.placements.entrySet()) {
         String path = "slots." + entry.getKey().configId();
         Location location = entry.getValue().location();
         World world = location.getWorld();
         config.set(path + ".world", world != null ? world.getName() : "world");
         config.set(path + ".x", location.getX());
         config.set(path + ".y", location.getY());
         config.set(path + ".z", location.getZ());
         config.set(path + ".yaw", location.getYaw());
         config.set(path + ".pitch", location.getPitch());
         config.set(path + ".mode", entry.getValue().mode().id());
      }

      try {
         config.save(this.configFile);
      } catch (Exception var7) {
         this.plugin.getLogger().warning("Failed to save celebration NPC config: " + var7);
      }
   }

   public void setPlacement(CelebrationNpcSlot slot, Location location, CelebrationNpcMode mode) {
      this.placements.put(slot, new CelebrationNpcManager.NpcPlacement(location.clone(), mode));
      this.saveConfig();
   }

   public void spawnCelebrationNpcs(Player winner, List<CelebrationNpcManager.PlayerResult> topKillers) {
      this.removeActiveNpcs();
      if (!Bukkit.getPluginManager().isPluginEnabled("FancyNpcs")) {
         this.plugin.getLogger().warning("FancyNpcs is not enabled; celebration NPCs were skipped.");
      } else {
         if (winner != null) {
            this.spawnSlot(CelebrationNpcSlot.ROUND_WINNER, new CelebrationNpcManager.PlayerResult(winner.getUniqueId(), winner.getName(), 0));
         }

         for (int i = 0; i < topKillers.size() && i < 3; i++) {
            CelebrationNpcSlot slot = switch (i) {
               case 0 -> CelebrationNpcSlot.ROUND_1ST_KILLER;
               case 1 -> CelebrationNpcSlot.ROUND_2ND_KILLER;
               default -> CelebrationNpcSlot.ROUND_3RD_KILLER;
            };
            this.spawnSlot(slot, topKillers.get(i));
         }

         if (this.activeNpcs.values().stream().anyMatch(active -> active.mode().dances())) {
            this.startDanceTask();
         }
      }
   }

   public void removeActiveNpcs() {
      if (this.danceTask != null) {
         this.danceTask.cancel();
         this.danceTask = null;
      }

      for (CelebrationNpcManager.ActiveCelebrationNpc active : new ArrayList<>(this.activeNpcs.values())) {
         this.removeNpc(active.npc());
      }

      this.activeNpcs.clear();
   }

   public void hideCelebrationNpcs() {
      this.removeActiveNpcs();
      if (Bukkit.getPluginManager().isPluginEnabled("FancyNpcs")) {
         for (CelebrationNpcSlot slot : CelebrationNpcSlot.values()) {
            this.removeExistingNpc(this.npcName(slot));
         }
      }
   }

   private void spawnSlot(CelebrationNpcSlot slot, CelebrationNpcManager.PlayerResult result) {
      CelebrationNpcManager.NpcPlacement placement = this.placements.get(slot);
      if (placement != null) {
         Location location = placement.location().clone();
         if (location.getWorld() == null) {
            this.plugin.logGame("Celebration NPC location has no world for " + slot.commandId());
         } else {
            String npcName = this.npcName(slot);
            this.removeExistingNpc(npcName);
            NpcData data = new NpcData(npcName, LAVARISING_CREATOR, location);
            data.setType(EntityType.PLAYER);
            data.setSkin(result.uuid().toString());
            data.setDisplayName(this.displayName(slot, result));
            data.setShowInTab(false);
            data.setCollidable(false);
            data.setTurnToPlayer(true);
            data.setTurnToPlayerDistance(16);

            try {
               Npc npc = (Npc)FancyNpcsPlugin.get().getNpcAdapter().apply(data);
               npc.setSaveToFile(false);
               FancyNpcsPlugin.get().getNpcManager().registerNpc(npc);
               npc.create();
               npc.spawnForAll();
               this.activeNpcs.put(slot, new CelebrationNpcManager.ActiveCelebrationNpc(npc, placement.mode()));
               if (placement.mode() != CelebrationNpcMode.DANCING) {
                  this.applyPose(npc, placement.mode().crouches(), false);
               }
            } catch (RuntimeException var8) {
               this.plugin.getLogger().warning("Failed to spawn FancyNpcs celebration NPC " + npcName + ": " + var8.getMessage());
            }
         }
      }
   }

   private void startDanceTask() {
      this.danceToggle = false;
      this.danceTask = Bukkit.getScheduler().runTaskTimer(this.plugin, () -> {
         this.danceToggle = !this.danceToggle;

         for (CelebrationNpcManager.ActiveCelebrationNpc active : this.activeNpcs.values()) {
            if (active.mode().dances()) {
               this.applyPose(active.npc(), this.danceToggle, this.danceToggle);
            }
         }
      }, 0L, 8L);
   }

   private void applyPose(Npc npc, boolean crouch, boolean useMainHand) {
      try {
         NpcAttribute pose = FancyNpcsPlugin.get().getAttributeManager().getAttributeByName(EntityType.PLAYER, "pose");
         NpcAttribute useItem = FancyNpcsPlugin.get().getAttributeManager().getAttributeByName(EntityType.PLAYER, "use_item");
         npc.getData().clearAttributes();
         if (pose != null) {
            npc.getData().addAttribute(pose, crouch ? "crouching" : "standing");
         }

         if (useItem != null) {
            npc.getData().addAttribute(useItem, useMainHand ? "main_hand" : "none");
         }

         npc.getData().applyAllAttributes(npc);
         npc.updateForAll();
      } catch (RuntimeException var6) {
         this.plugin.getLogger().warning("Failed to animate celebration NPC " + npc.getData().getName() + ": " + var6.getMessage());
      }
   }

   private void removeExistingNpc(String npcName) {
      try {
         Npc existing = FancyNpcsPlugin.get().getNpcManager().getNpc(npcName);
         if (existing != null) {
            this.removeNpc(existing);
         }
      } catch (RuntimeException var3) {
         this.plugin.getLogger().warning("Failed to remove existing FancyNpcs NPC " + npcName + ": " + var3.getMessage());
      }
   }

   private void removeNpc(Npc npc) {
      try {
         FancyNpcsPlugin.get().getNpcManager().removeNpc(npc);
         npc.removeForAll();
      } catch (RuntimeException var3) {
         this.plugin.getLogger().warning("Failed to remove FancyNpcs celebration NPC " + npc.getData().getName() + ": " + var3.getMessage());
      }
   }

   private String npcName(CelebrationNpcSlot slot) {
      return "lavarising_" + slot.configId().replace("-", "_");
   }

   private String displayName(CelebrationNpcSlot slot, CelebrationNpcManager.PlayerResult result) {
      return slot == CelebrationNpcSlot.ROUND_WINNER
         ? "<gold><bold>Winner:</bold> " + result.name()
         : "<red><bold>" + slot.displayName() + ":</bold> " + result.name() + " (" + result.kills() + ")";
   }

   private record ActiveCelebrationNpc(Npc npc, CelebrationNpcMode mode) {
   }

   private record NpcPlacement(Location location, CelebrationNpcMode mode) {
   }

   public record PlayerResult(UUID uuid, String name, int kills) {
   }
}
