package com.arlcraft.shop.model;

/** Data availability scope for a shop feature. */
public enum Scope {
    GLOBAL, SERVER, WORLD;

    public static Scope parse(String raw, Scope fallback) {
        if (raw == null) return fallback;
        String s = raw.trim().toUpperCase();
        if (s.equals("SERVER_SPECIFIC")) return SERVER;
        if (s.equals("WORLD_SPECIFIC")) return WORLD;
        try { return Scope.valueOf(s); } catch (Exception e) { return fallback; }
    }
}
