package com.lavarising.v2;

import de.oliver.fancynpcs.api.FancyNpcsPlugin;
import de.oliver.fancynpcs.api.Npc;
import de.oliver.fancynpcs.api.NpcAttribute;
import de.oliver.fancynpcs.api.NpcData;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

public final class CelebrationNpcManager {
    private static final UUID LAVARISING_CREATOR = UUID.nameUUIDFromBytes("LavaRising".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    private final LavaRisingPlugin plugin;
    private final File configFile;
    private final Map<CelebrationNpcSlot, NpcPlacement> placements = new EnumMap<>(CelebrationNpcSlot.class);
    private final Map<CelebrationNpcSlot, ActiveCelebrationNpc> activeNpcs = new EnumMap<>(CelebrationNpcSlot.class);
    private BukkitTask danceTask;
    private boolean danceToggle;

    public CelebrationNpcManager(LavaRisingPlugin plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "celebration-npcs.yml");
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        loadConfig();
    }

    public void loadConfig() {
        placements.clear();
        if (!configFile.exists()) {
            return;
        }
        FileConfiguration config = YamlConfiguration.loadConfiguration(configFile);
        for (CelebrationNpcSlot slot : CelebrationNpcSlot.values()) {
            String path = "slots." + slot.configId();
            String worldName = config.getString(path + ".world");
            World world = worldName == null ? null : Bukkit.getWorld(worldName);
            if (world == null) {
                continue;
            }
            Location location = new Location(
                    world,
                    config.getDouble(path + ".x"),
                    config.getDouble(path + ".y"),
                    config.getDouble(path + ".z"),
                    (float) config.getDouble(path + ".yaw"),
                    (float) config.getDouble(path + ".pitch"));
            placements.put(slot, new NpcPlacement(location, npcMode(config, path)));
        }
    }

    private CelebrationNpcMode npcMode(FileConfiguration config, String path) {
        String modeId = config.getString(path + ".mode");
        CelebrationNpcMode mode = modeId == null ? null : CelebrationNpcMode.byId(modeId);
        if (mode != null) {
            return mode;
        }
        return config.getBoolean(path + ".dancing", true) ? CelebrationNpcMode.DANCING : CelebrationNpcMode.STILL;
    }

    public void saveConfig() {
        FileConfiguration config = new YamlConfiguration();
        for (Map.Entry<CelebrationNpcSlot, NpcPlacement> entry : placements.entrySet()) {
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
            config.save(configFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save celebration NPC config: " + e);
        }
    }

    public void setPlacement(CelebrationNpcSlot slot, Location location, CelebrationNpcMode mode) {
        placements.put(slot, new NpcPlacement(location.clone(), mode));
        saveConfig();
    }

    public void spawnCelebrationNpcs(Player winner, List<PlayerResult> topKillers) {
        removeActiveNpcs();
        if (!Bukkit.getPluginManager().isPluginEnabled("FancyNpcs")) {
            plugin.getLogger().warning("FancyNpcs is not enabled; celebration NPCs were skipped.");
            return;
        }
        if (winner != null) {
            spawnSlot(CelebrationNpcSlot.ROUND_WINNER, new PlayerResult(winner.getUniqueId(), winner.getName(), 0));
        }
        for (int i = 0; i < topKillers.size() && i < 3; i++) {
            CelebrationNpcSlot slot = switch (i) {
                case 0 -> CelebrationNpcSlot.ROUND_1ST_KILLER;
                case 1 -> CelebrationNpcSlot.ROUND_2ND_KILLER;
                default -> CelebrationNpcSlot.ROUND_3RD_KILLER;
            };
            spawnSlot(slot, topKillers.get(i));
        }
        if (activeNpcs.values().stream().anyMatch(active -> active.mode().dances())) {
            startDanceTask();
        }
    }

    public void removeActiveNpcs() {
        if (danceTask != null) {
            danceTask.cancel();
            danceTask = null;
        }
        for (ActiveCelebrationNpc active : new ArrayList<>(activeNpcs.values())) {
            removeNpc(active.npc());
        }
        activeNpcs.clear();
    }

    public void hideCelebrationNpcs() {
        removeActiveNpcs();
        if (!Bukkit.getPluginManager().isPluginEnabled("FancyNpcs")) {
            return;
        }
        for (CelebrationNpcSlot slot : CelebrationNpcSlot.values()) {
            removeExistingNpc(npcName(slot));
        }
    }

    private void spawnSlot(CelebrationNpcSlot slot, PlayerResult result) {
        NpcPlacement placement = placements.get(slot);
        if (placement == null) {
            return;
        }
        Location location = placement.location().clone();
        if (location.getWorld() == null) {
            plugin.logGame("Celebration NPC location has no world for " + slot.commandId());
            return;
        }

        String npcName = npcName(slot);
        removeExistingNpc(npcName);
        NpcData data = new NpcData(npcName, LAVARISING_CREATOR, location);
        data.setType(EntityType.PLAYER);
        data.setSkin(result.uuid().toString());
        data.setDisplayName(displayName(slot, result));
        data.setShowInTab(false);
        data.setCollidable(false);
        data.setTurnToPlayer(true);
        data.setTurnToPlayerDistance(16);

        try {
            Npc npc = FancyNpcsPlugin.get().getNpcAdapter().apply(data);
            npc.setSaveToFile(false);
            FancyNpcsPlugin.get().getNpcManager().registerNpc(npc);
            npc.create();
            npc.spawnForAll();
            activeNpcs.put(slot, new ActiveCelebrationNpc(npc, placement.mode()));
            if (placement.mode() != CelebrationNpcMode.DANCING) {
                applyPose(npc, placement.mode().crouches(), false);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Failed to spawn FancyNpcs celebration NPC " + npcName + ": " + ex.getMessage());
        }
    }

    private void startDanceTask() {
        danceToggle = false;
        danceTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            danceToggle = !danceToggle;
            for (ActiveCelebrationNpc active : activeNpcs.values()) {
                if (active.mode().dances()) {
                    applyPose(active.npc(), danceToggle, danceToggle);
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
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Failed to animate celebration NPC " + npc.getData().getName() + ": " + ex.getMessage());
        }
    }

    private void removeExistingNpc(String npcName) {
        try {
            Npc existing = FancyNpcsPlugin.get().getNpcManager().getNpc(npcName);
            if (existing != null) {
                removeNpc(existing);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Failed to remove existing FancyNpcs NPC " + npcName + ": " + ex.getMessage());
        }
    }

    private void removeNpc(Npc npc) {
        try {
            FancyNpcsPlugin.get().getNpcManager().removeNpc(npc);
            npc.removeForAll();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Failed to remove FancyNpcs celebration NPC " + npc.getData().getName() + ": " + ex.getMessage());
        }
    }

    private String npcName(CelebrationNpcSlot slot) {
        return "lavarising_" + slot.configId().replace("-", "_");
    }

    private String displayName(CelebrationNpcSlot slot, PlayerResult result) {
        if (slot == CelebrationNpcSlot.ROUND_WINNER) {
            return "<gold><bold>Winner:</bold> " + result.name();
        }
        return "<red><bold>" + slot.displayName() + ":</bold> " + result.name() + " (" + result.kills() + ")";
    }

    public record PlayerResult(UUID uuid, String name, int kills) {
    }

    private record NpcPlacement(Location location, CelebrationNpcMode mode) {
    }

    private record ActiveCelebrationNpc(Npc npc, CelebrationNpcMode mode) {
    }
}
