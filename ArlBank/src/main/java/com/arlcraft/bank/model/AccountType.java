package com.arlcraft.bank.model;

public enum AccountType {
    PERSONAL, SAVINGS, BUSINESS;

    public static AccountType fromString(String s) {
        if (s == null) return PERSONAL;
        try { return AccountType.valueOf(s.trim().toUpperCase()); } catch (Exception e) { return PERSONAL; }
    }
}