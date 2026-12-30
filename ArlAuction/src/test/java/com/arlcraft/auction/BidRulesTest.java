package com.arlcraft.auction;

import com.arlcraft.auction.service.BidRules;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BidRulesTest {
    @Test
    void canBid() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(BidRules.canBid("ACTIVE", 1000, a, b, 10, 5, 1, 100, 0));
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, a, 10, 5, 1, 100, 0)); // seller
        assertFalse(BidRules.canBid("ACTIVE", 0, a, b, 10, 5, 1, 100, 1)); // expired
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, b, 3, 5, 1, 100, 0)); // too low
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, b, 10, 5, 1, 5, 0)); // insufficient
    }
    @Test
    void minBid() {
        assertEquals(6, BidRules.minimumBid(5, 1));
    }

    @Test
    void canBidBigDecimal() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(BidRules.canBid("ACTIVE", 1000, a, b, new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("100"), 0));
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, a, new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("100"), 0));
        assertFalse(BidRules.canBid("ACTIVE", 0, a, b, new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("100"), 1));
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, b, new BigDecimal("3"), new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("100"), 0));
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, b, new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("1"), new BigDecimal("5"), 0));
    }

    @Test
    void minBidBigDecimal() {
        assertEquals(new BigDecimal("6"), BidRules.minimumBid(new BigDecimal("5"), new BigDecimal("1")));
    }

    @Test
    void canBidExpired() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, b, 10, 5, 1, 100, 2000));
    }

    @Test
    void canBidInsufficient() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertFalse(BidRules.canBid("ACTIVE", 1000, a, b, 10, 5, 1, 5, 0));
    }
}