package com.arlcraft.auction.service;

import java.math.BigDecimal;
import java.util.UUID;

public final class BidRules {
    private BidRules() {}

    public static boolean canBid(String status, long expiresAt, UUID bidder, UUID seller, long amount,
                                 long currentPrice, long minIncrement, long balance, long now) {
        if (!"ACTIVE".equals(status)) return false;
        if (expiresAt < now) return false;
        if (bidder == null || seller == null || bidder.equals(seller)) return false;
        if (amount <= 0) return false;
        if (amount < currentPrice + minIncrement) return false;
        if (balance < amount) return false;
        return true;
    }

    public static long minimumBid(long currentPrice, long minIncrement) {
        return currentPrice + minIncrement;
    }

    public static boolean canBid(String status, long expiresAt, UUID bidder, UUID seller, BigDecimal amount,
                                 BigDecimal currentPrice, BigDecimal minIncrement, BigDecimal balance, long now) {
        if (!"ACTIVE".equals(status)) return false;
        if (expiresAt < now) return false;
        if (bidder == null || seller == null || bidder.equals(seller)) return false;
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) return false;
        BigDecimal minBid = (currentPrice == null ? BigDecimal.ZERO : currentPrice)
                .add(minIncrement == null ? BigDecimal.ZERO : minIncrement);
        if (amount.compareTo(minBid) < 0) return false;
        if (balance == null || balance.compareTo(amount) < 0) return false;
        return true;
    }

    public static BigDecimal minimumBid(BigDecimal currentPrice, BigDecimal minIncrement) {
        BigDecimal cp = currentPrice == null ? BigDecimal.ZERO : currentPrice;
        BigDecimal mi = minIncrement == null ? BigDecimal.ZERO : minIncrement;
        return cp.add(mi);
    }
}