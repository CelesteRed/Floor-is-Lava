package com.lavarising.v2;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;

public class ArenaLocationCache {
   private final LavaRisingPlugin plugin;
   private final File cacheFile;
   private final List<ArenaCenter> normalArenas = new ArrayList<>();
   private final List<ArenaCenter> villageArenas = new ArrayList<>();
   private final List<ArenaCenter> desertArenas = new ArrayList<>();
   private static final int MAX_CACHE_PER_TYPE = 100;

   public ArenaLocationCache(LavaRisingPlugin plugin) {
      this.plugin = plugin;
      this.cacheFile = new File(plugin.getDataFolder(), "arena-location-cache.yml");
      this.loadCache();
   }

   public void loadCache() {
      if (!this.cacheFile.exists()) {
         this.plugin.logGame("Arena location cache file does not exist yet.");
      } else {
         this.normalArenas.clear();
         this.villageArenas.clear();
         this.desertArenas.clear();
         YamlConfiguration config = YamlConfiguration.loadConfiguration(this.cacheFile);
         if (config.contains("normal")) {
            for (String key : config.getConfigurationSection("normal").getKeys(false)) {
               int x = config.getInt("normal." + key + ".x");
               int z = config.getInt("normal." + key + ".z");
               this.normalArenas.add(new ArenaCenter(x, z));
            }
         }

         if (config.contains("village")) {
            for (String key : config.getConfigurationSection("village").getKeys(false)) {
               int x = config.getInt("village." + key + ".x");
               int z = config.getInt("village." + key + ".z");
               this.villageArenas.add(new ArenaCenter(x, z));
            }
         }

         if (config.contains("desert")) {
            for (String key : config.getConfigurationSection("desert").getKeys(false)) {
               int x = config.getInt("desert." + key + ".x");
               int z = config.getInt("desert." + key + ".z");
               this.desertArenas.add(new ArenaCenter(x, z));
            }
         }

         this.plugin
            .logGame(
               "Loaded arena cache: "
                  + this.normalArenas.size()
                  + " normal, "
                  + this.villageArenas.size()
                  + " village, "
                  + this.desertArenas.size()
                  + " desert."
            );
      }
   }

   public void saveCache() {
      YamlConfiguration config = new YamlConfiguration();

      for (int i = 0; i < this.normalArenas.size(); i++) {
         ArenaCenter center = this.normalArenas.get(i);
         config.set("normal." + i + ".x", center.x());
         config.set("normal." + i + ".z", center.z());
      }

      for (int var8 = 0; var8 < this.villageArenas.size(); var8++) {
         ArenaCenter center = this.villageArenas.get(var8);
         config.set("village." + var8 + ".x", center.x());
         config.set("village." + var8 + ".z", center.z());
      }

      for (int var9 = 0; var9 < this.desertArenas.size(); var9++) {
         ArenaCenter center = this.desertArenas.get(var9);
         config.set("desert." + var9 + ".x", center.x());
         config.set("desert." + var9 + ".z", center.z());
      }

      try {
         config.save(this.cacheFile);
      } catch (Exception var5) {
         this.plugin.getLogger().warning("Failed to save arena location cache: " + var5);
      }
   }

   public void addArena(ArenaCenter center, boolean isVillage, boolean isDesert) {
      if (isDesert) {
         if (this.desertArenas.size() < 100) {
            this.desertArenas.add(center);
            this.saveCache();
         }
      } else if (isVillage) {
         if (this.villageArenas.size() < 100) {
            this.villageArenas.add(center);
            this.saveCache();
         }
      } else if (this.normalArenas.size() < 100) {
         this.normalArenas.add(center);
         this.saveCache();
      }
   }

   public ArenaCenter getNextArena(boolean preferVillage, boolean preferDesert) {
      if (preferDesert && !this.desertArenas.isEmpty()) {
         return this.desertArenas.remove(0);
      } else if (preferVillage && !this.villageArenas.isEmpty()) {
         return this.villageArenas.remove(0);
      } else {
         return !this.normalArenas.isEmpty() ? this.normalArenas.remove(0) : null;
      }
   }

   public int getTotalCachedArenas() {
      return this.normalArenas.size() + this.villageArenas.size() + this.desertArenas.size();
   }

   public void clearCache() {
      this.normalArenas.clear();
      this.villageArenas.clear();
      this.desertArenas.clear();
      this.saveCache();
      this.plugin.logGame("Arena location cache cleared.");
   }
}
