package com.arlcraft.shop.service;

/** Pure price and amount math with overflow and negative value protection. */
public final class PriceMath {
    private PriceMath() { }

    /** Returns the total price in whole currency units, or -1 when the request is invalid. */
    public static long total(double unitPrice, int amount, int maxAmount, long maxTotal) {
        if (Double.isNaN(unitPrice) || Double.isInfinite(unitPrice) || unitPrice <= 0) return -1;
        if (amount <= 0 || amount > maxAmount) return -1;
        double raw = unitPrice * amount;
        if (Double.isNaN(raw) || Double.isInfinite(raw) || raw > maxTotal) return -1;
        long total = Math.round(raw);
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

    public static String format(long value) {
        return String.valueOf(value);
    }
}
