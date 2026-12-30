package com.arlcraft.shop.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Pure price and amount math with overflow and negative value protection. Uses BigDecimal only. */
public final class PriceMath {
    private PriceMath() { }

    /** Returns the total price in whole currency units, or -1 when the request is invalid. */
    public static long total(BigDecimal unitPrice, int amount, int maxAmount, long maxTotal) {
        if (unitPrice == null) return -1;
        if (unitPrice.compareTo(BigDecimal.ZERO) <= 0) return -1;
        if (amount <= 0 || amount > maxAmount) return -1;
        BigDecimal raw = unitPrice.multiply(BigDecimal.valueOf(amount));
        if (raw.compareTo(BigDecimal.valueOf(maxTotal)) > 0) return -1;
        long total = raw.setScale(0, RoundingMode.HALF_UP).longValueExact();
        if (total <= 0 || total > maxTotal) return -1;
        return total;
    }

    public static boolean validAmount(int amount, int maxAmount) {
        return amount >= 1 && amount <= maxAmount;
    }

    public static int clampAmount(int amount, int maxAmount) {
        if (amount < 1) return 1;
        return Math.min(amount, Math.max(1, maxAmount));
    }

    public static String format(BigDecimal value) {
        if (value == null) return "0";
        return value.stripTrailingZeros().toPlainString();
    }
}