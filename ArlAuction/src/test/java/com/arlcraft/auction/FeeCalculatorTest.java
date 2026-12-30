package com.arlcraft.auction;

import com.arlcraft.auction.service.FeeCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FeeCalculatorTest {
    @Test
    void fee() {
        assertEquals(new BigDecimal("5"), FeeCalculator.calculate(new BigDecimal("100"), new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("1000"), true));
        assertEquals(BigDecimal.ZERO, FeeCalculator.calculate(new BigDecimal("100"), new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("1000"), false));
    }
    @Test
    void clamp() {
        assertEquals(new BigDecimal("10"), FeeCalculator.calculate(new BigDecimal("1000"), new BigDecimal("5"), new BigDecimal("10"), new BigDecimal("10"), true));
    }

    @Test
    void disabled() {
        assertEquals(BigDecimal.ZERO, FeeCalculator.calculate(new BigDecimal("100"), new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("1000"), false));
    }

    @Test
    void maxClamp() {
        assertEquals(new BigDecimal("10"), FeeCalculator.calculate(new BigDecimal("1000"), new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("10"), true));
    }
}