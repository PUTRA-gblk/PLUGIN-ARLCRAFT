package com.arlcraft.bank.model;

public enum AccountStatus {
    ACTIVE, FROZEN, CLOSED;

    public static AccountStatus fromString(String s) {
        if (s == null) return ACTIVE;
        try { return AccountStatus.valueOf(s.trim().toUpperCase()); } catch (Exception e) { return ACTIVE; }
    }
}