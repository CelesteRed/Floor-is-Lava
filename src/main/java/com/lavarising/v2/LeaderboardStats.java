package com.lavarising.v2;

import java.util.UUID;

public class LeaderboardStats {
    private final UUID playerUuid;
    private final String playerName;
    private int wins;
    private int kills;
    private int roundsPlayed;

    public LeaderboardStats(UUID playerUuid, String playerName) {
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.wins = 0;
        this.kills = 0;
        this.roundsPlayed = 0;
    }

    public LeaderboardStats(UUID playerUuid, String playerName, int wins, int kills, int roundsPlayed) {
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.wins = wins;
        this.kills = kills;
        this.roundsPlayed = roundsPlayed;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public String playerName() {
        return playerName;
    }

    public int wins() {
        return wins;
    }

    public void addWin() {
        this.wins++;
    }

    public int kills() {
        return kills;
    }

    public void addKills(int count) {
        this.kills += count;
    }

    public int roundsPlayed() {
        return roundsPlayed;
    }

    public void addRound() {
        this.roundsPlayed++;
    }
}
