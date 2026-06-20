package com.lavarising.v2;

import java.io.File;
import java.util.*;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public class ArenaLocationCache {
    private final LavaRisingPlugin plugin;
    private final File cacheFile;

    // Store up to 100 of each type: normal, village, desert
    private final List<ArenaCenter> normalArenas = new ArrayList<>();
    private final List<ArenaCenter> villageArenas = new ArrayList<>();
    private final List<ArenaCenter> desertArenas = new ArrayList<>();

    private static final int MAX_CACHE_PER_TYPE = 100;

    public ArenaLocationCache(LavaRisingPlugin plugin) {
        this.plugin = plugin;
        this.cacheFile = new File(plugin.getDataFolder(), "arena-location-cache.yml");
        loadCache();
    }

    public void loadCache() {
        if (!cacheFile.exists()) {
            plugin.logGame("Arena location cache file does not exist yet.");
            return;
        }

        normalArenas.clear();
        villageArenas.clear();
        desertArenas.clear();

        FileConfiguration config = YamlConfiguration.loadConfiguration(cacheFile);

        if (config.contains("normal")) {
            for (String key : config.getConfigurationSection("normal").getKeys(false)) {
                int x = config.getInt("normal." + key + ".x");
                int z = config.getInt("normal." + key + ".z");
                normalArenas.add(new ArenaCenter(x, z));
            }
        }

        if (config.contains("village")) {
            for (String key : config.getConfigurationSection("village").getKeys(false)) {
                int x = config.getInt("village." + key + ".x");
                int z = config.getInt("village." + key + ".z");
                villageArenas.add(new ArenaCenter(x, z));
            }
        }

        if (config.contains("desert")) {
            for (String key : config.getConfigurationSection("desert").getKeys(false)) {
                int x = config.getInt("desert." + key + ".x");
                int z = config.getInt("desert." + key + ".z");
                desertArenas.add(new ArenaCenter(x, z));
            }
        }

        plugin.logGame("Loaded arena cache: " + normalArenas.size() + " normal, "
                + villageArenas.size() + " village, " + desertArenas.size() + " desert.");
    }

    public void saveCache() {
        FileConfiguration config = new YamlConfiguration();

        for (int i = 0; i < normalArenas.size(); i++) {
            ArenaCenter center = normalArenas.get(i);
            config.set("normal." + i + ".x", center.x());
            config.set("normal." + i + ".z", center.z());
        }

        for (int i = 0; i < villageArenas.size(); i++) {
            ArenaCenter center = villageArenas.get(i);
            config.set("village." + i + ".x", center.x());
            config.set("village." + i + ".z", center.z());
        }

        for (int i = 0; i < desertArenas.size(); i++) {
            ArenaCenter center = desertArenas.get(i);
            config.set("desert." + i + ".x", center.x());
            config.set("desert." + i + ".z", center.z());
        }

        try {
            config.save(cacheFile);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to save arena location cache: " + e);
        }
    }

    public void addArena(ArenaCenter center, boolean isVillage, boolean isDesert) {
        if (isDesert) {
            if (desertArenas.size() < MAX_CACHE_PER_TYPE) {
                desertArenas.add(center);
                saveCache();
            }
        } else if (isVillage) {
            if (villageArenas.size() < MAX_CACHE_PER_TYPE) {
                villageArenas.add(center);
                saveCache();
            }
        } else {
            if (normalArenas.size() < MAX_CACHE_PER_TYPE) {
                normalArenas.add(center);
                saveCache();
            }
        }
    }

    public ArenaCenter getNextArena(boolean preferVillage, boolean preferDesert) {
        if (preferDesert && !desertArenas.isEmpty()) {
            return desertArenas.remove(0);
        }
        if (preferVillage && !villageArenas.isEmpty()) {
            return villageArenas.remove(0);
        }
        if (!normalArenas.isEmpty()) {
            return normalArenas.remove(0);
        }
        return null;
    }

    public int getTotalCachedArenas() {
        return normalArenas.size() + villageArenas.size() + desertArenas.size();
    }

    public void clearCache() {
        normalArenas.clear();
        villageArenas.clear();
        desertArenas.clear();
        saveCache();
        plugin.logGame("Arena location cache cleared.");
    }
}
