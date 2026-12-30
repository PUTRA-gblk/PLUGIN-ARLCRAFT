package com.arlcraft.bank.model;

import java.util.UUID;

public class BankAccount {
    public String accountId;
    public String accountNumber;
    public UUID ownerUuid;
    public String accountName;
    public AccountType accountType = AccountType.PERSONAL;
    public String currencyId = "MONEY";
    public AccountStatus status = AccountStatus.ACTIVE;
    public long balance; // minor units (fixed point)
    public int decimals = 0;
    public long createdAt;
    public long updatedAt;
    public long lastTransactionAt;
    public String targetAmount; // savings target as string BigDecimal
    public long periodEnd; // optional

    public BankAccount() {
        this.accountId = UUID.randomUUID().toString();
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = System.currentTimeMillis();
    }

    public BankAccount(String accountId) {
        this.accountId = accountId;
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = System.currentTimeMillis();
    }
}