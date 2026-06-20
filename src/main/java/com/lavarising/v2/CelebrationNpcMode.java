package com.lavarising.v2;

public enum CelebrationNpcMode {
    DANCING("dancing"),
    STILL("still"),
    CROUCHING("crouching");

    private final String id;

    CelebrationNpcMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean dances() {
        return this == DANCING;
    }

    public boolean crouches() {
        return this == CROUCHING;
    }

    public static CelebrationNpcMode byId(String id) {
        for (CelebrationNpcMode mode : values()) {
            if (mode.id.equalsIgnoreCase(id)) {
                return mode;
            }
        }
        if ("dance".equalsIgnoreCase(id)) {
            return DANCING;
        }
        if ("crouch".equalsIgnoreCase(id)) {
            return CROUCHING;
        }
        return null;
    }
}
