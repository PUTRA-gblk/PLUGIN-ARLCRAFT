package com.arlcraft.bank.model;

public enum TransactionStatus {
    PENDING, SUCCESS, FAILED, COMPENSATED;

    public static TransactionStatus fromString(String s) {
        if (s == null) return SUCCESS;
        try { return TransactionStatus.valueOf(s.trim().toUpperCase()); } catch (Exception e) { return SUCCESS; }
    }
}