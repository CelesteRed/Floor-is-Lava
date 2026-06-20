package com.lavarising.v2;

public enum CelebrationNpcSlot {
    ROUND_WINNER("winner", "round-winner", "Winner"),
    ROUND_1ST_KILLER("1kill", "round-1st-killer", "Top Killer #1"),
    ROUND_2ND_KILLER("2kill", "round-2nd-killer", "Top Killer #2"),
    ROUND_3RD_KILLER("3kill", "round-3rd-killer", "Top Killer #3");

    private final String commandId;
    private final String configId;
    private final String displayName;

    CelebrationNpcSlot(String commandId, String configId, String displayName) {
        this.commandId = commandId;
        this.configId = configId;
        this.displayName = displayName;
    }

    public String commandId() {
        return commandId;
    }

    public String configId() {
        return configId;
    }

    public String displayName() {
        return displayName;
    }

    public static CelebrationNpcSlot byCommandId(String id) {
        for (CelebrationNpcSlot slot : values()) {
            if (slot.commandId.equalsIgnoreCase(id)) {
                return slot;
            }
        }
        return null;
    }
}
