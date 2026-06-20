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

    public void setWins(int wins) {
        this.wins = Math.max(0, wins);
    }

    public int kills() {
        return kills;
    }

    public void addKills(int count) {
        this.kills += count;
    }

    public void setKills(int kills) {
        this.kills = Math.max(0, kills);
    }

    public int roundsPlayed() {
        return roundsPlayed;
    }

    public void addRound() {
        this.roundsPlayed++;
    }

    public void setRoundsPlayed(int rounds) {
        this.roundsPlayed = Math.max(0, rounds);
    }
}
