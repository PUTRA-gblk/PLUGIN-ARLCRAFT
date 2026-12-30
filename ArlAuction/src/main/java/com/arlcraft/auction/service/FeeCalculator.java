package com.arlcraft.auction.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class FeeCalculator {
    private FeeCalculator() {}

    public static BigDecimal calculate(BigDecimal price, BigDecimal ratePercent, BigDecimal min, BigDecimal max, boolean enabled) {
        if (!enabled || price == null) return BigDecimal.ZERO;
        BigDecimal tax = price.multiply(ratePercent == null ? BigDecimal.ZERO : ratePercent)
                .divide(BigDecimal.valueOf(100), RoundingMode.HALF_UP);
        if (min != null && tax.compareTo(min) < 0) tax = min;
        if (max != null && max.compareTo(BigDecimal.ZERO) > 0 && tax.compareTo(max) > 0) tax = max;
        return tax;
    }
}