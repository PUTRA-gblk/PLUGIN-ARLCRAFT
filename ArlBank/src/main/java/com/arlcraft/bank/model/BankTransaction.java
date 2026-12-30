package com.arlcraft.bank.model;

import java.util.UUID;

public class BankTransaction {
    public String transactionId;
    public String referenceId;
    public String accountId;
    public UUID playerUuid;
    public TransactionType type;
    public String currencyId;
    public long amount; // minor
    public long fee;
    public long balanceBefore;
    public long balanceAfter;
    public String status;
    public String actor;
    public String reason;
    public String sourcePlugin;
    public String sourceServer;
    public long createdAt;

    public BankTransaction() {
        this.transactionId = UUID.randomUUID().toString();
        this.createdAt = System.currentTimeMillis();
        this.status = TransactionStatus.SUCCESS.name();
    }

    public BankTransaction(String transactionId) {
        this.transactionId = transactionId;
        this.createdAt = System.currentTimeMillis();
        this.status = TransactionStatus.SUCCESS.name();
    }
}