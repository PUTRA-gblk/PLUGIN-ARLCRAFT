package com.arlcraft.shop;

import com.arlcraft.shop.service.PriceMath;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PriceMathTest {
    @Test
    void total() {
        assertEquals(300L, PriceMath.total(new BigDecimal("100"), 3, 10, 10000));
        assertEquals(-1L, PriceMath.total(BigDecimal.ZERO, 3, 10, 10000));
        assertEquals(-1L, PriceMath.total(new BigDecimal("100"), 0, 10, 10000));
    }

    @Test
    void clamp() {
        assertEquals(5, PriceMath.clampAmount(5, 10));
        assertEquals(10, PriceMath.clampAmount(100, 10));
    }
}