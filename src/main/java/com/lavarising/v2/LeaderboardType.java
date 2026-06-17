package com.lavarising.v2;

import org.bukkit.ChatColor;

public enum LeaderboardType {
    WINS("wins", ChatColor.GOLD + "Top Wins"),
    KILLS("kills", ChatColor.RED + "Top Kills"),
    ROUNDS("rounds", ChatColor.AQUA + "Top Rounds Played");

    private final String id;
    private final String displayName;

    LeaderboardType(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public static LeaderboardType byId(String id) {
        for (LeaderboardType type : values()) {
            if (type.id.equalsIgnoreCase(id)) {
                return type;
            }
        }
        return null;
    }
}
