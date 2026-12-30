package com.arlcraft.auction.service;

import java.math.BigDecimal;

public final class AuctionValidators {
    private AuctionValidators() {}

    public static boolean validPrice(long price, long min, long max) {
        return price >= min && price <= max;
    }

    public static boolean validPrice(BigDecimal price, BigDecimal min, BigDecimal max) {
        if (price == null) return false;
        if (min != null && price.compareTo(min) < 0) return false;
        if (max != null && price.compareTo(max) > 0) return false;
        return true;
    }

    public static boolean validDuration(int hours, int min, int max) {
        return hours >= min && hours <= max;
    }

    public static boolean validAmount(int amount, int max) {
        return amount > 0 && amount <= max;
    }

    public static boolean canCancel(String status, boolean owner, boolean admin) {
        if (admin) return "ACTIVE".equals(status) || "RESERVED".equals(status);
        return owner && ("ACTIVE".equals(status) || "RESERVED".equals(status));
    }
}