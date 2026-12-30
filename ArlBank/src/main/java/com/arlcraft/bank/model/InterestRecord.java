package com.arlcraft.bank.model;

import java.math.BigDecimal;

public class InterestRecord {
    public String interestId;
    public String accountId;
    public String periodId;
    public BigDecimal rate;
    public long amount;
    public long createdAt;
}