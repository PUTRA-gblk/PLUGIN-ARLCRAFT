package com.arlcraft.bank.model;

public class JournalEntry {
    public String journalId;
    public String idempotencyKey;
    public String operationType;
    public String sourceAccount;
    public String targetAccount;
    public long amount;
    public String status;
    public String recoveryData;
    public long createdAt;
    public long updatedAt;
}