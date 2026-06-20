package com.lavarising.v2;

import java.lang.reflect.Method;
import org.bukkit.entity.Player;

public final class BedrockPlayerDetector {
    private final LavaRisingPlugin plugin;
    private boolean initialized;
    private Object floodgateApi;
    private Method isFloodgatePlayer;

    public BedrockPlayerDetector(LavaRisingPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isBedrockPlayer(Player player) {
        initialize();
        if (floodgateApi == null || isFloodgatePlayer == null) {
            return false;
        }
        try {
            Object result = isFloodgatePlayer.invoke(floodgateApi, player.getUniqueId());
            return result instanceof Boolean value && value;
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("[LavaRising] Floodgate Bedrock detection failed: " + ex.getMessage());
            floodgateApi = null;
            isFloodgatePlayer = null;
            return false;
        }
    }

    private void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = apiClass.getMethod("getInstance");
            floodgateApi = getInstance.invoke(null);
            isFloodgatePlayer = apiClass.getMethod("isFloodgatePlayer", java.util.UUID.class);
            plugin.logGame("Floodgate detected; Bedrock low-gravity fallback enabled.");
        } catch (ReflectiveOperationException | LinkageError ex) {
            plugin.logGame("Floodgate not detected; Bedrock-specific low-gravity fallback disabled.");
            floodgateApi = null;
            isFloodgatePlayer = null;
        }
    }
}
