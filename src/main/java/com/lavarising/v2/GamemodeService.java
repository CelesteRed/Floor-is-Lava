package com.lavarising.v2;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

public final class GamemodeService {
   private final LavaRisingPlugin plugin;
   private final Map<GameModeType, GamemodeSettings> modes = new EnumMap<>(GameModeType.class);

   public GamemodeService(LavaRisingPlugin plugin) {
      this.plugin = plugin;
   }

   public void load() {
      this.modes.clear();
      File dir = new File(this.plugin.getDataFolder(), "gamemodes");
      if (!dir.exists()) {
         dir.mkdirs();
      }

      for (GameModeType type : GameModeType.values()) {
         String resourcePath = "gamemodes/" + type.id() + ".yml";
         File file = new File(this.plugin.getDataFolder(), resourcePath);
         if (!file.exists()) {
            try {
               this.plugin.saveResource(resourcePath, false);
            } catch (IllegalArgumentException var9) {
               this.plugin.getLogger().warning("[LavaRising] Missing bundled gamemode config: " + resourcePath);
            }
         }

         YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
         this.backfillDeathMessages(file, config, resourcePath);
         this.backfillStatCountingSettings(file, config, resourcePath);
         this.modes.put(type, new GamemodeSettings(type, config));
      }

      this.plugin.logGame("Loaded gamemodes: " + this.enabledModes().stream().map(GameModeType::id).toList() + ".");
   }

   private void backfillDeathMessages(File file, FileConfiguration config, String resourcePath) {
      if (!config.contains("deathMessages")) {
         try {
            try (InputStream stream = this.plugin.getResource(resourcePath)) {
               if (stream != null) {
                  YamlConfiguration bundled = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
                  List deathMessages = bundled.getStringList("deathMessages");
                  if (deathMessages.isEmpty()) {
                     return;
                  }

                  this.appendDeathMessages(file, deathMessages);
                  config.set("deathMessages", deathMessages);
                  this.plugin.logGame("Added default deathMessages to " + file.getName() + ".");
                  return;
               }
            }
         } catch (IOException var9) {
            this.plugin.getLogger().warning("[LavaRising] Failed to update gamemode config " + file.getName() + ": " + var9.getMessage());
         }
      }
   }

   private void appendDeathMessages(File file, List<String> deathMessages) throws IOException {
      StringBuilder block = new StringBuilder()
         .append(System.lineSeparator())
         .append(System.lineSeparator())
         .append("deathMessages:")
         .append(System.lineSeparator());

      for (String message : deathMessages) {
         block.append("  - \"").append(message.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"").append(System.lineSeparator());
      }

      Files.writeString(file.toPath(), block.toString(), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
   }

   private void backfillStatCountingSettings(File file, FileConfiguration config, String resourcePath) {
      List<String> missingKeys = List.of("countWin", "countKill", "countRound").stream().filter(key -> !config.contains(key)).toList();
      if (!missingKeys.isEmpty()) {
         try {
            try (InputStream stream = this.plugin.getResource(resourcePath)) {
               if (stream != null) {
                  YamlConfiguration bundled = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
                  this.appendStatCountingSettings(file, bundled, missingKeys);

                  for (String key2 : missingKeys) {
                     config.set(key2, bundled.getBoolean(key2, true));
                  }

                  this.plugin.logGame("Added default leaderboard stat toggles to " + file.getName() + ".");
                  return;
               }
            }
         } catch (IOException var11) {
            this.plugin.getLogger().warning("[LavaRising] Failed to update gamemode config " + file.getName() + ": " + var11.getMessage());
         }
      }
   }

   private void appendStatCountingSettings(File file, FileConfiguration bundled, List<String> keys) throws IOException {
      StringBuilder block = new StringBuilder()
         .append(System.lineSeparator())
         .append(System.lineSeparator())
         .append("# Leaderboard stat counting for this gamemode.")
         .append(System.lineSeparator());

      for (String key : keys) {
         block.append(key).append(": ").append(bundled.getBoolean(key, true)).append(System.lineSeparator());
      }

      Files.writeString(file.toPath(), block.toString(), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
   }

   public GamemodeSettings settings(GameModeType type) {
      GamemodeSettings found = this.modes.get(type);
      return found != null ? found : new GamemodeSettings(type, new YamlConfiguration());
   }

   public List<GameModeType> enabledModes() {
      ArrayList<GameModeType> result = new ArrayList<>();

      for (GameModeType type : GameModeType.values()) {
         GamemodeSettings settings = this.modes.get(type);
         if (settings != null && settings.enabled()) {
            result.add(type);
         }
      }

      return result;
   }

   public boolean isEnabled(GameModeType type) {
      GamemodeSettings settings = this.modes.get(type);
      return settings != null && settings.enabled();
   }
}
