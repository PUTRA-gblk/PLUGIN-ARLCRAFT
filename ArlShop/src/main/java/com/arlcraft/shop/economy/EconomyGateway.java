package com.arlcraft.shop.economy;

import java.util.UUID;

/**
 * Single access point to the official ArlEconomy service.
 * ArlShop never stores balances and never calls admin set. All changes use
 * withdraw/deposit with an idempotency key.
 */
public interface EconomyGateway {

    record Result(boolean success, String status, String txnId, String message) {
        public boolean duplicated() { return "DUPLICATE_REQUEST".equals(status); }
        public boolean alreadyDone() { return success || duplicated(); }
    }

    /** True when the ArlEconomy service can be resolved. */
    boolean available();

    /** Returns [MONEY, COIN, CREDIT] balances, or null when the economy is not available. */
    long[] balances(UUID uuid);

    Result withdraw(UUID uuid, String currency, long amount, String reason, String idempotencyKey);

    Result deposit(UUID uuid, String currency, long amount, String reason, String idempotencyKey);

    default long balance(UUID uuid, String currency) {
        long[] b = balances(uuid);
        if (b == null) return 0;
        return b[currencyIndex(currency)];
    }

    static int currencyIndex(String currency) {
        if (currency == null) return 0;
        String c = currency.trim().toUpperCase();
        if (c.equals("COIN")) return 1;
        if (c.equals("CREDIT")) return 2;
        return 0;
    }
}
