package com.arlcraft.bank.model;

public enum TransactionType {
    DEPOSIT, WITHDRAW, TRANSFER_IN, TRANSFER_OUT, INTEREST, FEE, ADMIN_ADJUSTMENT, ADMIN_SET, ADMIN_ADD, ADMIN_REMOVE, ADMIN_RESET;

    public static TransactionType fromString(String s) {
        if (s == null) return DEPOSIT;
        try { return TransactionType.valueOf(s.trim().toUpperCase()); } catch (Exception e) { return DEPOSIT; }
    }
}